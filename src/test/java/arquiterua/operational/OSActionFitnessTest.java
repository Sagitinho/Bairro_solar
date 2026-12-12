package arquiterua.operational;

import arquiterua.common.Db;
import arquiterua.common.Events.AnomaliaClassificada;
import arquiterua.common.Events.Classification;
import arquiterua.common.Events.ExcedenteIniciado;
import arquiterua.common.Events.ExcedenteTerminado;
import arquiterua.common.InMemoryBroker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OSActionFitnessTest {
    @TempDir Path dir;

    private static String run(String causa) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream old = System.out;
        System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
        try {
            new OSAction().execute(new AnomaliaClassificada(1, "A", new Classification(causa, "x")));
        } finally {
            System.setOut(old);
        }
        return out.toString(StandardCharsets.UTF_8).trim();
    }

    @Test
    void ff37_actions_per_cause() {
        assertEquals("Cause: sombra, Action: nothing", run("sombra"));
        assertEquals("Cause: sujidade, Action: Users with panel id A alerted!", run("sujidade"));
        assertEquals("Cause: avaria, Action: Managers has been notified!", run("avaria"));
    }

    @Test
    void ff37b_aviso_and_painel_receive_excess_changes_independently() {
        Db db = new Db(dir.resolve("op.db").toString());
        InMemoryBroker broker = new InMemoryBroker();
        List<String> avisoSeen = new ArrayList<>();
        List<String> painelSeen = new ArrayList<>();

        new OperationalServiceListener(broker, db, new OPCommand(db), new OSAction(db),
                new AvisoConsumer() {
                    @Override void onEvent(arquiterua.common.Event e) {
                        avisoSeen.add(e.type());
                        super.onEvent(e);
                    }
                },
                new PainelConsumer() {
                    @Override void onEvent(arquiterua.common.Event e) {
                        painelSeen.add(e.type());
                        super.onEvent(e);
                    }
                });

        broker.publish(new ExcedenteIniciado(1, 1, 10.0));
        broker.publish(new ExcedenteTerminado(1, 2, -2.0));
        assertEquals(List.of("excedente.iniciado", "excedente.terminado"), avisoSeen);
        assertEquals(List.of("excedente.iniciado", "excedente.terminado"), painelSeen);
    }
}