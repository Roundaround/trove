package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.roundaround.trove.gametest.ClientMenu;
import me.roundaround.trove.gametest.ClientWorld;
import me.roundaround.trove.gametest.Modifier;
import me.roundaround.trove.gametest.MouseButton;
import me.roundaround.trove.gametest.mcp.Args;
import me.roundaround.trove.gametest.mcp.Describe;
import me.roundaround.trove.gametest.mcp.Json;
import me.roundaround.trove.gametest.mcp.Schema;
import me.roundaround.trove.gametest.mcp.Selectors;
import me.roundaround.trove.gametest.mcp.Tool;
import me.roundaround.trove.gametest.mcp.ToolEnv;
import me.roundaround.trove.gametest.mcp.ToolException;
import me.roundaround.trove.gametest.mcp.ToolRegistry;
import me.roundaround.trove.gametest.mcp.ToolResult;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Tools that drive screens: click widgets, move and click the pointer, open menus, and work their slots. */
public final class ScreenTools {
    private static final String WIDGET_SELECTOR = "A widget: {\"label\": \"Done\"}, {\"key\": \"gui.done\"}, "
            + "{\"index\": 3} from describe_screen, or {\"type\": \"CycleButton\", \"nth\": 1}.";
    private static final String POINT = "{\"x\": …, \"y\": …} in GUI coordinates, {\"slot\": n} on a container "
            + "screen, or a widget selector (its centre).";

    private ScreenTools() {
    }

    public static void register(ToolRegistry tools) {
        tools.add(Tool.builder("click_widget")
                .title("Click widget")
                .description("Click a widget on the open screen. Buttons are pressed directly, like a game test "
                        + "does; any other widget gets a real click at its centre.")
                .availableIn(Tool.Availability.TITLE_SCREEN, Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object()
                        .prop("label", Schema.string("The widget's visible label."))
                        .prop("key", Schema.string("The label's translation key."))
                        .prop("index", Schema.integer("The index describe_screen reported."))
                        .prop("type", Schema.string("A widget class name, simple or full."))
                        .prop("nth", Schema.integer("Which match of type, from 0."))
                        .prop("button", Schema.enumOf("Default left.", "left", "right", "middle"))
                        .prop("modifiers", Schema.arrayOf("Held while clicking.", Schema.enumOf("", "shift", "ctrl", "alt"))))
                .handler(ScreenTools::clickWidget));

        tools.add(Tool.builder("pointer")
                .title("Pointer")
                .description("Drive the mouse on the open screen: move (hover), click, down, up, drag or scroll. "
                        + "Returns the tooltip showing afterwards. Scrolling with no screen open turns the hotbar.")
                .schema(Schema.object()
                        .required("action", Schema.enumOf("", "move", "click", "down", "up", "drag", "scroll"))
                        .prop("at", Schema.anyObject("Where: " + POINT + " Scroll may omit it."))
                        .prop("to", Schema.anyObject("For drag, the end point, same forms as at."))
                        .prop("button", Schema.enumOf("Default left.", "left", "right", "middle"))
                        .prop("amount", Schema.number("For scroll, notches; positive scrolls up. Default 1."))
                        .prop("steps", Schema.integer("For drag, ticks to spread the motion over. Default 8."))
                        .prop("modifiers", Schema.arrayOf("Held during click, down and up.", Schema.enumOf("", "shift", "ctrl", "alt"))))
                .budgetSeconds(40)
                .handler(ScreenTools::pointer));

        tools.add(Tool.builder("open_menu")
                .title("Open menu")
                .description("Open a container screen: the player inventory, the block at a position (chest, "
                        + "furnace, anvil, …) or an entity (villager, horse, …). Waits until the screen is up.")
                .availableIn(Tool.Availability.IN_WORLD)
                .schema(Schema.object()
                        .prop("inventory", Schema.bool("Open the player's own inventory."))
                        .prop("block", Schema.position("A block with a menu."))
                        .prop("entity_id", Schema.integer("An entity with a menu.")))
                .handler(ScreenTools::openMenu));

        tools.add(Tool.builder("menu_slot")
                .title("Menu slot")
                .description("Work the open container menu through the real click packets: pickup (left-click), "
                        + "right_click, quick_move (shift-click), take, button (a menu button id such as an "
                        + "enchanting option), or rename (the anvil name field). Slot indices come from describe_screen.")
                .availableIn(Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object()
                        .required("action", Schema.enumOf("", "pickup", "right_click", "quick_move", "take", "button", "rename"))
                        .prop("slot", Schema.integer("Menu slot index."))
                        .prop("button_id", Schema.integer("For button."))
                        .prop("text", Schema.string("For rename.")))
                .handler(ScreenTools::menuSlot));
    }

    private static ToolResult clickWidget(Args args, ToolEnv env) {
        MouseButton button = button(args);
        Set<Modifier> modifiers = modifiers(args);
        Object[] found = env.client(mc -> {
            AbstractWidget widget = Selectors.widget(mc.gui.screen(), args.raw());
            return new Object[] {widget, widget.getMessage().getString(), Describe.typeName(widget.getClass()),
                    widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0};
        });
        AbstractWidget widget = (AbstractWidget) found[0];
        if (widget instanceof AbstractButton && button == MouseButton.LEFT) {
            env.context().clickWidget(widget, modifiers);
        } else {
            env.context().clickAt((double) found[3], (double) found[4], button, modifiers);
        }
        env.context().waitTicks(2);
        String screen = env.client(mc -> mc.gui.screen() == null ? "no screen" : mc.gui.screen().getClass().getSimpleName());
        return ToolResult.text("Clicked " + found[2] + (((String) found[1]).isEmpty() ? "" : " \"" + found[1] + "\"")
                + "; the screen is now " + screen + ".");
    }

    private static ToolResult pointer(Args args, ToolEnv env) {
        String action = args.string("action");
        MouseButton button = button(args);
        Set<Modifier> modifiers = modifiers(args);
        double[] at = args.has("at") ? point(env, args.object("at")) : null;
        if (at == null && !"scroll".equals(action)) {
            throw ToolException.invalid(action + " needs at");
        }
        switch (action) {
            case "move" -> env.context().moveMouse(at[0], at[1]);
            case "click" -> env.context().clickAt(at[0], at[1], button, modifiers);
            case "down" -> env.context().mouseDown(at[0], at[1], button, modifiers);
            case "up" -> env.context().mouseUp(at[0], at[1], button, modifiers);
            case "drag" -> {
                if (!args.has("to")) {
                    throw ToolException.invalid("drag needs to");
                }
                double[] to = point(env, args.object("to"));
                env.context().drag(at[0], at[1], to[0], to[1], button, args.integer("steps", 8, 1, 200));
            }
            case "scroll" -> {
                double amount = args.number("amount", 1.0);
                if (at == null) {
                    env.context().scroll(amount);
                } else {
                    env.context().scroll(at[0], at[1], amount);
                }
            }
            default -> throw ToolException.invalid("unknown action " + action);
        }
        List<String> tooltip = env.context().tooltip();
        JsonObject out = new JsonObject();
        out.addProperty("action", action);
        if (at != null) {
            out.add("at", Json.doubles(at[0], at[1]));
        }
        String screen = env.client(mc -> mc.gui.screen() == null ? null : mc.gui.screen().getClass().getSimpleName());
        out.add("screen", Describe.nullable(screen));
        JsonArray lines = new JsonArray();
        tooltip.forEach(line -> lines.add(Json.untrusted(line)));
        out.add("tooltip", lines);
        String summary = "Pointer " + action + (at == null ? "" : String.format(Locale.ROOT, " at %.1f, %.1f", at[0], at[1]))
                + (tooltip.isEmpty() ? "; no tooltip." : "; tooltip: " + String.join(" / ", tooltip));
        return ToolResult.structured(summary, out);
    }

    private static double[] point(ToolEnv env, JsonObject at) {
        return env.client(mc -> {
            Screen screen = mc.gui.screen();
            if (screen == null && !(at.has("x") && at.has("y"))) {
                throw ToolException.noScreen();
            }
            return Selectors.point(screen, at);
        });
    }

    private static ToolResult openMenu(Args args, ToolEnv env) {
        ClientWorld world = env.requireWorld();
        @SuppressWarnings({"unchecked", "rawtypes"})
        Class<? extends AbstractContainerScreen<?>> any = (Class) AbstractContainerScreen.class;
        if (args.bool("inventory", false)) {
            world.openInventory();
        } else if (args.has("block")) {
            BlockPos pos = Selectors.blockPos(args.get("block"), env);
            world.openMenu(pos, any);
        } else if (args.has("entity_id")) {
            int id = args.integer("entity_id");
            Entity entity = env.client(mc -> Selectors.entity(mc, id));
            world.openMenu(entity, any);
        } else {
            throw ToolException.invalid("give inventory, block or entity_id");
        }
        JsonObject out = env.client(mc -> {
            AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
            JsonObject json = new JsonObject();
            json.addProperty("screen", screen.getClass().getSimpleName());
            json.addProperty("title", screen.getTitle().getString());
            long playerSlots = screen.getMenu().slots.stream()
                    .filter(slot -> slot.container instanceof net.minecraft.world.entity.player.Inventory)
                    .count();
            json.addProperty("container_slots", screen.getMenu().slots.size() - playerSlots);
            json.addProperty("player_slots", playerSlots);
            return json;
        });
        return ToolResult.structured("Opened " + out.get("screen").getAsString() + " \"" + out.get("title").getAsString()
                + "\": " + out.get("container_slots").getAsLong() + " container slots, "
                + out.get("player_slots").getAsLong() + " player slots.", out);
    }

    private static ToolResult menuSlot(Args args, ToolEnv env) {
        ClientMenu menu = env.requireMenu();
        String action = args.string("action");
        switch (action) {
            case "pickup" -> menu.pickup(args.integer("slot"));
            case "right_click" -> menu.rightClick(args.integer("slot"));
            case "quick_move" -> menu.quickMove(args.integer("slot"));
            case "take" -> menu.take(args.integer("slot"));
            case "button" -> menu.clickMenuButton(args.integer("button_id"));
            case "rename" -> menu.rename(args.string("text"));
            default -> throw ToolException.invalid("unknown action " + action);
        }
        JsonObject out = env.client(mc -> {
            JsonObject json = new JsonObject();
            if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
                json.addProperty("closed", true);
                return json;
            }
            var registries = mc.level.registryAccess();
            json.add("carried", Describe.item(screen.getMenu().getCarried(), registries));
            if (args.has("slot")) {
                int slot = args.integer("slot");
                if (slot >= 0 && slot < screen.getMenu().slots.size()) {
                    json.add("slot", Describe.item(screen.getMenu().slots.get(slot).getItem(), registries));
                }
            }
            return json;
        });
        return ToolResult.structured("Did " + action + (args.has("slot") ? " on slot " + args.integer("slot") : "") + ".", out);
    }

    private static MouseButton button(Args args) {
        return switch (args.string("button", "left")) {
            case "left" -> MouseButton.LEFT;
            case "right" -> MouseButton.RIGHT;
            case "middle" -> MouseButton.MIDDLE;
            default -> throw ToolException.invalid("button is left, right or middle");
        };
    }

    private static Set<Modifier> modifiers(Args args) {
        Set<Modifier> out = EnumSet.noneOf(Modifier.class);
        for (String name : args.strings("modifiers")) {
            out.add(switch (name) {
                case "shift" -> Modifier.SHIFT;
                case "ctrl" -> Modifier.CTRL;
                case "alt" -> Modifier.ALT;
                default -> throw ToolException.invalid("modifiers are shift, ctrl and alt");
            });
        }
        return out;
    }
}
