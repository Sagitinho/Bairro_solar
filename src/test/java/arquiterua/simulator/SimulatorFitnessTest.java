package arquiterua.simulator;

import arquiterua.common.*;
import arquiterua.common.Events.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SimulatorFitnessTest {
    @TempDir Path dir;

    @Test
    void simulator_reads_scenario_file_and_emits_duplicates_and_delayed_after_close() throws Exception {
        Db db = new Db(dir.resolve("sim.db").toString());
        InMemoryBroker broker = new InMemoryBroker();
        IdGenerator ids = new IdGenerator(db);
        JsonNode scenario = EventCodec.mapper().readTree(new File("simulador/cenario_atrasos_duplicados.json"));

        var ctor = Class.forName("arquiterua.simulator.SimulatorService$SimulatorSender").getDeclaredConstructor(EventBroker.class);
        ctor.setAccessible(true);
        Object sender = ctor.newInstance(broker);
        var run = SimulatorService.class.getDeclaredMethod("runScenario",
                JsonNode.class, sender.getClass(), IdGenerator.class, long.class);
        run.setAccessible(true);
        run.invoke(null, scenario, sender, ids, 0L);

        List<Event> events = broker.published();
        int closeIdx = -1;
        for (int i = 0; i < events.size(); i++) {
            if (events.get(i) instanceof PeriodoEncerrado) { closeIdx = i; break; }
        }
        assertTrue(closeIdx > 0, "medições devem sair antes de periodo.encerrado");
        assertTrue(events.size() > closeIdx + 1, "valores atrasados devem sair depois de periodo.encerrado");
        assertTrue(broker.published(ProducaoMedida.class).stream().filter(p -> p.origem().equals("A")).count() >= 2,
                "duplicado do gateway presente");
    }
}