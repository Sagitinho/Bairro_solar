package arquiterua.common;

import java.util.function.Consumer;

public final class IdempotentConsumer implements Consumer<Event> {
    private final Db db;
    private final String prefix;
    private final Consumer<Event> next;

    public IdempotentConsumer(Db db, Consumer<Event> next) {
        this(db, "", next);
    }

    public IdempotentConsumer(Db db, String consumerId, Consumer<Event> next) {
        this.db = db;
        this.prefix = (consumerId == null || consumerId.isBlank()) ? "" : consumerId + ":";
        this.next = next;
    }

    @Override
    public synchronized void accept(Event e) {
        if (e instanceof Events.PeriodoEncerrado) {
            String key = prefix + "last:" + e.type();
            long last = db.kvGet(key).map(Long::parseLong).orElse(0L);
            if (e.id() <= last) {
                System.out.println("ignored duplicate/late " + e.type() + " id=" + e.id() + " (last=" + last + ")");
                return;
            }
            next.accept(e);
            db.kvSet(key, Long.toString(e.id()));
            return;
        }

        String idKey = prefix + "seen:" + e.type() + ":id:" + e.id();
        if (db.kvGet(idKey).isPresent()) {
            System.out.println("ignored duplicate " + e.type() + " id=" + e.id());
            return;
        }

        if (e instanceof Event.MeasurementEvent m) {
            String origKey = prefix + "seen:" + e.type() + ":orig:" + m.origem() + ":" + m.periodo();
            if (db.kvGet(origKey).isPresent()) {
                System.out.println("ignored duplicate measurement " + e.type() + " origem=" + m.origem() + " periodo=" + m.periodo());
                return;
            }
            next.accept(e);
            db.kvSet(idKey, "1");
            db.kvSet(origKey, "1");
            return;
        }

        next.accept(e);
        db.kvSet(idKey, "1");
    }
}