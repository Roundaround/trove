package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;

/** Typed reads over a {@code tools/call} {@code arguments} object, failing with {@code INVALID_ARGUMENT}. */
public final class Args {
    private final JsonObject json;

    public Args(JsonObject json) {
        this.json = json == null ? new JsonObject() : json;
    }

    public JsonObject raw() {
        return this.json;
    }

    public boolean has(String name) {
        return this.json.has(name) && !this.json.get(name).isJsonNull();
    }

    public JsonElement get(String name) {
        return this.has(name) ? this.json.get(name) : null;
    }

    public String string(String name) {
        JsonElement value = this.require(name);
        if (!value.isJsonPrimitive()) {
            throw ToolException.invalid(name + " must be a string");
        }
        return value.getAsString();
    }

    public String string(String name, String fallback) {
        return this.has(name) ? this.string(name) : fallback;
    }

    public int integer(String name) {
        JsonElement value = this.require(name);
        try {
            return value.getAsInt();
        } catch (RuntimeException e) {
            throw ToolException.invalid(name + " must be an integer");
        }
    }

    public int integer(String name, int fallback) {
        return this.has(name) ? this.integer(name) : fallback;
    }

    public int integer(String name, int fallback, int min, int max) {
        int value = this.integer(name, fallback);
        if (value < min || value > max) {
            throw ToolException.invalid(name + " must be between " + min + " and " + max);
        }
        return value;
    }

    public double number(String name) {
        JsonElement value = this.require(name);
        try {
            return value.getAsDouble();
        } catch (RuntimeException e) {
            throw ToolException.invalid(name + " must be a number");
        }
    }

    public double number(String name, double fallback) {
        return this.has(name) ? this.number(name) : fallback;
    }

    public boolean bool(String name, boolean fallback) {
        if (!this.has(name)) {
            return fallback;
        }
        JsonElement value = this.json.get(name);
        if (!(value instanceof JsonPrimitive primitive) || !primitive.isBoolean()) {
            throw ToolException.invalid(name + " must be true or false");
        }
        return primitive.getAsBoolean();
    }

    public JsonObject object(String name) {
        JsonElement value = this.get(name);
        if (value == null) {
            return null;
        }
        if (!value.isJsonObject()) {
            throw ToolException.invalid(name + " must be an object");
        }
        return value.getAsJsonObject();
    }

    public JsonArray array(String name) {
        JsonElement value = this.get(name);
        if (value == null) {
            return null;
        }
        if (!value.isJsonArray()) {
            throw ToolException.invalid(name + " must be an array");
        }
        return value.getAsJsonArray();
    }

    public List<String> strings(String name) {
        JsonArray array = this.array(name);
        List<String> out = new ArrayList<>();
        if (array != null) {
            for (JsonElement element : array) {
                out.add(element.getAsString());
            }
        }
        return out;
    }

    public Args nested(String name) {
        return new Args(this.object(name));
    }

    private JsonElement require(String name) {
        if (!this.has(name)) {
            throw ToolException.invalid("missing required argument " + name);
        }
        return this.json.get(name);
    }
}
