package arquiterua.roof;

import arquiterua.common.*;
import arquiterua.common.Events.PeriodoEncerrado;
import arquiterua.common.Events.ProducaoAnomala;
import arquiterua.common.Events.ProducaoMedida;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RoofFitnessTest {
    @TempDir Path dir;
    Db db;
    InMemoryBroker broker;
    ProducerService service;
    EventProducerSender sender;

    @BeforeEach
    void setUp() {
        db = new Db(dir.resolve("roof.db").toString());
        broker = new InMemoryBroker();
        service = new ProducerService(db);
        sender = new EventProducerSender(broker, new IdGenerator(db));
        service.save(new PanelEntity("A", 10, List.of("B", "C", "D")));
        service.save(new PanelEntity("B", 10, List.of("A", "C", "D")));
        service.save(new PanelEntity("C", 10, List.of("A", "B", "D")));
        service.save(new PanelEntity("D", 10, List.of("A", "B", "C")));
        new RoofListener(broker, db, new ProducerQuery(db), new ProducerCommand(db),
                service, new ProducerAnomaly(service, sender));
    }

    @Test
    void ff23_40_percent_or_more_below_mean_is_anomaly() {
        broker.publish(new ProducaoMedida(1, "A", 1, "A", 6.0));
        broker.publish(new ProducaoMedida(2, "B", 1, "B", 10.0));
        broker.publish(new ProducaoMedida(3, "C", 1, "C", 10.0));
        broker.publish(new ProducaoMedida(4, "D", 1, "D", 10.0));
        broker.publish(new PeriodoEncerrado(1, 1, 900));

        List<ProducaoAnomala> found = broker.published(ProducaoAnomala.class);
        assertEquals(1, found.size());
        assertEquals("A", found.get(0).panelId());
    }

    @Test
    void ff24_less_than_3_neighbours_received_does_not_trigger() {
        broker.publish(new ProducaoMedida(1, "A", 1, "A", 2.0));
        broker.publish(new ProducaoMedida(2, "B", 1, "B", 10.0));
        broker.publish(new ProducaoMedida(3, "C", 1, "C", 10.0));
        broker.publish(new PeriodoEncerrado(1, 1, 900));

        assertTrue(broker.published(ProducaoAnomala.class).isEmpty());
    }

    @Test
    void ff25_whole_street_drops_no_anomaly() {
        broker.publish(new ProducaoMedida(1, "A", 1, "A", 3.0));
        broker.publish(new ProducaoMedida(2, "B", 1, "B", 3.1));
        broker.publish(new ProducaoMedida(3, "C", 1, "C", 2.9));
        broker.publish(new ProducaoMedida(4, "D", 1, "D", 3.0));
        broker.publish(new PeriodoEncerrado(1, 1, 900));

        assertTrue(broker.published(ProducaoAnomala.class).isEmpty());
    }
}