package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** A small builder for the JSON Schemas in {@code tools/list}. */
public final class Schema {
    private final JsonObject schema = new JsonObject();
    private final JsonObject properties = new JsonObject();
    private final JsonArray required = new JsonArray();

    private Schema() {
        this.schema.addProperty("type", "object");
    }

    public static Schema object() {
        return new Schema();
    }

    public Schema prop(String name, JsonObject property) {
        this.properties.add(name, property);
        return this;
    }

    public Schema required(String name, JsonObject property) {
        this.properties.add(name, property);
        this.required.add(name);
        return this;
    }

    JsonObject build() {
        JsonObject out = this.schema.deepCopy();
        out.add("properties", this.properties.deepCopy());
        if (!this.required.isEmpty()) {
            out.add("required", this.required.deepCopy());
        }
        out.addProperty("additionalProperties", false);
        return out;
    }

    public static JsonObject string(String description) {
        return typed("string", description);
    }

    public static JsonObject integer(String description) {
        return typed("integer", description);
    }

    public static JsonObject number(String description) {
        return typed("number", description);
    }

    public static JsonObject bool(String description) {
        return typed("boolean", description);
    }

    public static JsonObject enumOf(String description, String... values) {
        JsonObject out = typed("string", description);
        JsonArray array = new JsonArray();
        for (String value : values) {
            array.add(value);
        }
        out.add("enum", array);
        return out;
    }

    public static JsonObject arrayOf(String description, JsonObject items) {
        JsonObject out = typed("array", description);
        out.add("items", items);
        return out;
    }

    /** An open object, for nested selectors documented in the description. */
    public static JsonObject anyObject(String description) {
        return typed("object", description);
    }

    /** A value that may take several JSON types, e.g. a position as {@code [x, y, z]} or {@code {"rel": […]}}. */
    public static JsonObject any(String description) {
        JsonObject out = new JsonObject();
        out.addProperty("description", description);
        return out;
    }

    public static JsonObject position(String description) {
        return any(description + " As [x, y, z], or {\"rel\": [dx, dy, dz]} relative to the player's block position.");
    }

    private static JsonObject typed(String type, String description) {
        JsonObject out = new JsonObject();
        out.addProperty("type", type);
        out.addProperty("description", description);
        return out;
    }
}
