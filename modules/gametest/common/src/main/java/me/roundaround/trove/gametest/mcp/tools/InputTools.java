package me.roundaround.trove.gametest.mcp.tools;

import me.roundaround.trove.gametest.mcp.Args;
import me.roundaround.trove.gametest.mcp.Schema;
import me.roundaround.trove.gametest.mcp.Selectors;
import me.roundaround.trove.gametest.mcp.Tool;
import me.roundaround.trove.gametest.mcp.ToolEnv;
import me.roundaround.trove.gametest.mcp.ToolException;
import me.roundaround.trove.gametest.mcp.ToolRegistry;
import me.roundaround.trove.gametest.mcp.ToolResult;
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Keyboard input for screens: typing, navigation keys, and the hotbar. */
public final class InputTools {
    private static final Map<String, String> SCREEN_KEYS = Map.ofEntries(
            Map.entry("escape", "key.keyboard.escape"),
            Map.entry("enter", "key.keyboard.enter"),
            Map.entry("tab", "key.keyboard.tab"),
            Map.entry("backspace", "key.keyboard.backspace"),
            Map.entry("delete", "key.keyboard.delete"),
            Map.entry("up", "key.keyboard.up"),
            Map.entry("down", "key.keyboard.down"),
            Map.entry("left", "key.keyboard.left"),
            Map.entry("right", "key.keyboard.right"),
            Map.entry("home", "key.keyboard.home"),
            Map.entry("end", "key.keyboard.end"),
            Map.entry("page_up", "key.keyboard.page.up"),
            Map.entry("page_down", "key.keyboard.page.down"));
    private static final Map<String, String> MODIFIER_KEYS = Map.of(
            "shift", "key.keyboard.left.shift",
            "ctrl", "key.keyboard.left.control",
            "alt", "key.keyboard.left.alt");

    private InputTools() {
    }

    public static void register(ToolRegistry tools) {
        tools.add(Tool.builder("type_text")
                .title("Type text")
                .description("Type text into the focused field of the open screen, one character event per code point. "
                        + "Pass a widget selector to click a field first.")
                .availableIn(Tool.Availability.TITLE_SCREEN, Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object()
                        .required("text", Schema.string("What to type."))
                        .prop("into", Schema.anyObject("A widget selector to click first: {\"index\": 2}, {\"type\": \"EditBox\"}, …")))
                .handler(InputTools::typeText));

        tools.add(Tool.builder("press_screen_key")
                .title("Press screen key")
                .description("Press a navigation or editing key on the open screen: escape, enter, tab, backspace, "
                        + "delete, arrows, home, end, page_up, page_down; optionally with shift, ctrl or alt held.")
                .schema(Schema.object()
                        .required("key", Schema.enumOf("", SCREEN_KEYS.keySet().stream().sorted().toArray(String[]::new)))
                        .prop("modifiers", Schema.arrayOf("Held while pressing.", Schema.enumOf("", "shift", "ctrl", "alt"))))
                .handler(InputTools::pressScreenKey));

        tools.add(Tool.builder("select_hotbar")
                .title("Select hotbar slot")
                .description("Select hotbar slot 0–8 by pressing its key, as a player would.")
                .availableIn(Tool.Availability.IN_WORLD)
                .schema(Schema.object().required("slot", Schema.integer("0–8.")))
                .handler((args, env) -> {
                    int slot = args.integer("slot", 0, 0, 8);
                    env.requireWorld().clickKey(mc -> mc.options.keyHotbarSlots[slot]);
                    int selected = env.client(mc -> mc.player.getInventory().getSelectedSlot());
                    return ToolResult.text("Selected hotbar slot " + selected + ".");
                }));
    }

    private static ToolResult typeText(Args args, ToolEnv env) {
        String text = args.string("text");
        env.requireScreen();
        if (args.has("into")) {
            double[] center = env.client(mc -> {
                AbstractWidget widget = Selectors.widget(mc.gui.screen(), args.object("into"));
                return new double[] {widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0};
            });
            env.context().clickAt(center[0], center[1]);
        }
        env.context().typeText(text);
        return ToolResult.text("Typed " + text.codePointCount(0, text.length()) + " characters.");
    }

    private static ToolResult pressScreenKey(Args args, ToolEnv env) {
        String key = args.string("key");
        String raw = SCREEN_KEYS.get(key);
        if (raw == null) {
            throw ToolException.invalid("unknown key " + key);
        }
        List<String> keys = new ArrayList<>();
        for (String modifier : args.strings("modifiers")) {
            String modifierKey = MODIFIER_KEYS.get(modifier);
            if (modifierKey == null) {
                throw ToolException.invalid("modifiers are shift, ctrl and alt");
            }
            keys.add(modifierKey);
        }
        keys.add(raw);
        env.context().pressKeys(keys.toArray(String[]::new));
        String screen = env.client(mc -> mc.gui.screen() == null ? "no screen" : mc.gui.screen().getClass().getSimpleName());
        return ToolResult.text("Pressed " + String.join("+", args.strings("modifiers")) + (args.strings("modifiers").isEmpty() ? "" : "+")
                + key + "; the screen is now " + screen + ".");
    }
}
