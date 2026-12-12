package arquiterua.triagem;

import arquiterua.common.*;
import arquiterua.common.Events.AnomaliaClassificada;
import com.fasterxml.jackson.databind.JsonNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

public final class TriagemService {
    private TriagemService() {}

    public static void start() {
        Db db = Config.openDb("triagem");
        EventBroker broker = RabbitBroker.fromEnv();
        boolean real = "real".equalsIgnoreCase(Config.env("MODEL_IMPL", "fake"));
        Duration timeout = Duration.ofSeconds(Long.parseLong(Config.env("MODEL_TIMEOUT_SECONDS", real ? "60" : "10")));
        Duration minInterval = Duration.ofSeconds(Long.parseLong(Config.env("MODEL_MIN_INTERVAL_SECONDS", "0")));
        IModel model = real ? new RealModel(OllamaClient.fromEnv(timeout)) : new FakeModel();
        AIAnswerEventBuilder builder = new AIAnswerEventBuilder(new IdGenerator(db), new AIEventSender(broker));
        AIModelHandler handler = new AIModelHandler(model, timeout, minInterval, builder, new DecisionLog(db));
        new TriagemListener(broker, db, new TriagemCommand(db), new TriagemSetup(new TriagemQuery(db), handler));
        System.out.println("triagem service running with " + model.getClass().getSimpleName());
    }

    public static void runEvals(String mode) throws Exception {
        boolean real = "real".equalsIgnoreCase(mode);
        Path evalsDir = Path.of(Config.env("EVALS_DIR", "evals"));
        Duration timeout = Duration.ofSeconds(Long.parseLong(Config.env("MODEL_TIMEOUT_SECONDS", real ? "60" : "10")));
        IModel model = real ? new RealModel(OllamaClient.fromEnv(timeout)) : new FakeModel();

        Path tmpDb = Files.createTempFile("evals-", ".db");
        Db db = new Db(tmpDb.toString());
        List<AnomaliaClassificada> published = new ArrayList<>();
        EventBroker localBroker = new EventBroker() {
            @Override public boolean publish(Event e) {
                if (e instanceof AnomaliaClassificada ac) published.add(ac);
                return true;
            }
            @Override public void subscribe(String s, String t, java.util.function.Consumer<Event> h) {}
        };

        DecisionLog log = new DecisionLog(db);
        AIModelHandler handler = new AIModelHandler(model, timeout, Duration.ZERO,
                new AIAnswerEventBuilder(new IdGenerator(db), new AIEventSender(localBroker)), log);

        List<Path> files;
        try (Stream<Path> s = Files.list(evalsDir)) {
            files = s.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }

        int correct = 0;
        long anomalyId = 1;
        for (Path f : files) {
            JsonNode n = EventCodec.mapper().readTree(f.toFile());
            String nome = n.path("nome").asText(f.getFileName().toString());
            String panelId = n.path("panelId").asText();
            double prod = n.path("production").asDouble();
            double mean = n.path("neighbourMean").asDouble();
            List<Double> history = new ArrayList<>();
            n.path("history").forEach(v -> history.add(v.asDouble()));
            List<String> reports = new ArrayList<>();
            n.path("reports").forEach(r -> reports.add(TriagemSetup.sanitize(r.asText())));
            String expected = n.path("expectedCause").asText();

            int before = published.size();
            handler.handle(new ModelInput(anomalyId++, panelId, prod, mean, history, reports));
            AnomaliaClassificada res = published.get(before);
            DecisionLog.Entry entry = log.all().get(log.all().size() - 1);

            boolean ok = expected.equals(res.classification().causa());
            if (ok) correct++;
            System.out.printf("[EVAL] %s | expected=%s | got=%s | source=%s | ok=%s%n  raw=%s%n",
                    nome, expected, res.classification().causa(), entry.source(), ok, entry.response());
        }
        System.out.printf("=== EVALS (%s): %d/%d causas certas ===%n",
                real ? "REAL" : "FAKE", correct, files.size());
        Files.deleteIfExists(tmpDb);
        if (!real && correct != files.size()) {
            throw new IllegalStateException("Fake evals failed: " + correct + "/" + files.size());
        }
    }
}