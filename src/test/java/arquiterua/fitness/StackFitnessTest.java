package arquiterua.fitness;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Fitness functions for the "Extra" section: Docker, SQLite, RabbitMQ (and Maven / Java 21). */
class StackFitnessTest {
    static final List<String> SERVICES = List.of("roof", "house", "excess", "triagem", "logger", "operational");

    static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    // FF-11 RabbitMQ exposes exactly the required ports.
    @Test
    void ff11_rabbitmq_ports() throws IOException {
        String c = read("docker-compose.yml");
        assertTrue(c.contains("image: rabbitmq:"), "RabbitMQ must be the broker");
        assertTrue(c.contains("management"), "port 15672 needs the management image");
        assertTrue(c.contains("\"5672:5672\""));
        assertTrue(c.contains("\"15672:15672\""));
    }

    // FF-12 Each service is its own container with its own SQLite volume.
    @Test
    void ff12_each_service_has_its_own_container_and_volume() throws IOException {
        String c = read("docker-compose.yml");
        List<String> volumes = new ArrayList<>();
        Matcher m = Pattern.compile("-\\s+([\\w-]+):/data").matcher(c);
        while (m.find()) volumes.add(m.group(1));
        assertEquals(volumes.size(), new HashSet<>(volumes).size(), "services share a data volume");
        for (String s : SERVICES) {
            assertTrue(c.contains("  " + s + ":\n"), s + " has no container");
            assertTrue(c.contains("command: [\"" + s + "\"]"), s + " container does not run the " + s + " service");
            assertTrue(volumes.contains(s + "-data"), s + " has no volume of its own");
        }
    }

    // FF-13 SQLite is the only database.
    @Test
    void ff13_sqlite_is_the_only_database() throws IOException {
        String pom = read("pom.xml");
        assertTrue(pom.contains("sqlite-jdbc"));
        for (String other : List.of("postgresql", "mysql", "mariadb", "h2database", "mongodb", "oracle"))
            assertFalse(pom.contains(other), "other database driver: " + other);
        for (Path f : ArchitectureFitnessTest.allMain())
            for (String line : Files.readAllLines(f))
                if (line.contains("jdbc:")) assertTrue(line.contains("jdbc:sqlite:"), f + ": " + line);
    }

    // FF-14 Services never touch JDBC directly; they go through Db.
    @Test
    void ff14_jdbc_is_confined_to_common() throws IOException {
        for (String s : ArchitectureFitnessTest.SERVICES)
            for (Path f : ArchitectureFitnessTest.files(s)) {
                String t = Files.readString(f);
                assertFalse(t.contains("java.sql") || t.contains("DriverManager"), f + " uses JDBC directly");
            }
    }

    // FF-15 RabbitMQ is an implementation detail behind EventBroker.
    @Test
    void ff15_rabbitmq_client_is_confined_to_rabbit_broker() throws IOException {
        assertTrue(read("pom.xml").contains("amqp-client"));
        for (Path f : ArchitectureFitnessTest.allMain())
            if (Files.readString(f).contains("com.rabbitmq"))
                assertEquals("RabbitBroker.java", f.getFileName().toString());
    }

    // FF-16 Docker, Maven and Java 21.
    @Test
    void ff16_docker_maven_java21() throws IOException {
        assertTrue(read("pom.xml").contains("<maven.compiler.release>21</maven.compiler.release>"));
        String d = read("Dockerfile");
        assertTrue(d.contains("eclipse-temurin:21"));
        assertTrue(d.contains("mvn "));
    }

    // FF-44 Ollama is its own container, with its own volume for the model files.
    @Test
    void ff44_ollama_is_its_own_container() throws IOException {
        String c = read("docker-compose.yml");
        assertTrue(c.contains("  ollama:\n"), "no ollama container");
        assertTrue(c.contains("image: ollama/ollama"));
        assertTrue(c.contains("- ollama-data:/root/.ollama"));
    }

    // FF-45 Triagem reaches the model only through the network address of the ollama container.
    @Test
    void ff45_triagem_talks_to_ollama_over_http() throws IOException {
        String c = read("docker-compose.yml");
        String triagem = c.substring(c.indexOf("  triagem:\n"), c.indexOf("  logger:\n"));
        assertTrue(triagem.contains("MODEL_API_URL: ${MODEL_API_URL:-http://ollama:11434}"));
        assertTrue(triagem.contains("ollama:\n        condition: service_healthy"), "triagem must wait for ollama");
    }

    // FF-46 Memory: Ollama handles one request at a time and the client asks for a small context.
    @Test
    void ff46_ollama_memory_is_kept_small() throws IOException {
        String c = read("docker-compose.yml");
        assertTrue(c.contains("OLLAMA_NUM_PARALLEL: \"1\""));
        assertTrue(c.contains("OLLAMA_MAX_LOADED_MODELS: \"1\""));
        assertTrue(read("src/main/java/arquiterua/triagem/OllamaClient.java").contains("\"num_ctx\", 2048"));
    }
}
