package arquiterua.common;

import java.util.function.Consumer;

public interface EventBroker {
    /** Returns true only when the broker acknowledged the event (rule for losses). */
    boolean publish(Event e);

    /** Each service gets its own queue per event type, so every service receives its own copy. */
    void subscribe(String service, String eventType, Consumer<Event> handler);
}
