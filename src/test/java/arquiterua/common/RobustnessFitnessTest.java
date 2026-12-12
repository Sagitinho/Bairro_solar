package arquiterua.common;

import arquiterua.common.Events.ConsumoMedido;
import arquiterua.common.Events.PeriodoEncerrado;
import arquiterua.common.Events.RelatoRecebido;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RobustnessFitnessTest {
    @TempDir Path dir;

    private static class TestSender extends EventSender {
        TestSender(EventBroker b) { super(b); }
        void go(Event e) { send(e); }
    }

    @Test
    void ff17_duplicates_and_late_events_are_ignored() {
        Db db = new Db(dir.resolve("a.db").toString());
        List<Long> seen = new ArrayList<>();
        IdempotentConsumer c = new IdempotentConsumer(db, e -> seen.add(e.id()));
        c.accept(new PeriodoEncerrado(1, 1, 15));
        c.accept(new PeriodoEncerrado(1, 1, 15));
        c.accept(new PeriodoEncerrado(3, 3, 15));
        c.accept(new PeriodoEncerrado(2, 2, 15));
        assertEquals(List.of(1L, 3L), seen);
    }

    @Test
    void ff17b_same_origin_and_period_counts_once_even_with_new_id() {
        Db db = new Db(dir.resolve("a2.db").toString());
        List<Double> seen = new ArrayList<>();
        IdempotentConsumer c = new IdempotentConsumer(db, e -> seen.add(((ConsumoMedido) e).quantity()));
        c.accept(new ConsumoMedido(1, "h1", 1, "A", 4.0));
        c.accept(new ConsumoMedido(1, "h1", 1, "A", 4.0));
        c.accept(new ConsumoMedido(99, "h1", 1, "A", 4.0));
        c.accept(new ConsumoMedido(2, "h2", 1, "A", 3.0));
        assertEquals(List.of(4.0, 3.0), seen);
    }

    @Test
    void ff18_last_id_is_tracked_per_event_type() {
        Db db = new Db(dir.resolve("b.db").toString());
        List<String> seen = new ArrayList<>();
        IdempotentConsumer c = new IdempotentConsumer(db, e -> seen.add(e.type() + ":" + e.id()));
        c.accept(new PeriodoEncerrado(5, 5, 15));
        c.accept(new RelatoRecebido(1, "h1", 1, "A", "hi"));
        assertEquals(List.of("periodo.encerrado:5", "relato.recebido:1"), seen);
    }

    @Test
    void ff19_last_id_survives_restart() {
        String file = dir.resolve("c.db").toString();
        List<Long> seen = new ArrayList<>();
        new IdempotentConsumer(new Db(file), e -> seen.add(e.id())).accept(new PeriodoEncerrado(1, 1, 15));
        new IdempotentConsumer(new Db(file), e -> seen.add(e.id())).accept(new PeriodoEncerrado(1, 1, 15));
        assertEquals(List.of(1L), seen);
    }

    @Test
    void ff20_sender_retries_until_the_broker_acknowledges() {
        InMemoryBroker broker = new InMemoryBroker();
        broker.failNext(2);
        new TestSender(broker).go(new PeriodoEncerrado(1, 1, 15));
        assertEquals(1, broker.published().size());
    }

    @Test
    void ff21_sender_does_not_resend_after_ack() {
        InMemoryBroker broker = new InMemoryBroker();
        new TestSender(broker).go(new PeriodoEncerrado(1, 1, 15));
        assertEquals(1, broker.published().size());
    }

    @Test
    void ff22_ids_are_incremental_and_persistent() {
        String file = dir.resolve("d.db").toString();
        assertEquals(1L, new IdGenerator(new Db(file)).next("relato.recebido"));
        assertEquals(2L, new IdGenerator(new Db(file)).next("relato.recebido"));
        assertEquals(1L, new IdGenerator(new Db(file)).next("consumo.medido"));
    }
}