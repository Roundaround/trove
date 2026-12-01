package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * {@code POST /mcp}: Host / Origin / bearer checks, JSON-RPC framing, and MCP version handling. Serves
 * 2025-11-25 (an {@code initialize} handshake, then plain requests) and 2026-07-28 (no handshake; every
 * request carries the version in {@code _meta} and in headers that must agree with the body) on one
 * endpoint. Neither needs a session: the game is the only state.
 */
final class McpEndpoint implements HttpHandler {
    static final String LATEST = "2026-07-28";
    static final String LEGACY = "2025-11-25";
    private static final Set<String> LEGACY_ACCEPTED = Set.of(LEGACY, "2025-06-18", "2025-03-26");
    private static final String META_VERSION = "io.modelcontextprotocol/protocolVersion";
    private static final int MAX_BODY_BYTES = 16 * 1024 * 1024;
    private static final Set<String> LOOPBACK_HOSTS = Set.of("127.0.0.1", "localhost", "[::1]");

    /** What the endpoint serves: the tool catalog, calls, and client notifications. */
    interface Service {
        ToolRegistry tools();

        ToolResult callTool(String name, JsonObject arguments, JsonElement requestId);

        void onNotification(String method, JsonObject params);
    }

    private final Service bridge;
    private final McpToken token;
    private final McpToken readOnlyToken;
    private volatile int port;

    McpEndpoint(Service bridge, McpToken token) {
        this(bridge, token, null);
    }

    /** {@code readOnlyToken}, when given, may list and call only read-only tools. */
    McpEndpoint(Service bridge, McpToken token, McpToken readOnlyToken) {
        this.bridge = bridge;
        this.token = token;
        this.readOnlyToken = readOnlyToken;
    }

    void setPort(int port) {
        this.port = port;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!"/mcp".equals(exchange.getRequestURI().getPath())) {
                this.sendStatus(exchange, 404);
                return;
            }
            if (!this.hostAllowed(exchange.getRequestHeaders().getFirst("Host"))
                    || !originAllowed(exchange.getRequestHeaders().getFirst("Origin"))) {
                this.sendStatus(exchange, 403);
                return;
            }
            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().add("Allow", "POST");
                this.sendStatus(exchange, 405);
                return;
            }
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            boolean fullAccess = this.token.matchesHeader(authorization);
            boolean readOnly = !fullAccess && this.readOnlyToken != null && this.readOnlyToken.matchesHeader(authorization);
            if (!fullAccess && !readOnly) {
                exchange.getResponseHeaders().add("WWW-Authenticate", "Bearer");
                this.sendStatus(exchange, 401);
                return;
            }

            byte[] body = readBody(exchange.getRequestBody());
            if (body == null) {
                this.sendStatus(exchange, 413);
                return;
            }
            JsonElement parsed;
            try {
                parsed = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
            } catch (JsonParseException e) {
                this.sendJson(exchange, 400, errorResponse(null, -32700, "Parse error", null));
                return;
            }
            if (!parsed.isJsonObject()) {
                this.sendJson(exchange, 400, errorResponse(null, -32600, "Invalid Request: batches are not supported", null));
                return;
            }
            JsonObject message = parsed.getAsJsonObject();
            if (!message.has("method")) {
                // A response or something else from the client; nothing to answer.
                this.sendStatus(exchange, 202);
                return;
            }

            String method = message.get("method").getAsString();
            JsonElement id = message.has("id") && !message.get("id").isJsonNull() ? message.get("id") : null;
            JsonObject params = message.has("params") && message.get("params").isJsonObject()
                    ? message.getAsJsonObject("params")
                    : new JsonObject();

            String headerProblem = this.checkVersion(exchange, method, params, id != null);
            if (headerProblem != null) {
                JsonObject data = new JsonObject();
                JsonArray supported = new JsonArray();
                supported.add(LATEST);
                supported.add(LEGACY);
                data.add("supported", supported);
                this.sendJson(exchange, 400, errorResponse(id, -32600, headerProblem, data));
                return;
            }

            if (id == null) {
                this.bridge.onNotification(method, params);
                this.sendStatus(exchange, 202);
                return;
            }
            this.sendJson(exchange, 200, this.dispatch(id, method, params, readOnly));
        } catch (RuntimeException e) {
            System.err.println("[trove-mcp] request failed: " + e);
            this.sendJson(exchange, 500, errorResponse(null, -32603, "Internal error: " + e, null));
        }
    }

    /** Null when the request's version signals are consistent; otherwise the 400 message. */
    private String checkVersion(HttpExchange exchange, String method, JsonObject params, boolean isRequest) {
        if ("initialize".equals(method)) {
            return null;
        }
        String header = exchange.getRequestHeaders().getFirst("MCP-Protocol-Version");
        String metaVersion = null;
        if (params.has("_meta") && params.get("_meta").isJsonObject()) {
            JsonElement value = params.getAsJsonObject("_meta").get(META_VERSION);
            if (value != null && value.isJsonPrimitive()) {
                metaVersion = value.getAsString();
            }
        }
        if (LATEST.equals(header) || metaVersion != null) {
            if (!LATEST.equals(header) || !LATEST.equals(metaVersion)) {
                return "HeaderMismatch: MCP-Protocol-Version header and _meta." + META_VERSION + " must both be " + LATEST;
            }
            String methodHeader = exchange.getRequestHeaders().getFirst("Mcp-Method");
            if (isRequest || methodHeader != null) {
                if (!method.equals(methodHeader)) {
                    return "HeaderMismatch: Mcp-Method header must equal the JSON-RPC method " + method;
                }
            }
            if ("tools/call".equals(method)) {
                String name = params.has("name") ? params.get("name").getAsString() : null;
                if (name == null || !name.equals(exchange.getRequestHeaders().getFirst("Mcp-Name"))) {
                    return "HeaderMismatch: Mcp-Name header must equal params.name";
                }
            }
            return null;
        }
        if (header == null || LEGACY_ACCEPTED.contains(header)) {
            return null;
        }
        return "Unsupported protocol version " + header;
    }

    private JsonObject dispatch(JsonElement id, String method, JsonObject params, boolean readOnly) {
        return switch (method) {
            case "initialize" -> {
                String requested = params.has("protocolVersion") ? params.get("protocolVersion").getAsString() : LEGACY;
                JsonObject result = this.serverDescription();
                result.addProperty("protocolVersion", LEGACY_ACCEPTED.contains(requested) ? requested : LEGACY);
                yield resultResponse(id, result);
            }
            case "server/discover" -> {
                JsonObject result = this.serverDescription();
                JsonArray versions = new JsonArray();
                versions.add(LATEST);
                versions.add(LEGACY);
                result.add("supportedVersions", versions);
                yield resultResponse(id, result);
            }
            case "ping" -> resultResponse(id, new JsonObject());
            case "tools/list" -> {
                JsonObject result = new JsonObject();
                result.add("tools", this.bridge.tools().toJson(readOnly));
                yield resultResponse(id, result);
            }
            case "tools/call" -> {
                String name = params.has("name") ? params.get("name").getAsString() : "";
                if (this.bridge.tools().get(name) == null) {
                    yield errorResponse(id, -32602, "Unknown tool: " + name, null);
                }
                if (readOnly && !this.bridge.tools().get(name).readOnly()) {
                    yield resultResponse(id, ToolResult.error(new ToolException("READ_ONLY_TOKEN", false,
                            "this token may call only read-only tools; " + name + " changes the game")).toJson());
                }
                JsonObject arguments = params.has("arguments") && params.get("arguments").isJsonObject()
                        ? params.getAsJsonObject("arguments")
                        : new JsonObject();
                yield resultResponse(id, this.bridge.callTool(name, arguments, id).toJson());
            }
            default -> errorResponse(id, -32601, "Method not found: " + method, null);
        };
    }

    private JsonObject serverDescription() {
        JsonObject result = new JsonObject();
        JsonObject capabilities = new JsonObject();
        JsonObject tools = new JsonObject();
        tools.addProperty("listChanged", false);
        capabilities.add("tools", tools);
        result.add("capabilities", capabilities);
        JsonObject info = new JsonObject();
        info.addProperty("name", "trove-mcp");
        info.addProperty("title", "Trove MCP bridge");
        info.addProperty("version", "1");
        result.add("serverInfo", info);
        result.addProperty("instructions", McpBridge.INSTRUCTIONS);
        return result;
    }

    private boolean hostAllowed(String host) {
        if (host == null) {
            return false;
        }
        String value = host.toLowerCase(Locale.ROOT);
        for (String loopback : LOOPBACK_HOSTS) {
            if (value.equals(loopback + ":" + this.port)) {
                return true;
            }
        }
        return false;
    }

    private static boolean originAllowed(String origin) {
        if (origin == null) {
            return true;
        }
        try {
            URI uri = URI.create(origin);
            String host = uri.getHost();
            return host != null && (host.equals("127.0.0.1") || host.equalsIgnoreCase("localhost") || host.equals("[::1]"));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] readBody(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > MAX_BODY_BYTES) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static JsonObject resultResponse(JsonElement id, JsonObject result) {
        JsonObject out = new JsonObject();
        out.addProperty("jsonrpc", "2.0");
        out.add("id", id);
        out.add("result", result);
        return out;
    }

    private static JsonObject errorResponse(JsonElement id, int code, String message, JsonObject data) {
        JsonObject error = new JsonObject();
        error.addProperty("code", code);
        error.addProperty("message", message);
        if (data != null) {
            error.add("data", data);
        }
        JsonObject out = new JsonObject();
        out.addProperty("jsonrpc", "2.0");
        out.add("id", id);
        out.add("error", error);
        return out;
    }

    private void sendJson(HttpExchange exchange, int status, JsonObject body) throws IOException {
        byte[] bytes = Json.GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void sendStatus(HttpExchange exchange, int status) throws IOException {
        exchange.sendResponseHeaders(status, -1);
    }
}
