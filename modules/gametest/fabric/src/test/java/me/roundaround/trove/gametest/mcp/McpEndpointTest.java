package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The endpoint's protocol handling against a fake tool registry; no game needed. */
class McpEndpointTest {
    private final HttpClient http = HttpClient.newHttpClient();
    private final List<String> notifications = new ArrayList<>();
    private HttpServer server;
    private String token;
    private String readOnlyToken;
    private URI uri;

    @BeforeEach
    void start(@TempDir Path dir) throws Exception {
        Path tokenFile = dir.resolve("mcp/token");
        McpToken mcpToken = McpToken.loadOrCreate(tokenFile);
        this.token = Files.readString(tokenFile).trim();
        Path readOnlyFile = dir.resolve("mcp/token-readonly");
        McpToken readOnly = McpToken.loadOrCreate(readOnlyFile);
        this.readOnlyToken = Files.readString(readOnlyFile).trim();

        ToolRegistry tools = new ToolRegistry();
        tools.add(Tool.builder("echo")
                .readOnly()
                .schema(Schema.object().required("text", Schema.string("What to echo.")))
                .handler((args, env) -> ToolResult.text("echo: " + args.string("text"))));
        tools.add(Tool.builder("poke")
                .handler((args, env) -> ToolResult.text("poked")));

        McpEndpoint endpoint = new McpEndpoint(new McpEndpoint.Service() {
            @Override
            public ToolRegistry tools() {
                return tools;
            }

            @Override
            public ToolResult callTool(String name, JsonObject arguments, JsonElement requestId) {
                try {
                    return tools.get(name).handler().call(new Args(arguments), null);
                } catch (ToolException e) {
                    return ToolResult.error(e);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }

            @Override
            public void onNotification(String method, JsonObject params) {
                McpEndpointTest.this.notifications.add(method);
            }
        }, mcpToken, readOnly);
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), 0), 0);
        this.server.createContext("/", endpoint);
        this.server.start();
        int port = this.server.getAddress().getPort();
        endpoint.setPort(port);
        this.uri = URI.create("http://127.0.0.1:" + port + "/mcp");
    }

    @AfterEach
    void stop() {
        this.server.stop(0);
    }

    @Test
    void tokenIsReusedOnceCreated(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("token");
        McpToken.loadOrCreate(file);
        String first = Files.readString(file);
        McpToken.loadOrCreate(file);
        assertEquals(first, Files.readString(file));
        assertEquals(65, first.length());
    }

    @Test
    void legacyHandshakeThenListAndCall() throws Exception {
        HttpResponse<String> init = this.post(request("initialize",
                "{\"protocolVersion\":\"2025-11-25\",\"capabilities\":{},\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}"),
                null, null, null);
        assertEquals(200, init.statusCode());
        JsonObject initResult = result(init);
        assertEquals("2025-11-25", initResult.get("protocolVersion").getAsString());
        assertEquals("trove-mcp", initResult.getAsJsonObject("serverInfo").get("name").getAsString());

        assertEquals(202, this.post("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                "2025-11-25", null, null).statusCode());
        assertEquals(List.of("notifications/initialized"), this.notifications);

        HttpResponse<String> list = this.post(request("tools/list", "{}"), "2025-11-25", null, null);
        JsonObject tool = result(list).getAsJsonArray("tools").get(0).getAsJsonObject();
        assertEquals("echo", tool.get("name").getAsString());
        assertTrue(tool.getAsJsonObject("annotations").get("readOnlyHint").getAsBoolean());

        HttpResponse<String> call = this.post(request("tools/call", "{\"name\":\"echo\",\"arguments\":{\"text\":\"hi\"}}"),
                "2025-11-25", null, null);
        JsonObject callResult = result(call);
        assertFalse(callResult.get("isError").getAsBoolean());
        assertEquals("echo: hi", callResult.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString());
    }

    @Test
    void toolErrorsAreResultsNotProtocolErrors() throws Exception {
        HttpResponse<String> call = this.post(request("tools/call", "{\"name\":\"echo\",\"arguments\":{}}"), null, null, null);
        assertEquals(200, call.statusCode());
        JsonObject callResult = result(call);
        assertTrue(callResult.get("isError").getAsBoolean());
        assertEquals("INVALID_ARGUMENT",
                callResult.getAsJsonObject("structuredContent").getAsJsonObject("error").get("code").getAsString());
    }

    @Test
    void currentRevisionNeedsMatchingHeaders() throws Exception {
        String body = request("tools/call", "{\"name\":\"echo\",\"arguments\":{\"text\":\"x\"},"
                + "\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\"}}");
        assertEquals(200, this.post(body, "2026-07-28", "tools/call", "echo").statusCode());

        HttpResponse<String> wrongName = this.post(body, "2026-07-28", "tools/call", "other");
        assertEquals(400, wrongName.statusCode());
        assertTrue(wrongName.body().contains("HeaderMismatch"));

        HttpResponse<String> wrongVersion = this.post(body, "2025-11-25", "tools/call", "echo");
        assertEquals(400, wrongVersion.statusCode());

        HttpResponse<String> discover = this.post(request("server/discover",
                "{\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\"}}"), "2026-07-28", "server/discover", null);
        assertEquals(200, discover.statusCode());
        assertTrue(result(discover).getAsJsonArray("supportedVersions").toString().contains("2026-07-28"));
    }

    @Test
    void unknownVersionAndMethod() throws Exception {
        assertEquals(400, this.post(request("tools/list", "{}"), "1999-01-01", null, null).statusCode());
        HttpResponse<String> unknown = this.post(request("nope", "{}"), null, null, null);
        assertEquals(-32601, JsonParser.parseString(unknown.body()).getAsJsonObject()
                .getAsJsonObject("error").get("code").getAsInt());
    }

    @Test
    void rejectsMissingOrWrongTokenAndForeignOrigins() throws Exception {
        HttpRequest.Builder base = HttpRequest.newBuilder(this.uri)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(request("ping", "{}")));
        assertEquals(401, this.http.send(base.copy().build(), HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(401, this.http.send(base.copy().header("Authorization", "Bearer nope").build(),
                HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(403, this.http.send(base.copy()
                        .header("Authorization", "Bearer " + this.token)
                        .header("Origin", "http://evil.example")
                        .build(),
                HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(200, this.http.send(base.copy()
                        .header("Authorization", "Bearer " + this.token)
                        .header("Origin", "http://localhost:3000")
                        .build(),
                HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(405, this.http.send(HttpRequest.newBuilder(this.uri)
                        .header("Authorization", "Bearer " + this.token)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    void readOnlyTokenSeesAndCallsOnlyReadOnlyTools() throws Exception {
        HttpRequest.Builder base = HttpRequest.newBuilder(this.uri)
                .header("Authorization", "Bearer " + this.readOnlyToken)
                .header("Content-Type", "application/json");
        HttpResponse<String> list = this.http.send(base.copy()
                        .POST(HttpRequest.BodyPublishers.ofString(request("tools/list", "{}"))).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(1, result(list).getAsJsonArray("tools").size());
        HttpResponse<String> poke = this.http.send(base.copy()
                        .POST(HttpRequest.BodyPublishers.ofString(request("tools/call", "{\"name\":\"poke\"}"))).build(),
                HttpResponse.BodyHandlers.ofString());
        JsonObject refused = result(poke);
        assertTrue(refused.get("isError").getAsBoolean());
        assertEquals("READ_ONLY_TOKEN",
                refused.getAsJsonObject("structuredContent").getAsJsonObject("error").get("code").getAsString());
        assertEquals(2, result(this.post(request("tools/list", "{}"), null, null, null)).getAsJsonArray("tools").size());
    }

    @Test
    void rejectsForeignHostHeader() throws Exception {
        try (Socket socket = new Socket("127.0.0.1", this.uri.getPort())) {
            String body = request("ping", "{}");
            String raw = "POST /mcp HTTP/1.1\r\nHost: attacker.example:" + this.uri.getPort() + "\r\n"
                    + "Authorization: Bearer " + this.token + "\r\nContent-Type: application/json\r\n"
                    + "Content-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\nConnection: close\r\n\r\n" + body;
            OutputStream out = socket.getOutputStream();
            out.write(raw.getBytes(StandardCharsets.UTF_8));
            out.flush();
            String status = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
            assertTrue(status.contains(" 403"), status);
        }
    }

    private HttpResponse<String> post(String body, String version, String method, String name) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(this.uri)
                .header("Authorization", "Bearer " + this.token)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (version != null) {
            builder.header("MCP-Protocol-Version", version);
        }
        if (method != null) {
            builder.header("Mcp-Method", method);
        }
        if (name != null) {
            builder.header("Mcp-Name", name);
        }
        return this.http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String request(String method, String params) {
        return "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"" + method + "\",\"params\":" + params + "}";
    }

    private static JsonObject result(HttpResponse<String> response) {
        JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(body.has("result"), response.body());
        return body.getAsJsonObject("result");
    }
}
