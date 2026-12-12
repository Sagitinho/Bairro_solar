package arquiterua.house;

import arquiterua.common.*;
import arquiterua.common.Events.ConsumoMedido;
import arquiterua.common.Events.RelatoRecebido;

import java.util.*;

class HouseEntity {
    private final String id;
    private final String panelId;
    private boolean excessPeriod;
    private final double consumption;
    private final EventRelatoSender relatoSender;

    HouseEntity(String id, String panelId, boolean excessPeriod, double consumption, EventRelatoSender relatoSender) {
        this.id = id; this.panelId = panelId; this.excessPeriod = excessPeriod;
        this.consumption = consumption; this.relatoSender = relatoSender;
    }
    String id() { return id; }
    String panelId() { return panelId; }
    boolean excessPeriod() { return excessPeriod; }
    void setExcessPeriod(boolean b) { excessPeriod = b; }
    double consumption() { return consumption; }

    void report(String message) { relatoSender.send(id, 0, panelId, message); }
}

class HouseService {
    private final Db db;
    private final EventRelatoSender relatoSender;

    HouseService(Db db, EventRelatoSender relatoSender) {
        this.db = db; this.relatoSender = relatoSender;
        db.exec("CREATE TABLE IF NOT EXISTS houses (id TEXT PRIMARY KEY, panel_id TEXT NOT NULL, "
                + "excess_period INTEGER NOT NULL DEFAULT 0, consumption REAL NOT NULL)");
    }

    void saveConfig(String id, String panelId, double consumption) {
        db.exec("INSERT INTO houses(id, panel_id, excess_period, consumption) VALUES(?, ?, 0, ?) "
                + "ON CONFLICT(id) DO UPDATE SET panel_id = excluded.panel_id, consumption = excluded.consumption",
                id, panelId, consumption);
    }

    void save(HouseEntity h) {
        db.exec("UPDATE houses SET excess_period = ? WHERE id = ?", h.excessPeriod() ? 1 : 0, h.id());
    }

    private List<HouseEntity> select(String where, Object... params) {
        return db.query("SELECT id, panel_id, excess_period, consumption FROM houses " + where + " ORDER BY id",
                rs -> new HouseEntity(rs.getString(1), rs.getString(2), rs.getInt(3) == 1, rs.getDouble(4), relatoSender),
                params);
    }

    List<HouseEntity> findAll() { return select(""); }
    Optional<HouseEntity> findById(String id) { return select("WHERE id = ?", id).stream().findFirst(); }
}

class HouseQuery extends EventQuery { HouseQuery(Db db) { super(db); } }
class HouseCommand extends EventCommand { HouseCommand(Db db) { super(db); } }

class EventHouseSender extends EventSender {
    private final IdGenerator ids;
    EventHouseSender(EventBroker broker, IdGenerator ids) { super(broker); this.ids = ids; }

    void sendConsumo(String houseId, long periodo, String panelId, double quantity) {
        send(new ConsumoMedido(ids.next(Events.CONSUMO_MEDIDO), houseId, periodo, panelId, quantity));
    }
}

class EventRelatoSender extends EventSender {
    private final IdGenerator ids;
    EventRelatoSender(EventBroker broker, IdGenerator ids) { super(broker); this.ids = ids; }

    void send(String origem, long periodo, String panelId, String message) {
        send(new RelatoRecebido(ids.next(Events.RELATO_RECEBIDO), origem, periodo, panelId, message));
    }
}

class ExcessHouseUpdate {
    private final HouseService service;
    ExcessHouseUpdate(HouseService service) { this.service = service; }

    void update(List<HouseEntity> houses, boolean excess) {
        for (HouseEntity h : houses) {
            h.setExcessPeriod(excess);
            service.save(h);
        }
    }
}

class HouseMonitor {
    private final HouseService service;
    private final ExcessHouseUpdate update;

    HouseMonitor(HouseService service, ExcessHouseUpdate update) {
        this.service = service; this.update = update;
    }

    void handle(Event e) {
        switch (e.type()) {
            case Events.EXCEDENTE_INICIADO -> update.update(service.findAll(), true);
            case Events.EXCEDENTE_TERMINADO -> update.update(service.findAll(), false);
            default -> { }
        }
    }
}

class HouseListener {
    HouseListener(EventBroker broker, Db db, HouseQuery query, HouseCommand command, HouseMonitor monitor) {
        for (String type : List.of(Events.EXCEDENTE_INICIADO, Events.EXCEDENTE_TERMINADO)) {
            broker.subscribe("house", type, new IdempotentConsumer(db, "house", e -> {
                if (query.exists(e.type(), e.id())) return;
                command.save(e);
                monitor.handle(e);
            }));
        }
    }
}