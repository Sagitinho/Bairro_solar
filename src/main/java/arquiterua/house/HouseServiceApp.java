package arquiterua.house;

import arquiterua.common.*;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.File;

public final class HouseServiceApp {
    private HouseServiceApp() {}

    public static void start() throws Exception {
        Db db = Config.openDb("house");
        EventBroker broker = RabbitBroker.fromEnv();
        IdGenerator ids = new IdGenerator(db);
        EventRelatoSender relato = new EventRelatoSender(broker, ids);
        HouseService service = new HouseService(db, relato);
        JsonNode houses = EventCodec.mapper().readTree(new File(Config.env("HOUSES_CONFIG", "/config/houses.json")));
        for (JsonNode h : houses)
            service.saveConfig(h.path("id").asText(), h.path("panelId").asText(), h.path("consumption").asDouble());

        HouseMonitor monitor = new HouseMonitor(service, new ExcessHouseUpdate(service));
        new HouseListener(broker, db, new HouseQuery(db), new HouseCommand(db), monitor);
        new HouseApi(Integer.parseInt(Config.env("HTTP_PORT", "8080")), service);
        System.out.println("house service running");
    }
}