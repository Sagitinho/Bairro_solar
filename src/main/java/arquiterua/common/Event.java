package arquiterua.common;

public interface Event {
    String type();
    long id();

    interface PanelEvent extends Event {
        String panelId();
    }

    interface MeasurementEvent extends PanelEvent {
        String origem();
        long periodo();
        double quantity();
    }
}