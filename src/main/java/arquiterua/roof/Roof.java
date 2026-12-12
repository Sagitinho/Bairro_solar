package arquiterua.roof;

import arquiterua.common.*;
import arquiterua.common.Events.PeriodoEncerrado;
import arquiterua.common.Events.ProducaoAnomala;
import arquiterua.common.Events.ProducaoMedida;

import java.util.*;
import java.util.stream.Collectors;

record PanelEntity(String id, double production, List<String> neighbours) { }

class ProducerService {
    private final Db db;

    ProducerService(Db db) {
        this.db = db;
        db.exec("CREATE TABLE IF NOT EXISTS panels (id TEXT PRIMARY KEY, production REAL NOT NULL, neighbours TEXT NOT NULL)");
        db.exec("CREATE TABLE IF NOT EXISTS roof_medicoes (panel_id TEXT NOT NULL, periodo INTEGER NOT NULL, "
                + "quantity REAL NOT NULL, PRIMARY KEY (panel_id, periodo))");
    }

    void save(PanelEntity p) {
        db.exec("INSERT INTO panels(id, production, neighbours) VALUES(?, ?, ?) "
                + "ON CONFLICT(id) DO UPDATE SET production = excluded.production, neighbours = excluded.neighbours",
                p.id(), p.production(), String.join(",", p.neighbours()));
    }

    void saveMeasurement(String panelId, long periodo, double quantity) {
        long lastClosed = db.kvGet("last_closed_periodo").map(Long::parseLong).orElse(0L);
        if (periodo <= lastClosed) return;
        db.exec("INSERT OR IGNORE INTO roof_medicoes(panel_id, periodo, quantity) VALUES(?, ?, ?)",
                panelId, periodo, quantity);
    }

    Map<String, Double> measurementsForPeriod(long periodo) {
        List<Map.Entry<String, Double>> rows = db.query(
                "SELECT panel_id, quantity FROM roof_medicoes WHERE periodo = ?",
                rs -> Map.entry(rs.getString(1), rs.getDouble(2)), periodo);
        return rows.stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a));
    }

    void markClosed(long periodo) {
        long lastClosed = db.kvGet("last_closed_periodo").map(Long::parseLong).orElse(0L);
        if (periodo > lastClosed) db.kvSet("last_closed_periodo", Long.toString(periodo));
    }

    List<PanelEntity> findAll() {
        return db.query("SELECT id, production, neighbours FROM panels ORDER BY id", rs -> {
            String n = rs.getString(3);
            return new PanelEntity(rs.getString(1), rs.getDouble(2),
                    n.isBlank() ? List.of() : Arrays.asList(n.split(",")));
        });
    }
}

class ProducerQuery extends EventQuery { ProducerQuery(Db db) { super(db); } }
class ProducerCommand extends EventCommand { ProducerCommand(Db db) { super(db); } }

class EventProducerSender extends EventSender {
    private final IdGenerator ids;

    EventProducerSender(EventBroker broker, IdGenerator ids) { super(broker); this.ids = ids; }

    void sendMedida(String panelId, long periodo, double quantity) {
        send(new ProducaoMedida(ids.next(Events.PRODUCAO_MEDIDA), panelId, periodo, panelId, quantity));
    }

    void sendAnomala(long periodo, String panelId, double production, double neighbourMean) {
        send(new ProducaoAnomala(ids.next(Events.PRODUCAO_ANOMALA), periodo, panelId, production, neighbourMean));
    }
}

class ProducerAnomaly {
    private static final double MAX_RATIO_FOR_ANOMALY = 0.60;
    private static final int MIN_NEIGHBOURS = 3;

    private final ProducerService service;
    private final EventProducerSender sender;

    ProducerAnomaly(ProducerService service, EventProducerSender sender) {
        this.service = service; this.sender = sender;
    }

    void run(long periodo) {
        Map<String, Double> received = service.measurementsForPeriod(periodo);
        for (PanelEntity p : service.findAll()) {
            Double val = received.get(p.id());
            if (val == null) continue;

            List<Double> neighbourValues = p.neighbours().stream()
                    .map(received::get)
                    .filter(Objects::nonNull)
                    .toList();

            if (neighbourValues.size() < MIN_NEIGHBOURS) continue;

            double mean = neighbourValues.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
            if (mean > 0 && val <= MAX_RATIO_FOR_ANOMALY * mean) {
                sender.sendAnomala(periodo, p.id(), val, mean);
            }
        }
    }
}

class RoofListener {
    RoofListener(EventBroker broker, Db db, ProducerQuery query, ProducerCommand command,
                 ProducerService service, ProducerAnomaly anomaly) {
        broker.subscribe("roof", Events.PRODUCAO_MEDIDA, new IdempotentConsumer(db, "roof", e -> {
            command.save(e);
            ProducaoMedida pm = (ProducaoMedida) e;
            service.saveMeasurement(pm.panelId(), pm.periodo(), pm.quantity());
        }));
        broker.subscribe("roof", Events.PERIODO_ENCERRADO, new IdempotentConsumer(db, "roof", e -> {
            if (query.exists(e.type(), e.id())) return;
            command.save(e);
            PeriodoEncerrado pe = (PeriodoEncerrado) e;
            service.markClosed(pe.periodo());
            anomaly.run(pe.periodo());
        }));
    }
}