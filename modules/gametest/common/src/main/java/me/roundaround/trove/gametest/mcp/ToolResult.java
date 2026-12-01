package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Base64;

/** A {@code tools/call} result: content blocks plus optional structured content. */
public final class ToolResult {
    private final JsonArray content = new JsonArray();
    private JsonObject structured;
    private boolean error;

    private ToolResult() {
    }

    public static ToolResult text(String text) {
        return new ToolResult().addText(text);
    }

    /** A one-line summary for the model plus the full data as {@code structuredContent}. */
    public static ToolResult structured(String summary, JsonObject data) {
        ToolResult result = text(summary);
        result.structured = data;
        result.content.add(textBlock(Json.GSON.toJson(data)));
        return result;
    }

    public static ToolResult error(ToolException e) {
        ToolResult result = text(e.getMessage());
        result.error = true;
        JsonObject err = new JsonObject();
        err.addProperty("code", e.code());
        err.addProperty("retryable", e.retryable());
        err.addProperty("message", e.getMessage());
        JsonObject structured = new JsonObject();
        structured.add("error", err);
        result.structured = structured;
        return result;
    }

    public ToolResult addText(String text) {
        this.content.add(textBlock(text));
        return this;
    }

    public ToolResult addImage(byte[] png) {
        JsonObject block = new JsonObject();
        block.addProperty("type", "image");
        block.addProperty("data", Base64.getEncoder().encodeToString(png));
        block.addProperty("mimeType", "image/png");
        this.content.add(block);
        return this;
    }

    public ToolResult withStructured(JsonObject data) {
        this.structured = data;
        return this;
    }

    boolean isError() {
        return this.error;
    }

    /** The first text block, for the session log. */
    String summary() {
        for (JsonElement block : this.content) {
            JsonObject object = block.getAsJsonObject();
            if ("text".equals(object.get("type").getAsString())) {
                return object.get("text").getAsString();
            }
        }
        return "";
    }

    JsonObject toJson() {
        JsonObject out = new JsonObject();
        out.add("content", this.content);
        if (this.structured != null) {
            out.add("structuredContent", this.structured);
        }
        out.addProperty("isError", this.error);
        return out;
    }

    private static JsonObject textBlock(String text) {
        JsonObject block = new JsonObject();
        block.addProperty("type", "text");
        block.addProperty("text", text);
        return block;
    }
}
