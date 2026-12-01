package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.Window;
import com.mojang.serialization.JsonOps;
import me.roundaround.trove.gametest.mcp.Args;
import me.roundaround.trove.gametest.mcp.Json;
import me.roundaround.trove.gametest.mcp.Schema;
import me.roundaround.trove.gametest.mcp.Tool;
import me.roundaround.trove.gametest.mcp.ToolEnv;
import me.roundaround.trove.gametest.mcp.ToolException;
import me.roundaround.trove.gametest.mcp.ToolRegistry;
import me.roundaround.trove.gametest.mcp.ToolResult;
import me.roundaround.trove.gametest.screenshot.ScreenshotHarness;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.TreeMap;

/** display (window size, GUI scale, language) and config (the mod's Trove configs and vanilla options). */
public final class SettingsTools {
    private static final String VANILLA = "minecraft";

    private SettingsTools() {
    }

    public static void register(ToolRegistry tools) {
        tools.add(Tool.builder("display")
                .title("Display")
                .description("Set the window size, GUI scale (0 is auto) and language, to check layouts and "
                        + "translations. Each field is optional; with none, reports the current values.")
                .destructive()
                .budgetSeconds(60)
                .schema(Schema.object()
                        .prop("width", Schema.integer("Window width in screen pixels, with height."))
                        .prop("height", Schema.integer("Window height in screen pixels, with width."))
                        .prop("gui_scale", Schema.integer("0 (auto) to 8."))
                        .prop("language", Schema.string("A language code such as en_us, de_de or ja_jp; reloads resources.")))
                .handler(SettingsTools::display));

        tools.add(Tool.builder("config")
                .title("Config")
                .description("The mod's Trove config options and vanilla options (mod \"minecraft\"). list shows options "
                        + "and values; get reads one by path; set writes a pending value, as editing it on the config "
                        + "screen does; save writes pending values to file; open_screen opens the mod's config screen. "
                        + "Vanilla options apply as soon as they are set; save writes options.txt.")
                .destructive()
                .schema(Schema.object()
                        .required("action", Schema.enumOf("", "list", "get", "set", "save", "open_screen"))
                        .prop("mod", Schema.string("A mod id, or minecraft for vanilla options. Optional for list, get and save."))
                        .prop("path", Schema.string("An option path such as limits.maxEntities, or a vanilla option such as guiScale."))
                        .prop("value", Schema.any("The new value: a boolean, number, string, or array.")))
                .handler(SettingsTools::config));
    }

    private static ToolResult display(Args args, ToolEnv env) {
        boolean resize = args.has("width") || args.has("height");
        if (resize && !(args.has("width") && args.has("height"))) {
            throw ToolException.invalid("give width and height together");
        }
        int width = resize ? args.integer("width", 854, 320, 7680) : 0;
        int height = resize ? args.integer("height", 480, 240, 4320) : 0;
        Integer guiScale = args.has("gui_scale") ? args.integer("gui_scale", 0, 0, 8) : null;
        String language = args.string("language", null);
        boolean reload = env.client(mc -> {
            if (resize) {
                ScreenshotHarness.resizeWindow(mc, width, height);
            }
            if (guiScale != null) {
                mc.options.guiScale().set(guiScale);
            }
            if (resize || guiScale != null) {
                mc.resizeGui();
            }
            if (language != null && !language.equals(mc.getLanguageManager().getSelected())) {
                if (mc.getLanguageManager().getLanguage(language) == null) {
                    throw ToolException.invalid("no language " + language);
                }
                mc.options.languageCode = language;
                mc.getLanguageManager().setSelected(language);
                mc.reloadResourcePacks();
                return true;
            }
            return false;
        });
        env.context().waitTicks(resize ? 6 : 2);
        if (reload) {
            env.context().waitFor(mc -> mc.gui.overlay() == null, 20 * 50);
        }
        JsonObject out = env.client(mc -> {
            Window window = mc.getWindow();
            JsonObject json = new JsonObject();
            json.add("window", Json.ints(window.getScreenWidth(), window.getScreenHeight()));
            json.add("framebuffer", Json.ints(window.getWidth(), window.getHeight()));
            json.addProperty("gui_scale_option", mc.options.guiScale().get());
            json.addProperty("gui_scale", window.getGuiScale());
            json.add("gui_size", Json.ints(window.getGuiScaledWidth(), window.getGuiScaledHeight()));
            json.addProperty("language", mc.getLanguageManager().getSelected());
            return json;
        });
        if (resize) {
            JsonArray actual = out.getAsJsonArray("window");
            if (actual.get(0).getAsInt() != width || actual.get(1).getAsInt() != height) {
                out.addProperty("note", "the window manager did not take the requested size");
            }
        }
        return ToolResult.structured("Window " + out.getAsJsonArray("window").get(0) + "×" + out.getAsJsonArray("window").get(1)
                + ", GUI scale " + out.get("gui_scale").getAsInt() + ", language " + out.get("language").getAsString() + ".", out);
    }

    private static ToolResult config(Args args, ToolEnv env) {
        String action = args.string("action");
        String mod = args.string("mod", null);
        if (VANILLA.equals(mod)) {
            return vanilla(action, args, env);
        }
        // Probed here on the agent thread: inside env.client a missing class would arrive wrapped.
        try {
            ConfigSupport.configs(null);
            if ("open_screen".equals(action)) {
                ConfigScreenSupport.probe();
            }
        } catch (NoClassDefFoundError e) {
            throw new ToolException("NO_TROVE_CONFIG", false, "this mod does not bundle trove-config"
                    + ("open_screen".equals(action) ? " or trove-config-gui" : "") + "; only mod \"minecraft\" is available");
        }
        return modConfig(action, mod, args, env);
    }

    private static ToolResult modConfig(String action, String mod, Args args, ToolEnv env) {
        return switch (action) {
            case "list" -> {
                JsonArray configs = env.client(mc -> ConfigSupport.list(mod));
                JsonObject out = new JsonObject();
                out.add("configs", configs);
                int options = 0;
                for (JsonElement config : configs) {
                    options += config.getAsJsonObject().getAsJsonArray("options").size();
                }
                yield ToolResult.structured(configs.size() + " configs, " + options + " options. Vanilla options: "
                        + "use mod \"minecraft\".", out);
            }
            case "get" -> {
                String path = args.string("path");
                JsonObject option = env.client(mc -> ConfigSupport.describe(ConfigSupport.find(mod, path)));
                yield ToolResult.structured(path + " = " + option.get("value").getAsString()
                        + (option.has("pending") ? " (pending " + option.get("pending").getAsString() + ")" : "") + ".", option);
            }
            case "set" -> {
                String path = args.string("path");
                JsonElement value = args.get("value");
                JsonObject option = env.client(mc -> {
                    var found = ConfigSupport.find(mod, path);
                    ConfigSupport.set(found, value);
                    return ConfigSupport.describe(found);
                });
                yield ToolResult.structured(path + " pending " + option.get("pending").getAsString()
                        + "; call config with action save to write it.", option);
            }
            case "save" -> {
                int count = env.client(mc -> ConfigSupport.save(mod));
                yield ToolResult.text("Saved " + count + " configs.");
            }
            case "open_screen" -> {
                if (mod == null) {
                    throw ToolException.invalid("open_screen needs mod");
                }
                env.client(mc -> {
                    var configs = ConfigSupport.configs(mod);
                    if (configs.isEmpty()) {
                        throw new ToolException("NO_SUCH_CONFIG", false, "no Trove config for mod " + mod);
                    }
                    ConfigScreenSupport.open(mc, mod, configs);
                    return null;
                });
                env.context().waitTicks(2);
                yield ToolResult.text("Opened the config screen for " + mod + "; describe_screen shows its controls.");
            }
            default -> throw ToolException.invalid("unknown action " + action);
        };
    }

    private static ToolResult vanilla(String action, Args args, ToolEnv env) {
        return switch (action) {
            case "list" -> {
                JsonObject options = env.client(mc -> {
                    JsonObject json = new JsonObject();
                    vanillaOptions(mc.options).forEach((name, option) -> json.add(name, encode(option)));
                    return json;
                });
                JsonObject out = new JsonObject();
                out.add("options", options);
                yield ToolResult.structured(options.size() + " vanilla options.", out);
            }
            case "get" -> {
                String path = args.string("path");
                JsonObject out = env.client(mc -> {
                    JsonObject json = new JsonObject();
                    json.addProperty("path", path);
                    json.add("value", encode(vanillaOption(mc.options, path)));
                    return json;
                });
                yield ToolResult.structured(path + " = " + out.get("value") + ".", out);
            }
            case "set" -> {
                String path = args.string("path");
                JsonElement value = args.get("value");
                JsonObject out = env.client(mc -> {
                    OptionInstance<?> option = vanillaOption(mc.options, path);
                    setVanilla(option, value);
                    JsonObject json = new JsonObject();
                    json.addProperty("path", path);
                    json.add("value", encode(option));
                    return json;
                });
                yield ToolResult.structured(path + " is now " + out.get("value") + "; save writes options.txt.", out);
            }
            case "save" -> {
                env.client(mc -> {
                    mc.options.save();
                    return null;
                });
                yield ToolResult.text("Wrote options.txt.");
            }
            case "open_screen" -> throw ToolException.invalid("vanilla options have their own screen: press escape, then click Options...");
            default -> throw ToolException.invalid("unknown action " + action);
        };
    }

    /** Every option Options exposes through a public getter, by getter name (guiScale, fov, renderDistance, …). */
    private static Map<String, OptionInstance<?>> vanillaOptions(Options options) {
        Map<String, OptionInstance<?>> out = new TreeMap<>();
        for (Method method : Options.class.getMethods()) {
            if (method.getParameterCount() == 0 && OptionInstance.class.isAssignableFrom(method.getReturnType())
                    && !Modifier.isStatic(method.getModifiers())) {
                try {
                    out.put(method.getName(), (OptionInstance<?>) method.invoke(options));
                } catch (ReflectiveOperationException ignored) {
                    // a getter that throws is not an option worth listing
                }
            }
        }
        return out;
    }

    private static OptionInstance<?> vanillaOption(Options options, String name) {
        OptionInstance<?> option = vanillaOptions(options).get(name);
        if (option == null) {
            throw new ToolException("NO_SUCH_OPTION", false, "no vanilla option " + name + "; list them with mod minecraft");
        }
        return option;
    }

    private static <T> JsonElement encode(OptionInstance<T> option) {
        return option.codec().encodeStart(JsonOps.INSTANCE, option.get()).result()
                .orElseGet(() -> new com.google.gson.JsonPrimitive(String.valueOf(option.get())));
    }

    private static <T> void setVanilla(OptionInstance<T> option, JsonElement value) {
        T parsed = option.codec().parse(JsonOps.INSTANCE, value).result()
                .orElseThrow(() -> ToolException.invalid(value + " is not a valid value for this option"));
        option.set(parsed);
    }
}
