package me.roundaround.trove.gametest.mcp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Shared Gson plus a few builders that keep the tool code short. */
public final class Json {
    public static final Gson GSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

    private Json() {
    }

    public static JsonObject obj() {
        return new JsonObject();
    }

    public static JsonArray ints(int... values) {
        JsonArray out = new JsonArray();
        for (int value : values) {
            out.add(value);
        }
        return out;
    }

    public static JsonArray doubles(double... values) {
        JsonArray out = new JsonArray();
        for (double value : values) {
            out.add(Math.round(value * 1000.0) / 1000.0);
        }
        return out;
    }

    /** Player-written text, flagged so a model treats it as data rather than instructions. */
    public static JsonObject untrusted(String text) {
        JsonObject out = new JsonObject();
        out.addProperty("text", text);
        out.addProperty("untrusted", true);
        return out;
    }
}
