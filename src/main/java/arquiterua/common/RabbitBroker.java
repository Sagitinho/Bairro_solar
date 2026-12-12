package arquiterua.common;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.MessageProperties;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** RabbitMQ broker: one topic exchange, one FIFO queue per consumer/service. */
public final class RabbitBroker implements EventBroker, AutoCloseable {
    public static final String EXCHANGE = "arquiterua.events";

    private final Connection connection;
    private final Channel pubChannel;
    private final AtomicBoolean returned = new AtomicBoolean();
    private final Map<String, Map<String, Consumer<Event>>> consumers = new ConcurrentHashMap<>();
    private final Map<String, Channel> subChannels = new ConcurrentHashMap<>();

    public RabbitBroker(String host, int port, String user, String pass) {
        ConnectionFactory f = new ConnectionFactory();
        f.setHost(host);
        f.setPort(port);
        f.setUsername(user);
        f.setPassword(pass);
        f.setAutomaticRecoveryEnabled(true);
        Connection c = null;
        for (int i = 1; i <= 30 && c == null; i++) {
            try {
                c = f.newConnection();
            } catch (Exception e) {
                System.err.println("RabbitMQ not ready (" + i + "/30): " + e.getMessage());
                sleep(2000);
            }
        }
        if (c == null) throw new IllegalStateException("Cannot connect to RabbitMQ at " + host + ":" + port);
        connection = c;
        try {
            pubChannel = connection.createChannel();
            pubChannel.exchangeDeclare(EXCHANGE, "topic", true);
            pubChannel.confirmSelect();
            pubChannel.addReturnListener(r -> returned.set(true));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static RabbitBroker fromEnv() {
        return new RabbitBroker(Config.env("RABBITMQ_HOST", "localhost"),
                Integer.parseInt(Config.env("RABBITMQ_PORT", "5672")),
                Config.env("RABBITMQ_USER", "guest"), Config.env("RABBITMQ_PASS", "guest"));
    }

    @Override
    public synchronized boolean publish(Event e) {
        try {
            returned.set(false);
            pubChannel.basicPublish(EXCHANGE, e.type(), true, MessageProperties.PERSISTENT_TEXT_PLAIN,
                    EventCodec.toJson(e).getBytes(StandardCharsets.UTF_8));
            boolean confirmed = pubChannel.waitForConfirms(5000);
            return confirmed && !returned.get();
        } catch (Exception ex) {
            System.err.println("publish failed: " + ex.getMessage());
            return false;
        }
    }

    @Override
    public synchronized void subscribe(String service, String eventType, Consumer<Event> handler) {
        try {
            String queue = service + ".events";
            Map<String, Consumer<Event>> handlers = consumers.computeIfAbsent(service, k -> new ConcurrentHashMap<>());
            handlers.put(eventType, handler);

            Channel ch = subChannels.get(service);
            if (ch == null) {
                ch = connection.createChannel();
                ch.exchangeDeclare(EXCHANGE, "topic", true);
                ch.queueDeclare(queue, true, false, false, null);
                ch.basicQos(1);
                Channel consumeChannel = ch;
                subChannels.put(service, ch);
                ch.basicConsume(queue, false, (tag, delivery) -> {
                    long dt = delivery.getEnvelope().getDeliveryTag();
                    try {
                        Event ev = EventCodec.fromJson(new String(delivery.getBody(), StandardCharsets.UTF_8));
                        Consumer<Event> h = handlers.get(ev.type());
                        if (h != null) h.accept(ev);
                        consumeChannel.basicAck(dt, false);
                    } catch (Exception ex) {
                        System.err.println("handler failed on " + queue + ": " + ex);
                        try { consumeChannel.basicNack(dt, false, false); } catch (Exception ignored) { }
                    }
                }, tag -> { });
            }
            ch.queueBind(queue, EXCHANGE, eventType);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot subscribe " + service + " to " + eventType, e);
        }
    }

    @Override
    public void close() throws Exception { connection.close(); }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}