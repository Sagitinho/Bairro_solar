package arquiterua.common;

/** CQRS: write side, only writes events. */
public class EventCommand {
    private final Db db;
    public EventCommand(Db db) { this.db = db; }

    public void save(Event e) {
        String panel = e instanceof Event.PanelEvent p ? p.panelId() : null;
        db.exec("INSERT OR IGNORE INTO events(type, id, panel_id, payload) VALUES(?, ?, ?, ?)",
                e.type(), e.id(), panel, EventCodec.toJson(e));
    }
}
