package arquiterua.common;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Thin SQLite wrapper. One database file per service. */
public final class Db {
    public interface RowMapper<T> { T map(ResultSet rs) throws SQLException; }

    private final Connection conn;

    public Db(String path) {
        try {
            conn = DriverManager.getConnection("jdbc:sqlite:" + path);
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot open database " + path, e);
        }
        exec("PRAGMA journal_mode=WAL");
        exec("CREATE TABLE IF NOT EXISTS events (type TEXT NOT NULL, id INTEGER NOT NULL, panel_id TEXT, "
                + "payload TEXT NOT NULL, PRIMARY KEY (type, id))");
        exec("CREATE TABLE IF NOT EXISTS kv (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
    }

    public synchronized void exec(String sql, Object... params) {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, params);
            ps.execute();
        } catch (SQLException e) {
            throw new IllegalStateException(sql, e);
        }
    }

    public synchronized <T> List<T> query(String sql, RowMapper<T> mapper, Object... params) {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> out = new ArrayList<>();
                while (rs.next()) out.add(mapper.map(rs));
                return out;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(sql, e);
        }
    }

    private static void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
    }

    // small key/value table: last seen IDs, ID counters, flags
    public synchronized Optional<String> kvGet(String k) {
        return query("SELECT v FROM kv WHERE k = ?", rs -> rs.getString(1), k).stream().findFirst();
    }

    public synchronized void kvSet(String k, String v) {
        exec("INSERT INTO kv(k, v) VALUES(?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v", k, v);
    }

    public synchronized long nextCounter(String key) {
        long n = kvGet(key).map(Long::parseLong).orElse(0L) + 1;
        kvSet(key, Long.toString(n));
        return n;
    }
}
