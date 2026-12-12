package arquiterua.common;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** CQRS: read side, only reads events. */
public class EventQuery {
    private final Db db;
    public EventQuery(Db db) { this.db = db; }

    public boolean exists(String type, long id) {
        return !db.query("SELECT 1 FROM events WHERE type = ? AND id = ?", rs -> 1, type, id).isEmpty();
    }

    public <E extends Event> Optional<E> latestForPanel(Class<E> c, String panelId) {
        return lastForPanel(c, panelId, 1).stream().findFirst();
    }

    /** The n most recent events of a type for a panel, oldest first. */
    public <E extends Event> List<E> lastForPanel(Class<E> c, String panelId, int n) {
        List<String> rows = db.query(
                "SELECT payload FROM events WHERE type = ? AND panel_id = ? ORDER BY id DESC LIMIT ?",
                rs -> rs.getString(1), Events.typeOf(c), panelId, n);
        List<E> out = new ArrayList<>();
        for (String json : rows) out.add(c.cast(EventCodec.fromJson(json)));
        Collections.reverse(out);
        return out;
    }
}
