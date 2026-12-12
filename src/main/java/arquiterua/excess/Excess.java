package arquiterua.excess;

import arquiterua.common.*;
import arquiterua.common.Events.*;

import java.util.List;

class ExcessEventQuery extends EventQuery { ExcessEventQuery(Db db) { super(db); } }
class ExcessEventCommand extends EventCommand { ExcessEventCommand(Db db) { super(db); } }

class ExcessCalc {
    double saldo(double totalProducao, double totalConsumo) {
        return totalProducao - totalConsumo;
    }
}

class ExcessCalcEval {
    private final IdGenerator ids;
    ExcessCalcEval(IdGenerator ids) { this.ids = ids; }

    SaldoCalculado buildSaldo(long periodo, double totalProducao, double totalConsumo, double saldo) {
        return new SaldoCalculado(ids.next(Events.SALDO_CALCULADO), periodo, totalProducao, totalConsumo, saldo, saldo > 0);
    }

    Event buildExcedenteChange(long periodo, double saldo) {
        return saldo > 0
                ? new ExcedenteIniciado(ids.next(Events.EXCEDENTE_INICIADO), periodo, saldo)
                : new ExcedenteTerminado(ids.next(Events.EXCEDENTE_TERMINADO), periodo, saldo);
    }
}

class ExcessCalcSender extends EventSender {
    ExcessCalcSender(EventBroker broker) { super(broker); }
    void sendEvent(Event e) { send(e); }
}

class ExcessCalcManager {
    private final ExcessCalc calc;
    private final ExcessCalcEval eval;
    private final ExcessCalcSender sender;
    private final Db db;

    ExcessCalcManager(ExcessCalc calc, ExcessCalcEval eval, ExcessCalcSender sender, Db db) {
        this.calc = calc; this.eval = eval; this.sender = sender; this.db = db;
        db.exec("CREATE TABLE IF NOT EXISTS medicoes_periodo ("
                + "type TEXT NOT NULL, origem TEXT NOT NULL, periodo INTEGER NOT NULL, "
                + "panel_id TEXT, quantity REAL NOT NULL, PRIMARY KEY (type, origem, periodo))");
        db.exec("CREATE TABLE IF NOT EXISTS valores_atrasados ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, event_id INTEGER NOT NULL, "
                + "origem TEXT NOT NULL, periodo INTEGER NOT NULL, panel_id TEXT, quantity REAL NOT NULL, "
                + "received_at TEXT DEFAULT CURRENT_TIMESTAMP)");
        db.exec("CREATE TABLE IF NOT EXISTS saldos ("
                + "periodo INTEGER PRIMARY KEY, total_producao REAL NOT NULL, total_consumo REAL NOT NULL, "
                + "saldo REAL NOT NULL, excedente INTEGER NOT NULL)");
    }

    synchronized void recordMeasurement(Event.MeasurementEvent m) {
        long lastClosed = db.kvGet("last_closed_periodo").map(Long::parseLong).orElse(0L);
        if (m.periodo() <= lastClosed) {
            db.exec("INSERT INTO valores_atrasados(type, event_id, origem, periodo, panel_id, quantity) VALUES(?, ?, ?, ?, ?, ?)",
                    m.type(), m.id(), m.origem(), m.periodo(), m.panelId(), m.quantity());
            System.out.println("[audit] valor atrasado guardado: " + m.type()
                    + " origem=" + m.origem() + " periodo=" + m.periodo() + " qty=" + m.quantity());
            return;
        }
        db.exec("INSERT OR IGNORE INTO medicoes_periodo(type, origem, periodo, panel_id, quantity) VALUES(?, ?, ?, ?, ?)",
                m.type(), m.origem(), m.periodo(), m.panelId(), m.quantity());
    }

    synchronized void closePeriod(long periodo) {
        if (!db.query("SELECT 1 FROM saldos WHERE periodo = ?", rs -> 1, periodo).isEmpty()) return;

        double totalProd = sumForPeriod(Events.PRODUCAO_MEDIDA, periodo);
        double totalCons = sumForPeriod(Events.CONSUMO_MEDIDO, periodo);
        double saldo = calc.saldo(totalProd, totalCons);
        boolean excedente = saldo > 0;

        long lastClosed = db.kvGet("last_closed_periodo").map(Long::parseLong).orElse(0L);
        if (periodo > lastClosed) db.kvSet("last_closed_periodo", Long.toString(periodo));

        db.exec("INSERT INTO saldos(periodo, total_producao, total_consumo, saldo, excedente) VALUES(?, ?, ?, ?, ?)",
                periodo, totalProd, totalCons, saldo, excedente ? 1 : 0);

        SaldoCalculado saldoEv = eval.buildSaldo(periodo, totalProd, totalCons, saldo);
        sender.sendEvent(saldoEv);
        System.out.printf("[saldo] periodo=%d producao=%.2f consumo=%.2f saldo=%.2f excedente=%s%n",
                periodo, totalProd, totalCons, saldo, excedente);

        boolean wasInExcess = db.kvGet("community_excess").map("1"::equals).orElse(false);
        if (excedente != wasInExcess) {
            db.kvSet("community_excess", excedente ? "1" : "0");
            sender.sendEvent(eval.buildExcedenteChange(periodo, saldo));
        }
    }

    private double sumForPeriod(String type, long periodo) {
        List<Double> res = db.query("SELECT COALESCE(SUM(quantity), 0.0) FROM medicoes_periodo WHERE type = ? AND periodo = ?",
                rs -> rs.getDouble(1), type, periodo);
        return res.isEmpty() ? 0.0 : res.get(0);
    }

    List<Double> publishedSaldos() {
        return db.query("SELECT saldo FROM saldos ORDER BY periodo", rs -> rs.getDouble(1));
    }

    int lateAuditCount() {
        return db.query("SELECT COUNT(*) FROM valores_atrasados", rs -> rs.getInt(1)).get(0);
    }
}

class ExcessEventHandler {
    private final ExcessEventCommand command;
    private final ExcessEventQuery query;
    private final ExcessCalcManager manager;
    private final Db db;

    ExcessEventHandler(ExcessEventCommand command, ExcessEventQuery query, ExcessCalcManager manager, Db db) {
        this.command = command; this.query = query; this.manager = manager; this.db = db;
    }

    synchronized void handle(Event e) {
        command.save(e);
        if (e instanceof Event.MeasurementEvent m) {
            manager.recordMeasurement(m);
        } else if (e instanceof PeriodoEncerrado pe) {
            manager.closePeriod(pe.periodo());
        }
    }
}

class ExcessCalcListener {
    ExcessCalcListener(EventBroker broker, Db db, ExcessEventHandler handler) {
        for (String type : List.of(Events.PRODUCAO_MEDIDA, Events.CONSUMO_MEDIDO, Events.PERIODO_ENCERRADO)) {
            broker.subscribe("excess", type, new IdempotentConsumer(db, "excess", handler::handle));
        }
    }
}