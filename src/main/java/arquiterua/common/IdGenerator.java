package arquiterua.common;

/** Incremental, persistent IDs per event type (survive restarts). */
public final class IdGenerator {
    private final Db db;
    public IdGenerator(Db db) { this.db = db; }
    public long next(String eventType) { return db.nextCounter("id:" + eventType); }
}
