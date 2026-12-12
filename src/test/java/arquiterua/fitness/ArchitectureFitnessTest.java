package arquiterua.fitness;

import arquiterua.common.EventCommand;
import arquiterua.common.EventQuery;
import arquiterua.common.Events;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Architecture fitness functions: rules taken from ARCHITECTURE.md, checked on every build. */
class ArchitectureFitnessTest {
    static final Path SRC = Path.of("src/main/java/arquiterua");
    static final List<String> SERVICES =
            List.of("roof", "house", "excess", "triagem", "logger", "operational", "simulator");

    static List<Path> files(String pkg) throws IOException {
        try (Stream<Path> s = Files.walk(SRC.resolve(pkg))) {
            return s.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    static List<Path> allMain() throws IOException {
        try (Stream<Path> s = Files.walk(SRC)) {
            return s.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    static String text(Path p) throws IOException { return Files.readString(p); }

    static int count(String text, String needle) {
        int n = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) n++;
        return n;
    }

    // FF-01 EDA: components don't know other services, only the shared event contract.
    @Test
    void ff01_services_depend_only_on_common() throws IOException {
        for (String s : SERVICES)
            for (Path f : files(s)) {
                String t = text(f);
                for (String other : SERVICES)
                    if (!other.equals(s))
                        assertFalse(t.contains("arquiterua." + other + "."), f + " depends directly on service " + other);
            }
    }

    // FF-02 EDA: no direct (outbound) calls between services.
    @Test
    void ff02_no_direct_service_calls() throws IOException {
        for (String s : SERVICES)
            for (Path f : files(s)) {
                String t = text(f);
                boolean modelClient = f.getFileName().toString().equals("OllamaClient.java") && s.equals("triagem");
                for (String banned : List.of("HttpClient", "java.net.Socket", "openConnection(", "RestTemplate"))
                    if (!(modelClient && banned.equals("HttpClient")))
                        assertFalse(t.contains(banned), f + " makes direct calls (" + banned + ")");
            }
    }

    // FF-03 Broker topology: events leave a service only through an EventSender.
    @Test
    void ff03_only_senders_publish() throws IOException {
        for (String s : SERVICES)
            for (Path f : files(s)) assertFalse(text(f).contains(".publish("), f + " publishes without an EventSender");
    }

    // FF-04 Loss rule: every sender extends EventSender (waits for broker feedback and retries).
    @Test
    void ff04_every_sender_extends_event_sender() throws IOException {
        Pattern p = Pattern.compile("class\\s+(\\w*Sender)\\b([^{]*)\\{");
        int found = 0;
        for (String s : SERVICES)
            for (Path f : files(s)) {
                Matcher m = p.matcher(text(f));
                while (m.find()) {
                    found++;
                    assertTrue(m.group(2).contains("extends EventSender"), m.group(1) + " must extend EventSender");
                }
            }
        assertTrue(found >= 6, "expected the senders of the architecture, found " + found);
    }

    // FF-05 Duplicate rule: every subscription goes through IdempotentConsumer.
    @Test
    void ff05_every_subscription_is_idempotent() throws IOException {
        int total = 0;
        for (String s : SERVICES)
            for (Path f : files(s)) {
                String t = text(f);
                int subs = count(t, "broker.subscribe(");
                assertEquals(subs, count(t, "new IdempotentConsumer("), f + ": subscription without IdempotentConsumer");
                total += subs;
            }
        assertTrue(total >= 8, "expected the listeners of the architecture, found " + total + " subscriptions");
    }

    // FF-06 CQRS: only EventCommand writes events, only EventQuery reads them.
    @Test
    void ff06_cqrs_is_respected() throws IOException {
        for (Path f : allMain()) {
            String t = text(f), name = f.getFileName().toString();
            if (t.contains("INTO events") || t.contains("UPDATE events") || t.contains("DELETE FROM events"))
                assertEquals("EventCommand.java", name, "events written outside EventCommand");
            if (t.replace("DELETE FROM events", "").contains("FROM events"))
                assertEquals("EventQuery.java", name, "events read outside EventQuery");
        }
        for (Method m : EventCommand.class.getDeclaredMethods())
            if (!m.isSynthetic()) assertEquals(void.class, m.getReturnType(), "EventCommand must not read: " + m);
        for (Method m : EventQuery.class.getDeclaredMethods())
            if (!m.isSynthetic()) assertNotEquals(void.class, m.getReturnType(), "EventQuery must not write: " + m);

        Pattern q = Pattern.compile("class\\s+(\\w+Query)\\b([^{]*)\\{");
        Pattern c = Pattern.compile("class\\s+(\\w+Command)\\b([^{]*)\\{");
        for (String s : SERVICES)
            for (Path f : files(s)) {
                String t = text(f);
                Matcher mq = q.matcher(t);
                while (mq.find()) assertTrue(mq.group(2).contains("extends EventQuery"), mq.group(1) + " must extend EventQuery");
                Matcher mc = c.matcher(t);
                while (mc.find()) assertTrue(mc.group(2).contains("extends EventCommand"), mc.group(1) + " must extend EventCommand");
            }
    }

    // FF-07 Event catalogue: names and contents of every event.
    @Test
    void ff07_events_match_the_catalogue() {
        Map<String, List<String>> expected = Map.of(
                "periodo.encerrado", List.of("id", "periodo", "elapsed"),
                "relato.recebido", List.of("id", "origem", "periodo", "panelId", "message"),
                "consumo.medido", List.of("id", "origem", "periodo", "panelId", "quantity"),
                "producao.medida", List.of("id", "origem", "periodo", "panelId", "quantity"),
                "saldo.calculado", List.of("id", "periodo", "totalProducao", "totalConsumo", "saldo", "excedente"),
                "excedente.iniciado", List.of("id", "periodo", "saldo"),
                "excedente.terminado", List.of("id", "periodo", "saldo"),
                "producao.anomala", List.of("id", "periodo", "panelId", "production", "neighbourMean"),
                "anomalia.classificada", List.of("id", "panelId", "classification"));
        assertEquals(expected.keySet(), Events.TYPES.keySet());
        expected.forEach((type, fields) -> {
            RecordComponent[] rc = Events.TYPES.get(type).getRecordComponents();
            assertEquals(fields, Arrays.stream(rc).map(RecordComponent::getName).toList(), type);
            assertEquals(long.class, rc[0].getType(), type + ": id must be a number (incremental)");
        });
        assertEquals(List.of("causa", "justificacao"),
                Arrays.stream(Events.Classification.class.getRecordComponents()).map(RecordComponent::getName).toList());
    }

    // FF-08 Extensibility: the triagem service only knows IModel, never a concrete model.
    @Test
    void ff08_triagem_depends_on_imodel_only() throws Exception {
        Class<?> imodel = Class.forName("arquiterua.triagem.IModel");
        for (String name : List.of("FakeModel", "RealModel"))
            assertTrue(imodel.isAssignableFrom(Class.forName("arquiterua.triagem." + name)), name + " must implement IModel");
        for (String name : List.of("AIModelHandler", "TriagemSetup", "TriagemListener", "AIAnswerEventBuilder")) {
            Class<?> c = Class.forName("arquiterua.triagem." + name);
            for (var field : c.getDeclaredFields())
                assertFalse(field.getType().getSimpleName().matches("FakeModel|RealModel"), name + " is tied to a concrete model");
        }
        assertTrue(Arrays.stream(Class.forName("arquiterua.triagem.AIModelHandler").getDeclaredFields())
                .anyMatch(f -> f.getType() == imodel), "AIModelHandler must use IModel");
    }

    // FF-09 Only the composition root picks the concrete model.
    @Test
    void ff09_concrete_models_are_chosen_only_in_triagem_service() throws IOException {
        Set<String> users = new TreeSet<>();
        for (Path f : allMain()) {
            String t = text(f);
            if (t.contains("FakeModel") || t.contains("RealModel")) users.add(f.getFileName().toString());
        }
        assertEquals(Set.of("Triagem.java", "TriagemService.java"), users);
    }

    // FF-10 AI failure must not reach the other services: nobody else knows the model.
    @Test
    void ff10_ai_is_isolated_in_triagem() throws IOException {
        for (String s : SERVICES) {
            if (s.equals("triagem")) continue;
            for (Path f : files(s)) {
                String t = text(f);
                assertFalse(t.contains("IModel") || t.contains("AIModelHandler"), f + " depends on the AI model");
            }
        }
    }
}