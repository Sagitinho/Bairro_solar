package arquiterua.roof;

import arquiterua.common.*;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class RoofService {
    private RoofService() {}

    public static void start() throws Exception {
        Db db = Config.openDb("roof");
        ProducerService service = new ProducerService(db);
        JsonNode panels = EventCodec.mapper().readTree(new File(Config.env("PANELS_CONFIG", "/config/panels.json")));
        for (JsonNode p : panels) {
            List<String> neighbours = new ArrayList<>();
            p.path("neighbours").forEach(n -> neighbours.add(n.asText()));
            service.save(new PanelEntity(p.path("id").asText(), p.path("production").asDouble(), neighbours));
        }
        EventBroker broker = RabbitBroker.fromEnv();
        EventProducerSender sender = new EventProducerSender(broker, new IdGenerator(db));
        new RoofListener(broker, db, new ProducerQuery(db), new ProducerCommand(db),
                service, new ProducerAnomaly(service, sender));
        System.out.println("roof service running");
    }
}