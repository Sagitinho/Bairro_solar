package arquiterua.operational;

import arquiterua.common.*;
import arquiterua.common.Events.*;

import java.util.List;

class OPCommand extends EventCommand { OPCommand(Db db) { super(db); } }
class OPQuery extends EventQuery { OPQuery(Db db) { super(db); } }

class OSAction {
    private final Db db;

    OSAction() { this(null); }

    OSAction(Db db) {
        this.db = db;
        if (db != null) {
            db.exec("CREATE TABLE IF NOT EXISTS intervencoes ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, panel_id TEXT NOT NULL, "
                    + "causa TEXT NOT NULL, justificacao TEXT, created_at TEXT DEFAULT CURRENT_TIMESTAMP)");
        }
    }

    void execute(AnomaliaClassificada e) {
        String cause = e.classification().causa();
        String action = switch (cause) {
            case "sombra" -> "nothing";
            case "sujidade" -> "Users with panel id " + e.panelId() + " alerted!";
            case "avaria" -> {
                if (db != null) {
                    db.exec("INSERT INTO intervencoes(panel_id, causa, justificacao) VALUES(?, ?, ?)",
                            e.panelId(), cause, e.classification().justificacao());
                }
                yield "Managers has been notified!";
            }
            default -> throw new IllegalArgumentException("unknown cause " + cause);
        };
        System.out.println("Cause: " + cause + ", Action: " + action);
    }
}

class AvisoConsumer {
    void onEvent(Event e) {
        if (e instanceof ExcedenteIniciado ei) {
            System.out.printf("[AVISO] Período %d: Excedente iniciado! Saldo: +%.2f kW — Membros avisados.%n",
                    ei.periodo(), ei.saldo());
        } else if (e instanceof ExcedenteTerminado et) {
            System.out.printf("[AVISO] Período %d: Excedente terminado. Saldo: %.2f kW — Membros avisados.%n",
                    et.periodo(), et.saldo());
        }
    }
}

class PainelConsumer {
    void onEvent(Event e) {
        if (e instanceof ExcedenteIniciado ei) {
            System.out.printf("[PAINEL] Período %d: ESTADO = COM EXCEDENTE (+%.2f kW)%n", ei.periodo(), ei.saldo());
        } else if (e instanceof ExcedenteTerminado et) {
            System.out.printf("[PAINEL] Período %d: ESTADO = SEM EXCEDENTE (%.2f kW)%n", et.periodo(), et.saldo());
        }
    }
}

class OperationalServiceListener {
    OperationalServiceListener(EventBroker broker, Db db, OPCommand command, OSAction action,
                               AvisoConsumer aviso, PainelConsumer painel) {
        broker.subscribe("operational", Events.ANOMALIA_CLASSIFICADA, new IdempotentConsumer(db, "operational", e -> {
            command.save(e);
            action.execute((AnomaliaClassificada) e);
        }));
        broker.subscribe("operational", Events.SALDO_CALCULADO, new IdempotentConsumer(db, "operational", e -> {
            command.save(e);
            SaldoCalculado s = (SaldoCalculado) e;
            System.out.printf("[PAINEL-SALDO] Período %d: Produção=%.2f kW, Consumo=%.2f kW, Saldo=%.2f kW%n",
                    s.periodo(), s.totalProducao(), s.totalConsumo(), s.saldo());
        }));
        for (String type : List.of(Events.EXCEDENTE_INICIADO, Events.EXCEDENTE_TERMINADO)) {
            broker.subscribe("aviso", type, new IdempotentConsumer(db, "aviso", e -> {
                command.save(e);
                aviso.onEvent(e);
            }));
            broker.subscribe("painel", type, new IdempotentConsumer(db, "painel", e -> {
                command.save(e);
                painel.onEvent(e);
            }));
        }
    }
}

public final class OperationalService {
    private OperationalService() {}

    public static void start() {
        Db db = Config.openDb("operational");
        new OperationalServiceListener(RabbitBroker.fromEnv(), db, new OPCommand(db), new OSAction(db),
                new AvisoConsumer(), new PainelConsumer());
        System.out.println("operational service running");
    }
}