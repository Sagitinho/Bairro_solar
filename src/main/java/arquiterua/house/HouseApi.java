package arquiterua.house;

import arquiterua.common.EventCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** POST /relato {"houseId": "...", "message": "..."} : a member writes a report (user story 9). */
class HouseApi {
    HouseApi(int port, HouseService service) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/relato", ex -> {
            if (!"POST".equals(ex.getRequestMethod())) { reply(ex, 405, "POST only"); return; }
            String houseId, message;
            try {
                JsonNode n = EventCodec.mapper().readTree(ex.getRequestBody());
                houseId = n.path("houseId").asText("");
                message = n.path("message").asText("");
            } catch (Exception e) { reply(ex, 400, "invalid JSON"); return; }
            if (houseId.isBlank() || message.isBlank()) { reply(ex, 400, "houseId and message are required"); return; }
            Optional<HouseEntity> house = service.findById(houseId);
            if (house.isEmpty()) { reply(ex, 404, "unknown house"); return; }
            house.get().report(message);
            reply(ex, 202, "accepted");
        });
        server.start();
    }

    private static void reply(HttpExchange ex, int code, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(code, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }
}
