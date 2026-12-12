package arquiterua.common;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Test double: delivers synchronously, records everything, can simulate missing acks. */
public class InMemoryBroker implements EventBroker {
    private final Map<String, List<Consumer<Event>>> subs = new HashMap<>();
    private final List<Event> published = new CopyOnWriteArrayList<>();
    private int failures;

    public void failNext(int n) { failures = n; }

    @Override
    public boolean publish(Event e) {
        if (failures > 0) { failures--; return false; } // no ack
        published.add(e);
        subs.getOrDefault(e.type(), List.of()).forEach(h -> h.accept(e));
        return true;
    }

    @Override
    public void subscribe(String service, String type, Consumer<Event> handler) {
        subs.computeIfAbsent(type, k -> new CopyOnWriteArrayList<>()).add(handler);
    }

    public List<Event> published() { return published; }

    public <E extends Event> List<E> published(Class<E> c) {
        return published.stream().filter(c::isInstance).map(c::cast).toList();
    }
}
