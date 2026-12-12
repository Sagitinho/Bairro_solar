package arquiterua.common;

import java.util.Map;

/** Event catalogue matching ARCHITECTURE.md. */
public final class Events {
    private Events() {}

    public static final String PERIODO_ENCERRADO = "periodo.encerrado";
    public static final String RELATO_RECEBIDO = "relato.recebido";
    public static final String CONSUMO_MEDIDO = "consumo.medido";
    public static final String PRODUCAO_MEDIDA = "producao.medida";
    public static final String SALDO_CALCULADO = "saldo.calculado";
    public static final String EXCEDENTE_INICIADO = "excedente.iniciado";
    public static final String EXCEDENTE_TERMINADO = "excedente.terminado";
    public static final String PRODUCAO_ANOMALA = "producao.anomala";
    public static final String ANOMALIA_CLASSIFICADA = "anomalia.classificada";

    public record PeriodoEncerrado(long id, long periodo, long elapsed) implements Event {
        public String type() { return PERIODO_ENCERRADO; }
    }

    public record RelatoRecebido(long id, String origem, long periodo, String panelId, String message)
            implements Event.PanelEvent {
        public String type() { return RELATO_RECEBIDO; }
    }

    public record ConsumoMedido(long id, String origem, long periodo, String panelId, double quantity)
            implements Event.MeasurementEvent {
        public String type() { return CONSUMO_MEDIDO; }
    }

    public record ProducaoMedida(long id, String origem, long periodo, String panelId, double quantity)
            implements Event.MeasurementEvent {
        public String type() { return PRODUCAO_MEDIDA; }
    }

    public record SaldoCalculado(long id, long periodo, double totalProducao, double totalConsumo,
                                 double saldo, boolean excedente) implements Event {
        public String type() { return SALDO_CALCULADO; }
    }

    public record ExcedenteIniciado(long id, long periodo, double saldo) implements Event {
        public String type() { return EXCEDENTE_INICIADO; }
    }

    public record ExcedenteTerminado(long id, long periodo, double saldo) implements Event {
        public String type() { return EXCEDENTE_TERMINADO; }
    }

    public record ProducaoAnomala(long id, long periodo, String panelId, double production, double neighbourMean)
            implements Event.PanelEvent {
        public String type() { return PRODUCAO_ANOMALA; }
    }

    public record Classification(String causa, String justificacao) {}

    public record AnomaliaClassificada(long id, String panelId, Classification classification)
            implements Event.PanelEvent {
        public String type() { return ANOMALIA_CLASSIFICADA; }
    }

    public static final Map<String, Class<? extends Event>> TYPES = Map.of(
            PERIODO_ENCERRADO, PeriodoEncerrado.class,
            RELATO_RECEBIDO, RelatoRecebido.class,
            CONSUMO_MEDIDO, ConsumoMedido.class,
            PRODUCAO_MEDIDA, ProducaoMedida.class,
            SALDO_CALCULADO, SaldoCalculado.class,
            EXCEDENTE_INICIADO, ExcedenteIniciado.class,
            EXCEDENTE_TERMINADO, ExcedenteTerminado.class,
            PRODUCAO_ANOMALA, ProducaoAnomala.class,
            ANOMALIA_CLASSIFICADA, AnomaliaClassificada.class);

    public static String typeOf(Class<? extends Event> c) {
        return TYPES.entrySet().stream().filter(e -> e.getValue() == c).map(Map.Entry::getKey)
                .findFirst().orElseThrow();
    }
}