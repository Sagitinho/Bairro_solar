package arquiterua.simulator;

import arquiterua.common.*;
import arquiterua.common.Events.*;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.File;
import java.util.*;

public final class SimulatorService {
    private SimulatorService() {}

    private static final class SimulatorSender extends EventSender {
        SimulatorSender(EventBroker b) { super(b); }
        void sendEvent(Event e) { send(e); }
    }

    public static void start() throws Exception {
        Db db = Config.openDb("simulator");
        EventBroker broker = RabbitBroker.fromEnv();
        SimulatorSender sender = new SimulatorSender(broker);
        IdGenerator ids = new IdGenerator(db);

        long startupWait = Long.parseLong(Config.env("STARTUP_WAIT_SECONDS", "4"));
        if (startupWait > 0) Thread.sleep(startupWait * 1000);

        String path = Config.env("SCENARIO_FILE", "/simulador/cenario_principal.json");
        File f = new File(path);
        if (!f.exists()) f = new File("simulador/cenario_principal.json");

        long periodDelayMs = Long.parseLong(Config.env("PERIOD_DELAY_MS", "0"));
        runScenario(EventCodec.mapper().readTree(f), sender, ids, periodDelayMs);
        System.out.println("[simulator] cenário concluído: " + f.getName());
    }

    static void runScenario(JsonNode scenario, SimulatorSender sender, IdGenerator ids, long periodDelayMs)
            throws InterruptedException {
        Map<String, String> houseToPanel = new LinkedHashMap<>();
        scenario.path("casas").forEach(c -> houseToPanel.put(c.path("id").asText(), c.path("panelId").asText()));

        List<String> telhados = new ArrayList<>();
        scenario.path("telhados").forEach(t -> telhados.add(t.path("id").asText()));

        for (JsonNode p : scenario.path("periodos")) {
            long periodo = p.path("periodo").asLong();
            long elapsed = p.path("elapsed").asLong(900);

            Set<String> duplicados = new HashSet<>();
            p.path("duplicados").forEach(d -> duplicados.add(d.asText()));

            Set<String> atrasados = new HashSet<>();
            p.path("atrasados").forEach(a -> atrasados.add(a.asText()));

            List<Event> gatewayDelayedBuffer = new ArrayList<>();

            JsonNode prods = p.path("producoes");
            for (String telhadoId : telhados) {
                if (!prods.has(telhadoId)) continue;
                double qty = prods.get(telhadoId).asDouble();
                Event ev = new ProducaoMedida(ids.next(Events.PRODUCAO_MEDIDA), telhadoId, periodo, telhadoId, qty);
                if (atrasados.contains(telhadoId)) {
                    gatewayDelayedBuffer.add(ev);
                } else {
                    sendThroughGateway(sender, ev, duplicados.contains(telhadoId));
                }
            }

            JsonNode cons = p.path("consumos");
            for (Map.Entry<String, String> entry : houseToPanel.entrySet()) {
                String houseId = entry.getKey();
                if (!cons.has(houseId)) continue;
                double qty = cons.get(houseId).asDouble();
                Event ev = new ConsumoMedido(ids.next(Events.CONSUMO_MEDIDO), houseId, periodo, entry.getValue(), qty);
                if (atrasados.contains(houseId)) {
                    gatewayDelayedBuffer.add(ev);
                } else {
                    sendThroughGateway(sender, ev, duplicados.contains(houseId));
                }
            }

            for (JsonNode r : p.path("relatos")) {
                sender.sendEvent(new RelatoRecebido(ids.next(Events.RELATO_RECEBIDO),
                        r.path("origem").asText("membro"), periodo, r.path("panelId").asText(), r.path("message").asText()));
            }

            sender.sendEvent(new PeriodoEncerrado(ids.next(Events.PERIODO_ENCERRADO), periodo, elapsed));

            for (Event delayed : gatewayDelayedBuffer) {
                String origem = ((Event.MeasurementEvent) delayed).origem();
                sendThroughGateway(sender, delayed, duplicados.contains(origem));
            }

            if (periodDelayMs > 0) Thread.sleep(periodDelayMs);
        }
    }

    private static void sendThroughGateway(SimulatorSender sender, Event ev, boolean duplicate) {
        sender.sendEvent(ev);
        if (duplicate) sender.sendEvent(ev);
    }
}