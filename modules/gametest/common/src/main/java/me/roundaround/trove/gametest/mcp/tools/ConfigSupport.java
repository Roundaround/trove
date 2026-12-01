package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import me.roundaround.trove.config.manage.ModConfig;
import me.roundaround.trove.config.manage.ModConfigRegistry;
import me.roundaround.trove.config.option.ConfigOption;
import me.roundaround.trove.gametest.mcp.Json;
import me.roundaround.trove.gametest.mcp.ToolException;

import java.util.ArrayList;
import java.util.List;

/**
 * The trove-config half of the config tool. Kept apart so the harness still loads when the mod under
 * development doesn't bundle trove-config: the first touch of this class then fails, and the tool says so.
 */
final class ConfigSupport {
    private ConfigSupport() {
    }

    static List<ModConfig> configs(String mod) {
        List<ModConfig> out = new ArrayList<>();
        for (ModConfig config : ModConfigRegistry.all()) {
            if (mod == null || config.getModId().equals(mod)) {
                out.add(config);
            }
        }
        return out;
    }

    static JsonArray list(String mod) {
        JsonArray out = new JsonArray();
        for (ModConfig config : configs(mod)) {
            JsonObject json = new JsonObject();
            json.addProperty("mod", config.getModId());
            json.addProperty("label", config.getLabel().getString());
            json.addProperty("dirty", config.isDirty());
            JsonArray options = new JsonArray();
            for (ConfigOption<?> option : config.getAll()) {
                options.add(describe(option));
            }
            json.add("options", options);
            out.add(json);
        }
        return out;
    }

    static ConfigOption<?> find(String mod, String path) {
        for (ModConfig config : configs(mod)) {
            ConfigOption<?> option = config.getByPath(path);
            if (option != null) {
                return option;
            }
        }
        throw new ToolException("NO_SUCH_OPTION", false, "no option " + path + (mod == null ? "" : " in " + mod)
                + "; call config with action list");
    }

    static JsonObject describe(ConfigOption<?> option) {
        return describeTyped(option);
    }

    private static <D> JsonObject describeTyped(ConfigOption<D> option) {
        JsonObject json = new JsonObject();
        json.addProperty("path", option.getPath().toString("."));
        json.addProperty("label", option.getLabel().getString());
        json.addProperty("type", option.getClass().getSimpleName());
        json.addProperty("value", option.getValueAsString(option.getValue()));
        if (option.isDirty()) {
            json.addProperty("pending", option.getPendingValueAsString());
        }
        json.addProperty("default", option.getValueAsString(option.getDefaultValue()));
        json.add("serialized", Json.GSON.toJsonTree(option.serialize()));
        if (option.isDisabled()) {
            json.addProperty("disabled", true);
        }
        return json;
    }

    /** Set the pending value the way the config screen does; nothing is saved until {@link #save}. */
    static void set(ConfigOption<?> option, JsonElement value) {
        if (option.isDisabled()) {
            throw new ToolException("OPTION_DISABLED", false, option.getPath().toString(".") + " is disabled right now");
        }
        setTyped(option, value);
    }

    /** On a bad value the previous pending value comes back, not the saved one. */
    private static <D> void setTyped(ConfigOption<D> option, JsonElement value) {
        D previous = option.getPendingValue();
        try {
            option.deserialize(toJava(value));
        } catch (RuntimeException e) {
            option.setValue(previous);
            throw ToolException.invalid("could not set " + option.getPath().toString(".") + " from " + value + ": " + e);
        }
        if (!option.validate(option.getPendingValue())) {
            option.setValue(previous);
            throw ToolException.invalid(value + " is not a valid value for " + option.getPath().toString("."));
        }
    }

    /** Write every config of {@code mod} (or every mod) to its store, committing pending values. */
    static int save(String mod) {
        List<ModConfig> configs = configs(mod);
        for (ModConfig config : configs) {
            config.writeToStore();
        }
        return configs.size();
    }

    private static Object toJava(JsonElement value) {
        if (value == null || value.isJsonNull()) {
            return null;
        }
        if (value.isJsonArray()) {
            List<Object> out = new ArrayList<>();
            value.getAsJsonArray().forEach(element -> out.add(toJava(element)));
            return out;
        }
        if (value.isJsonPrimitive()) {
            JsonPrimitive primitive = value.getAsJsonPrimitive();
            if (primitive.isBoolean()) {
                return primitive.getAsBoolean();
            }
            if (primitive.isNumber()) {
                String text = primitive.getAsString();
                if (!text.contains(".") && !text.contains("e") && !text.contains("E")) {
                    long whole = primitive.getAsLong();
                    return whole == (int) whole ? (Object) (int) whole : (Object) whole;
                }
                return primitive.getAsDouble();
            }
            return primitive.getAsString();
        }
        throw ToolException.invalid("objects are not option values");
    }
}
