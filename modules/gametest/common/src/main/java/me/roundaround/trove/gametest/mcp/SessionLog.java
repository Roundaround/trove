package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/** Appends one JSON line per tool call to {@code session.jsonl}: the audit trail, and Phase 3's test-export input. */
final class SessionLog {
    private static final int MAX_SUMMARY = 500;

    private final Path file;

    SessionLog(Path dir) {
        this.file = dir.resolve("session.jsonl");
    }

    synchronized void record(String tool, JsonObject arguments, ToolResult result, long millis) {
        JsonObject line = new JsonObject();
        line.addProperty("time", Instant.now().toString());
        line.addProperty("tool", tool);
        line.add("arguments", arguments == null ? new JsonObject() : arguments);
        line.addProperty("ok", !result.isError());
        String summary = result.summary();
        line.addProperty("summary", summary.length() > MAX_SUMMARY ? summary.substring(0, MAX_SUMMARY) + "…" : summary);
        line.addProperty("ms", millis);
        try {
            Files.writeString(this.file, Json.GSON.toJson(line) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("[trove-mcp] could not append to " + this.file + ": " + e);
        }
    }
}
