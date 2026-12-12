package arquiterua.common;

/** Rule for losses: producers wait for the broker's feedback and act on it (retry). */
public abstract class EventSender {
    protected final EventBroker broker;

    protected EventSender(EventBroker broker) { this.broker = broker; }

    protected void send(Event e) {
        for (int attempt = 1; attempt <= 5; attempt++) {
            if (broker.publish(e)) return;
            System.err.println("no ack for " + e.type() + " id=" + e.id() + " (attempt " + attempt + "/5)");
            try { Thread.sleep(1000L * attempt); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); return; }
        }
        System.err.println("GIVING UP on " + e);
    }
}
