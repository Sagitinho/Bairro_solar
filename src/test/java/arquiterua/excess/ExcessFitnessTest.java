package arquiterua.excess;

import arquiterua.common.*;
import arquiterua.common.Events.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExcessFitnessTest {
    @TempDir Path dir;
    Db db;
    InMemoryBroker broker;
    ExcessCalcManager manager;

    @BeforeEach
    void setUp() {
        db = new Db(dir.resolve("excess.db").toString());
        broker = new InMemoryBroker();
        manager = new ExcessCalcManager(new ExcessCalc(), new ExcessCalcEval(new IdGenerator(db)),
                new ExcessCalcSender(broker), db);
        new ExcessCalcListener(broker, db,
                new ExcessEventHandler(new ExcessEventCommand(db), new ExcessEventQuery(db), manager, db));
    }

    @Test
    void ff27_saldo_calculado_and_excess_transitions() {
        broker.publish(new ProducaoMedida(1, "A", 1, "A", 15.0));
        broker.publish(new ConsumoMedido(1, "h1", 1, "A", 5.0));
        broker.publish(new PeriodoEncerrado(1, 1, 900));

        List<SaldoCalculado> saldos = broker.published(SaldoCalculado.class);
        assertEquals(1, saldos.size());
        assertEquals(10.0, saldos.get(0).saldo(), 0.001);
        assertTrue(saldos.get(0).excedente());
        assertEquals(1, broker.published(ExcedenteIniciado.class).size());

        broker.publish(new ProducaoMedida(2, "A", 2, "A", 12.0));
        broker.publish(new ConsumoMedido(2, "h1", 2, "A", 6.0));
        broker.publish(new PeriodoEncerrado(2, 2, 900));
        assertEquals(2, broker.published(SaldoCalculado.class).size());
        assertEquals(1, broker.published(ExcedenteIniciado.class).size());

        broker.publish(new ProducaoMedida(3, "A", 3, "A", 4.0));
        broker.publish(new ConsumoMedido(3, "h1", 3, "A", 8.0));
        broker.publish(new PeriodoEncerrado(3, 3, 900));
        assertEquals(1, broker.published(ExcedenteTerminado.class).size());
    }

    @Test
    void ff28_duplicates_count_once_and_late_values_are_audited_without_altering_saldo() {
        broker.publish(new ProducaoMedida(1, "A", 1, "A", 10.0));
        broker.publish(new ProducaoMedida(1, "A", 1, "A", 10.0));
        broker.publish(new ProducaoMedida(99, "A", 1, "A", 10.0));
        broker.publish(new ConsumoMedido(1, "h1", 1, "A", 4.0));
        broker.publish(new PeriodoEncerrado(1, 1, 900));

        assertEquals(6.0, broker.published(SaldoCalculado.class).get(0).saldo(), 0.001);

        broker.publish(new ConsumoMedido(2, "h2", 1, "A", 3.0));
        assertEquals(1, manager.lateAuditCount());
        assertEquals(List.of(6.0), manager.publishedSaldos());
    }
}