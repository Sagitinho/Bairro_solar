package arquiterua.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Config {
    private Config() {}

    public static String env(String key, String defaultValue) {
        String v = System.getenv(key);
        return v == null || v.isBlank() ? defaultValue : v;
    }

    /** Opens /data/&lt;service&gt;.db (DATA_DIR overrides /data). */
    public static Db openDb(String service) {
        try {
            Path dir = Path.of(env("DATA_DIR", "/data"));
            Files.createDirectories(dir);
            return new Db(dir.resolve(service + ".db").toString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
