package arquiterua.triagem;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** The HTTP integration with Ollama, tested against a local fake server. */
class OllamaClientFitnessTest {
    private static HttpServer server(int status, String response, AtomicReference<String> path, AtomicReference<String> body)
            throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", ex -> {
            path.set(ex.getRequestURI().getPath());
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] b = response.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        s.start();
        return s;
    }

    private static String url(HttpServer s) { return "http://127.0.0.1:" + s.getAddress().getPort(); }

    // FF-41 the client sends model + system rules + prompt to /api/chat, and understands the answer.
    @Test
    void ff41_client_sends_the_request_and_reads_the_answer() throws Exception {
        AtomicReference<String> path = new AtomicReference<>(), body = new AtomicReference<>();
        String content = "```json\\n{\\\"causa\\\":\\\"sombra\\\",\\\"justificacao\\\":\\\"x\\\"}\\n```";
        HttpServer s = server(200, "{\"message\":{\"role\":\"assistant\",\"content\":\"" + content + "\"}}", path, body);
        try {
            String out = new OllamaClient(url(s), "some-model:1b", Duration.ofSeconds(3)).complete("PROMPT");
            assertEquals("sombra", AIModelHandler.parseAndValidate(out).causa());
            assertEquals("/api/chat", path.get());
            assertTrue(body.get().contains("some-model:1b"));
            assertTrue(body.get().contains("PROMPT"));
            assertTrue(body.get().contains("\"system\""));
            assertTrue(body.get().contains("\"stream\":false"));
            assertTrue(body.get().contains("\"num_ctx\":2048"));
        } finally { s.stop(0); }
    }

    // FF-42 HTTP errors (e.g. 404 model not found) are failures, so the no-AI rule applies.
    @Test
    void ff42_http_errors_are_failures() throws Exception {
        HttpServer s = server(404, "{\"error\":\"model not found\"}", new AtomicReference<>(), new AtomicReference<>());
        try {
            new OllamaClient(url(s) + "/", "m", Duration.ofSeconds(3)).complete("PROMPT");
            fail("HTTP 404 must be a failure");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("404"));
        } finally { s.stop(0); }
    }

    // FF-43 no model name, or an unreachable server, is a failure (never a crash of the service).
    @Test
    void ff43_missing_configuration_or_unreachable_server_is_a_failure() {
        try {
            new OllamaClient("http://127.0.0.1:1", "", Duration.ofSeconds(1)).complete("PROMPT");
            fail("must fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("MODEL_NAME"));
        } catch (Exception other) {
            fail("unexpected " + other);
        }
        boolean failed = false;
        try {
            new OllamaClient("http://127.0.0.1:1", "m", Duration.ofSeconds(1)).complete("PROMPT");
        } catch (Exception expected) {
            failed = true;
        }
        assertTrue(failed, "an unreachable server must be a failure");
    }

    @Test
    void ff43b_the_json_is_extracted_from_fences_or_extra_text() {
        assertEquals("{\"a\":1}", OllamaClient.extractJson("Claro!\n```json\n{\"a\":1}\n```"));
        assertEquals("sem json", OllamaClient.extractJson("  sem json "));
    }
}
