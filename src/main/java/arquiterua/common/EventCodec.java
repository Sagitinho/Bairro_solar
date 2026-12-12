package arquiterua.common;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class EventCodec {
    private EventCodec() {}

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public static ObjectMapper mapper() { return MAPPER; }

    public static String toJson(Event e) {
        try {
            ObjectNode node = MAPPER.valueToTree(e);
            node.put("type", e.type());
            return MAPPER.writeValueAsString(node);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Cannot serialise " + e, ex);
        }
    }

    public static Event fromJson(String json) {
        try {
            JsonNode node = MAPPER.readTree(json);
            Class<? extends Event> c = Events.TYPES.get(node.path("type").asText());
            if (c == null) throw new IllegalArgumentException("Unknown event type in " + json);
            return MAPPER.treeToValue(node, c);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Cannot parse " + json, ex);
        }
    }
}
