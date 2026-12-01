package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.roundaround.trove.gametest.mcp.Args;
import me.roundaround.trove.gametest.mcp.EventLog;
import me.roundaround.trove.gametest.mcp.Schema;
import me.roundaround.trove.gametest.mcp.Tool;
import me.roundaround.trove.gametest.mcp.ToolException;
import me.roundaround.trove.gametest.mcp.ToolRegistry;
import me.roundaround.trove.gametest.mcp.ToolResult;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** poll_events and read_log: what happened since the last call. */
public final class EventTools {
    private static final Pattern LOG_LINE = Pattern.compile("^\\[([0-9:.]+)] \\[([^\\]]*?)/(TRACE|DEBUG|INFO|WARN|ERROR|FATAL)](.*)$");
    private static final Map<String, Integer> LEVELS = Map.of("TRACE", 0, "DEBUG", 1, "INFO", 2, "WARN", 3, "ERROR", 4, "FATAL", 5);
    private static final int MAX_READ_BYTES = 256 * 1024;

    private EventTools() {
    }

    public static void register(ToolRegistry tools, EventLog events) {
        tools.add(Tool.builder("poll_events")
                .title("Poll events")
                .description("Events since a cursor, oldest first: chat, screen_opened, screen_closed, damage, death, "
                        + "dimension, world_loaded, disconnect, sound, action_bar, title, subtitle, toast, and payload "
                        + "(the mod's own Trove network traffic). Pass back next as since to get only newer ones.")
                .readOnly()
                .schema(Schema.object()
                        .prop("since", Schema.integer("The next value from the previous call; 0 for everything buffered."))
                        .prop("kinds", Schema.arrayOf("Only these kinds.", Schema.string("An event kind.")))
                        .prop("limit", Schema.integer("1–500. Default 100.")))
                .handler((args, env) -> {
                    JsonObject result = events.poll(args.has("since") ? args.raw().get("since").getAsLong() : 0L,
                            Set.copyOf(args.strings("kinds")), args.integer("limit", 100, 1, 500));
                    int count = result.getAsJsonArray("events").size();
                    return ToolResult.structured(count + " events; next cursor " + result.get("next").getAsLong() + ".", result);
                }));

        tools.add(Tool.builder("read_log")
                .title("Read log")
                .description("Lines from the game log (logs/latest.log) after a cursor, with stack traces attached "
                        + "to their entry. Without since, the last 50 entries. Filter by minimum level.")
                .readOnly()
                .schema(Schema.object()
                        .prop("since", Schema.integer("The next value from the previous call (a byte offset)."))
                        .prop("level", Schema.enumOf("Minimum level. Default INFO.", "DEBUG", "INFO", "WARN", "ERROR"))
                        .prop("contains", Schema.string("Only entries containing this text."))
                        .prop("limit", Schema.integer("1–500. Default 50.")))
                .handler((args, env) -> readLog(args, env.client(mc -> mc.gameDirectory.toPath()))));
    }

    private static ToolResult readLog(Args args, Path gameDir) throws IOException {
        Path file = gameDir.resolve("logs").resolve("latest.log");
        if (!Files.isRegularFile(file)) {
            throw new ToolException("NO_LOG", false, "no log file at " + file);
        }
        int minLevel = LEVELS.getOrDefault(args.string("level", "INFO").toUpperCase(Locale.ROOT), 2);
        String contains = args.string("contains", null);
        int limit = args.integer("limit", 50, 1, 500);
        boolean tail = !args.has("since");
        long size = Files.size(file);
        long since = tail ? Math.max(0, size - MAX_READ_BYTES) : Math.min(size, args.raw().get("since").getAsLong());
        long end = Math.min(size, since + MAX_READ_BYTES);
        byte[] bytes = new byte[(int) (end - since)];
        try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
            in.seek(since);
            in.readFully(bytes);
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        int lastNewline = text.lastIndexOf('\n');
        long next = lastNewline < 0 ? since : since + text.substring(0, lastNewline + 1).getBytes(StandardCharsets.UTF_8).length;
        if (lastNewline >= 0) {
            text = text.substring(0, lastNewline);
        }

        JsonArray entries = new JsonArray();
        JsonObject current = null;
        StringBuilder message = null;
        for (String line : text.split("\r?\n")) {
            Matcher matcher = LOG_LINE.matcher(line);
            if (matcher.matches()) {
                flush(entries, current, message, minLevel, contains);
                current = new JsonObject();
                current.addProperty("time", matcher.group(1));
                current.addProperty("thread", matcher.group(2));
                current.addProperty("level", matcher.group(3));
                message = new StringBuilder(matcher.group(4).replaceFirst("^ \\[[^\\]]*]:", "").replaceFirst("^:", "").trim());
            } else if (current != null && !line.isEmpty()) {
                message.append('\n').append(line);
            }
        }
        flush(entries, current, message, minLevel, contains);
        JsonArray kept = new JsonArray();
        int from = tail ? Math.max(0, entries.size() - limit) : 0;
        for (int i = from; i < entries.size() && kept.size() < limit; i++) {
            kept.add(entries.get(i));
        }
        JsonObject out = new JsonObject();
        out.add("entries", kept);
        out.addProperty("next", next);
        out.addProperty("more", next < size);
        return ToolResult.structured(kept.size() + " log entries; next cursor " + next + ".", out);
    }

    private static void flush(JsonArray entries, JsonObject current, StringBuilder message, int minLevel, String contains) {
        if (current == null) {
            return;
        }
        if (LEVELS.getOrDefault(current.get("level").getAsString(), 2) < minLevel) {
            return;
        }
        String text = message.toString();
        if (contains != null && !text.contains(contains)) {
            return;
        }
        current.addProperty("message", text.length() > 4000 ? text.substring(0, 4000) + "…" : text);
        entries.add(current);
    }
}
