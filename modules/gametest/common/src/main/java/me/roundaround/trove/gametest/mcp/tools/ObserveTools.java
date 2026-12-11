package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.roundaround.trove.gametest.mcp.Args;
import me.roundaround.trove.gametest.mcp.Describe;
import me.roundaround.trove.gametest.mcp.Json;
import me.roundaround.trove.gametest.mcp.McpBridge;
import me.roundaround.trove.gametest.mcp.Schema;
import me.roundaround.trove.gametest.mcp.Selectors;
import me.roundaround.trove.gametest.mcp.Tool;
import me.roundaround.trove.gametest.mcp.ToolEnv;
import me.roundaround.trove.gametest.mcp.ToolException;
import me.roundaround.trove.gametest.mcp.ToolRegistry;
import me.roundaround.trove.gametest.mcp.ToolResult;
import me.roundaround.trove.gametest.screenshot.ImageDiff;
import me.roundaround.trove.gametest.screenshot.ImageScale;
import me.roundaround.trove.gametest.screenshot.PngEncoder;
import me.roundaround.trove.gametest.screenshot.Region;
import me.roundaround.trove.mixin.AbstractContainerScreenAccessor;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationThunk;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatType;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read-only tools: they look at the game and change nothing. */
public final class ObserveTools {
    private static final int MAX_BLOCKS = 4096;
    private static final int MAX_ENTITIES = 100;

    private ObserveTools() {
    }

    public static void register(ToolRegistry tools, McpBridge bridge) {
        tools.add(Tool.builder("game_status")
                .title("Game status")
                .description("Whether the game has finished loading, which screen is open, whether a world and "
                        + "player are up, and the window size. The only tool that answers while the game loads.")
                .readOnly()
                .handler((args, env) -> gameStatus(bridge, env)));

        tools.add(Tool.builder("screenshot")
                .title("Screenshot")
                .description("A PNG of the game window as it is right now, hover state included. Downscaled to "
                        + "max_width (default 1280). region crops to a GUI-coordinate rectangle first.")
                .readOnly()
                .schema(Schema.object()
                        .prop("max_width", Schema.integer("Largest width to return, 64–3840. Default 1280."))
                        .prop("region", Schema.anyObject("{x, y, width, height} in GUI coordinates."))
                        .prop("hide_gui", Schema.bool("Hide the HUD (F1) for the capture."))
                        .prop("save_as", Schema.string("Keep this capture as a named baseline for later compare_to."))
                        .prop("compare_to", Schema.string("baseline:<name>, or golden:<TestClass>/<name> for a game-test "
                                + "golden; returns the mismatch and a magenta diff image."))
                        .prop("per_loader", Schema.bool("The golden is per-loader. Default false.")))
                .handler(ObserveTools::screenshot));

        tools.add(Tool.builder("describe_screen")
                .title("Describe screen")
                .description("The open screen: class, title, every visible widget with its index, type, label, "
                        + "bounds and state, the tooltip under the cursor, and for container screens every slot. "
                        + "Widget and slot indices are what click_widget, pointer and menu_slot take, and stay "
                        + "valid only while this screen is open.")
                .readOnly()
                .schema(Schema.object()
                        .prop("depth", Schema.integer("How deep to walk nested layouts and lists. Default 8."))
                        .prop("narration", Schema.bool("Include each widget's narrator text. Default true.")))
                .handler(ObserveTools::describeScreen));

        tools.add(Tool.builder("player_state")
                .title("Player state")
                .description("Health, food, air, position, rotation, dimension, game mode, held items, effects "
                        + "and what the crosshair is on. side: server reads the integrated server's copy, "
                        + "which shows client/server mismatches.")
                .readOnly()
                .availableIn(Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object().prop("side", Schema.enumOf("Which copy to read. Default client.", "client", "server")))
                .handler(ObserveTools::playerState));

        tools.add(Tool.builder("inventory")
                .title("Inventory")
                .description("The non-empty slots of the player's inventory, their ender chest, or the container "
                        + "block at a position. side defaults to server, the authoritative copy; the client copy "
                        + "exists only for the player inventory.")
                .readOnly()
                .availableIn(Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object()
                        .prop("target", Schema.enumOf("Default player.", "player", "ender_chest", "container"))
                        .prop("pos", Schema.position("The container block, for target container."))
                        .prop("side", Schema.enumOf("Default server.", "client", "server")))
                .handler(ObserveTools::inventory));

        tools.add(Tool.builder("get_blocks")
                .title("Get blocks")
                .description("Block states at a position or in a box of up to 4,096 blocks, as a palette plus "
                        + "indices ordered x fastest, then z, then y. Never loads a chunk: positions in unloaded "
                        + "chunks come back as -1.")
                .readOnly()
                .availableIn(Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object()
                        .prop("pos", Schema.position("A single block."))
                        .prop("from", Schema.position("One corner of a box."))
                        .prop("to", Schema.position("The opposite corner."))
                        .prop("side", Schema.enumOf("Default client.", "client", "server")))
                .handler(ObserveTools::getBlocks));

        tools.add(Tool.builder("list_entities")
                .title("List entities")
                .description("Entities near the player, nearest first, with the ids other tools take.")
                .readOnly()
                .availableIn(Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object()
                        .prop("type", Schema.string("Only this entity type, e.g. minecraft:cow."))
                        .prop("radius", Schema.number("Blocks from the player, up to 256. Default 32."))
                        .prop("side", Schema.enumOf("Default client.", "client", "server")))
                .handler(ObserveTools::listEntities));

        tools.add(Tool.builder("get_stat")
                .title("Get statistic")
                .description("A statistic's value from the server's authoritative counter, e.g. type "
                        + "minecraft:custom with id minecraft:jump, or minecraft:mined with minecraft:stone.")
                .readOnly()
                .availableIn(Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object()
                        .prop("type", Schema.string("The stat type. Default minecraft:custom."))
                        .required("id", Schema.string("The stat's id within its type.")))
                .handler(ObserveTools::getStat));
    }

    private static ToolResult gameStatus(McpBridge bridge, ToolEnv env) {
        JsonObject out = new JsonObject();
        out.addProperty("loaded", bridge.isReady());
        out.addProperty("paused_by_player", bridge.isPaused());
        if (!bridge.isReady()) {
            return ToolResult.structured("Still loading.", out);
        }
        String summary = env.client(mc -> {
            out.addProperty("minecraft_version", SharedConstants.getCurrentVersion().name());
            String loader = System.getProperty("trove.gametest.loader");
            if (loader != null) {
                out.addProperty("loader", loader);
            }
            Screen screen = mc.gui.screen();
            out.add("screen", Describe.nullable(screen == null ? null : screen.getClass().getSimpleName()));
            if (screen != null) {
                out.addProperty("screen_title", screen.getTitle().getString());
            }
            Window window = mc.getWindow();
            JsonObject windowJson = new JsonObject();
            windowJson.add("size", Json.ints(window.getScreenWidth(), window.getScreenHeight()));
            windowJson.add("gui_size", Json.ints(window.getGuiScaledWidth(), window.getGuiScaledHeight()));
            windowJson.addProperty("gui_scale", window.getGuiScale());
            windowJson.addProperty("focused", mc.isWindowActive());
            out.add("window", windowJson);
            boolean inWorld = mc.level != null && mc.player != null;
            out.addProperty("in_world", inWorld);
            if (inWorld) {
                JsonObject world = new JsonObject();
                IntegratedServer server = mc.getSingleplayerServer();
                if (server != null) {
                    world.addProperty("kind", "integrated");
                    world.addProperty("name", server.getWorldData().getLevelName());
                } else {
                    world.addProperty("kind", "remote");
                    if (mc.getCurrentServer() != null) {
                        world.addProperty("address", mc.getCurrentServer().ip);
                    }
                }
                world.addProperty("dimension", mc.level.dimension().identifier().toString());
                out.add("world", world);
                LocalPlayer player = mc.player;
                JsonObject playerJson = new JsonObject();
                playerJson.add("pos", Json.doubles(player.getX(), player.getY(), player.getZ()));
                playerJson.addProperty("game_mode", mc.gameMode.getPlayerMode().getName());
                playerJson.addProperty("health", player.getHealth());
                out.add("player", playerJson);
            }
            return (screen == null ? "No screen open" : "Screen " + screen.getClass().getSimpleName())
                    + (inWorld ? ", in a world." : ", no world loaded.");
        });
        return ToolResult.structured(summary, out);
    }

    private static ToolResult screenshot(Args args, ToolEnv env) throws Exception {
        int maxWidth = args.integer("max_width", 1280, 64, 3840);
        Region region = null;
        JsonObject regionJson = args.object("region");
        if (regionJson != null) {
            Args r = new Args(regionJson);
            region = Region.gui(r.integer("x"), r.integer("y"), r.integer("width"), r.integer("height"));
        }
        boolean hideGui = args.bool("hide_gui", false);
        boolean wasHidden = env.client(mc -> mc.gui.hud.isHidden());
        ImageDiff.Cropped frame;
        if (hideGui && !wasHidden) {
            env.client(mc -> {
                mc.gui.hud.toggle();
                return null;
            });
            try {
                env.context().waitTicks(2);
                frame = env.screenshots().captureFrame(region);
            } finally {
                env.client(mc -> {
                    if (mc.gui.hud.isHidden()) {
                        mc.gui.hud.toggle();
                    }
                    return null;
                });
            }
        } else {
            frame = env.screenshots().captureFrame(region);
        }
        ImageDiff.Cropped scaled = ImageScale.fitWidth(frame.pixels(), frame.width(), frame.height(), maxWidth);
        byte[] png = PngEncoder.encodeRgb(scaled.pixels(), scaled.width(), scaled.height());
        JsonObject data = new JsonObject();
        data.addProperty("width", scaled.width());
        data.addProperty("height", scaled.height());
        data.addProperty("source_width", frame.width());
        data.addProperty("source_height", frame.height());
        String saveAs = args.string("save_as", null);
        if (saveAs != null) {
            env.baselines().put(saveAs, frame);
            data.addProperty("saved_as", saveAs);
        }
        ToolResult result = ToolResult.text("image/png, " + scaled.width() + " × " + scaled.height()
                        + (scaled.width() != frame.width() ? " (from " + frame.width() + " × " + frame.height() + ")" : ""))
                .addImage(png);
        if (args.has("compare_to")) {
            compare(args, env, frame, maxWidth, data, result);
        }
        return result.withStructured(data);
    }

    /** Compare the (unscaled) capture with a saved baseline or a game-test golden; adds a diff image on mismatch. */
    private static void compare(Args args, ToolEnv env, ImageDiff.Cropped actual, int maxWidth, JsonObject data, ToolResult result) {
        String target = args.string("compare_to");
        ImageDiff.Cropped expected;
        if (target.startsWith("baseline:")) {
            expected = env.baselines().get(target.substring("baseline:".length()));
            if (expected == null) {
                throw new ToolException("NO_BASELINE", false, "no baseline named " + target.substring(9)
                        + "; take one with save_as first");
            }
        } else if (target.startsWith("golden:") && target.indexOf('/') > 7) {
            String testClass = target.substring(7, target.indexOf('/'));
            String name = target.substring(target.indexOf('/') + 1);
            expected = env.screenshots().readGolden(testClass, name, args.bool("per_loader", false));
            if (expected == null) {
                throw new ToolException("NO_GOLDEN", false, "no golden " + name + " for " + testClass);
            }
        } else {
            throw ToolException.invalid("compare_to is baseline:<name> or golden:<TestClass>/<name>");
        }
        int tolerance = env.screenshots().defaultChannelTolerance();
        double maxPercent = env.screenshots().defaultMaxDiffPercent();
        ImageDiff.Result diff = ImageDiff.compare(expected.pixels(), expected.width(), expected.height(),
                actual.pixels(), actual.width(), actual.height(), tolerance, maxPercent, true);
        JsonObject comparison = new JsonObject();
        comparison.addProperty("against", target);
        comparison.addProperty("passed", diff.passed());
        if (diff.dimensionMismatch()) {
            comparison.add("expected_size", Json.ints(expected.width(), expected.height()));
            comparison.add("actual_size", Json.ints(actual.width(), actual.height()));
        } else {
            comparison.addProperty("mismatched_pixels", diff.mismatches());
            comparison.addProperty("percent", diff.percent());
            comparison.addProperty("max_percent", maxPercent);
            if (!diff.passed()) {
                int[] pixels = ImageDiff.diffImage(expected.pixels(), actual.pixels(), actual.width(), actual.height(), tolerance, true);
                ImageDiff.Cropped scaledDiff = ImageScale.fitWidth(pixels, actual.width(), actual.height(), maxWidth);
                result.addText("Differences in magenta:");
                result.addImage(PngEncoder.encodeRgb(scaledDiff.pixels(), scaledDiff.width(), scaledDiff.height()));
            }
        }
        data.add("comparison", comparison);
        result.addText(diff.passed() ? "Matches " + target + "." : diff.dimensionMismatch()
                ? "Sizes differ from " + target + "."
                : String.format(java.util.Locale.ROOT, "%.4f%% of pixels differ from %s.", diff.percent(), target));
    }

    private static ToolResult describeScreen(Args args, ToolEnv env) {
        int depth = args.integer("depth", 8, 0, 32);
        boolean narration = args.bool("narration", true);
        List<String> tooltip = env.context().tooltip();
        JsonObject out = env.client(mc -> {
            JsonObject json = new JsonObject();
            Screen screen = mc.gui.screen();
            if (screen == null) {
                json.add("screen", com.google.gson.JsonNull.INSTANCE);
                json.addProperty("in_world", mc.level != null);
                return json;
            }
            json.addProperty("screen", screen.getClass().getSimpleName());
            json.addProperty("class", screen.getClass().getName());
            json.addProperty("title", screen.getTitle().getString());
            Window window = mc.getWindow();
            json.addProperty("gui_scale", window.getGuiScale());
            json.add("size", Json.ints(window.getGuiScaledWidth(), window.getGuiScaledHeight()));
            json.add("cursor", Json.doubles(
                    mc.mouseHandler.getScaledXPos(window), mc.mouseHandler.getScaledYPos(window)));

            List<AbstractWidget> widgets = Selectors.widgets(screen, depth);
            JsonArray widgetJson = new JsonArray();
            for (int i = 0; i < widgets.size(); i++) {
                AbstractWidget widget = widgets.get(i);
                JsonObject w = new JsonObject();
                w.addProperty("index", i);
                w.addProperty("type", Describe.typeName(widget.getClass()));
                Describe.label(w, widget.getMessage());
                w.add("bounds", Json.ints(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
                w.addProperty("active", widget.isActive());
                if (widget.isFocused()) {
                    w.addProperty("focused", true);
                }
                if (widget.isHovered()) {
                    w.addProperty("hovered", true);
                }
                if (widget instanceof EditBox editBox) {
                    w.add("value", Json.untrusted(editBox.getValue()));
                }
                if (widget instanceof Checkbox checkbox) {
                    w.addProperty("selected", checkbox.selected());
                }
                if (narration) {
                    String narrated = narrate(widget);
                    if (!narrated.isBlank() && !narrated.equals(widget.getMessage().getString())) {
                        w.addProperty("narration", narrated);
                    }
                }
                widgetJson.add(w);
            }
            json.add("widgets", widgetJson);

            if (screen instanceof AbstractContainerScreen<?> container) {
                describeSlots(json, container, mc);
            }
            return json;
        });
        if (!tooltip.isEmpty()) {
            JsonArray lines = new JsonArray();
            tooltip.forEach(line -> lines.add(Json.untrusted(line)));
            out.add("tooltip", lines);
        }
        String summary = out.get("screen").isJsonNull()
                ? "No screen is open."
                : "Screen " + out.get("screen").getAsString() + " \"" + out.get("title").getAsString() + "\": "
                        + out.getAsJsonArray("widgets").size() + " widgets"
                        + (out.has("slots") ? ", " + out.getAsJsonArray("slots").size() + " slots" : "") + ".";
        return ToolResult.structured(summary, out);
    }

    private static void describeSlots(JsonObject json, AbstractContainerScreen<?> container, Minecraft mc) {
        AbstractContainerMenu menu = container.getMenu();
        AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) (Object) container;
        HolderLookup.Provider registries = mc.level == null ? null : mc.level.registryAccess();
        JsonArray slots = new JsonArray();
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            JsonObject s = Describe.item(slot.getItem(), registries);
            s.addProperty("index", i);
            s.addProperty("in", slot.container instanceof net.minecraft.world.entity.player.Inventory ? "player" : "menu");
            s.add("center", Json.ints(accessor.trove$getLeftPos() + slot.x + 8, accessor.trove$getTopPos() + slot.y + 8));
            slots.add(s);
        }
        json.add("slots", slots);
        json.add("carried", Describe.item(menu.getCarried(), registries));
        SlotWidget hovered = accessor.trove$getHoveredSlot();
        if (hovered != null) {
            json.addProperty("hovered_slot", menu.slots.indexOf(hovered.slot()));
        }
    }

    private static String narrate(AbstractWidget widget) {
        StringBuilder out = new StringBuilder();
        NarrationElementOutput collector = new NarrationElementOutput() {
            @Override
            public void add(NarratedElementType type, NarrationThunk<?> contents) {
                contents.getText(text -> {
                    if (!text.isBlank()) {
                        if (!out.isEmpty()) {
                            out.append(" | ");
                        }
                        out.append(text);
                    }
                });
            }

            @Override
            public NarrationElementOutput nest() {
                return this;
            }

            @Override
            public NarrationTrigger narrationTrigger() {
                return NarrationTrigger.SYSTEM;
            }
        };
        try {
            widget.updateNarration(collector);
        } catch (RuntimeException e) {
            return "";
        }
        return out.toString();
    }

    private static ToolResult playerState(Args args, ToolEnv env) {
        String side = args.string("side", "client");
        env.requireWorld();
        JsonObject out;
        if ("server".equals(side)) {
            env.requireIntegratedServer();
            out = env.world().computeOnServerPlayer(player -> {
                JsonObject json = playerJson(player, player.level().registryAccess());
                json.addProperty("game_mode", player.gameMode().getName());
                return json;
            });
        } else {
            out = env.client(mc -> {
                LocalPlayer player = mc.player;
                JsonObject json = playerJson(player, mc.level.registryAccess());
                json.addProperty("game_mode", mc.gameMode.getPlayerMode().getName());
                json.add("crosshair", crosshair(mc));
                return json;
            });
        }
        out.addProperty("side", side);
        JsonArray pos = out.getAsJsonArray("pos");
        return ToolResult.structured("Player at " + pos.get(0) + " " + pos.get(1) + " " + pos.get(2)
                + ", health " + out.get("health").getAsFloat() + ".", out);
    }

    private static JsonObject playerJson(Player player, HolderLookup.Provider registries) {
        JsonObject json = new JsonObject();
        json.addProperty("entity_id", player.getId());
        json.add("pos", Json.doubles(player.getX(), player.getY(), player.getZ()));
        json.add("block_pos", Describe.pos(player.blockPosition()));
        json.add("rotation", Json.doubles(player.getYRot(), player.getXRot()));
        json.addProperty("dimension", player.level().dimension().identifier().toString());
        json.addProperty("health", player.getHealth());
        json.addProperty("max_health", player.getMaxHealth());
        json.addProperty("absorption", player.getAbsorptionAmount());
        json.addProperty("food", player.getFoodData().getFoodLevel());
        json.addProperty("saturation", player.getFoodData().getSaturationLevel());
        json.addProperty("air", player.getAirSupply());
        json.addProperty("frozen_ticks", player.getTicksFrozen());
        json.addProperty("on_fire", player.isOnFire());
        json.addProperty("on_ground", player.onGround());
        json.addProperty("selected_slot", player.getInventory().getSelectedSlot());
        json.add("main_hand", Describe.item(player.getMainHandItem(), registries));
        json.add("off_hand", Describe.item(player.getOffhandItem(), registries));
        json.add("effects", Describe.effects(player));
        return json;
    }

    private static JsonObject crosshair(Minecraft mc) {
        JsonObject out = new JsonObject();
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            out.addProperty("type", "block");
            out.add("pos", Describe.pos(block.getBlockPos()));
            out.addProperty("face", block.getDirection().getSerializedName());
            out.addProperty("state", Describe.blockState(mc.level.getBlockState(block.getBlockPos())));
        } else if (hit instanceof EntityHitResult entity) {
            out.addProperty("type", "entity");
            out.add("entity", Describe.entity(entity.getEntity(), mc.player.position()));
        } else {
            out.addProperty("type", "miss");
        }
        return out;
    }

    private static ToolResult inventory(Args args, ToolEnv env) {
        String target = args.string("target", "player");
        String side = args.string("side", "server");
        env.requireWorld();
        JsonArray slots;
        if ("client".equals(side)) {
            if (!"player".equals(target)) {
                throw ToolException.invalid("only the player inventory has a client copy; use side server");
            }
            slots = env.client(mc -> containerSlots(mc.player.getInventory(), mc.level.registryAccess()));
        } else {
            env.requireIntegratedServer();
            BlockPos pos = "container".equals(target) ? Selectors.blockPos(args.get("pos"), env) : null;
            slots = env.world().computeOnServerPlayer(player -> switch (target) {
                case "player" -> containerSlots(player.getInventory(), player.level().registryAccess());
                case "ender_chest" -> containerSlots(player.getEnderChestInventory(), player.level().registryAccess());
                case "container" -> {
                    BlockEntity blockEntity = player.level().getBlockEntity(pos);
                    if (!(blockEntity instanceof Container container)) {
                        throw new ToolException("NO_CONTAINER", false, "no container block at " + pos.toShortString());
                    }
                    yield containerSlots(container, player.level().registryAccess());
                }
                default -> throw ToolException.invalid("target is player, ender_chest or container");
            });
        }
        JsonObject out = new JsonObject();
        out.addProperty("target", target);
        out.addProperty("side", side);
        out.add("slots", slots);
        return ToolResult.structured(slots.size() + " non-empty slots in the " + target.replace('_', ' ') + ".", out);
    }

    private static JsonArray containerSlots(Container container, HolderLookup.Provider registries) {
        JsonArray out = new JsonArray();
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                JsonObject slot = Describe.item(stack, registries);
                slot.addProperty("slot", i);
                out.add(slot);
            }
        }
        return out;
    }

    private static ToolResult getBlocks(Args args, ToolEnv env) {
        env.requireWorld();
        BlockPos from;
        BlockPos to;
        if (args.has("pos")) {
            from = Selectors.blockPos(args.get("pos"), env);
            to = from;
        } else if (args.has("from") && args.has("to")) {
            BlockPos a = Selectors.blockPos(args.get("from"), env);
            BlockPos b = Selectors.blockPos(args.get("to"), env);
            from = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
            to = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        } else {
            throw ToolException.invalid("give pos, or from and to");
        }
        int sx = to.getX() - from.getX() + 1;
        int sy = to.getY() - from.getY() + 1;
        int sz = to.getZ() - from.getZ() + 1;
        if ((long) sx * sy * sz > MAX_BLOCKS) {
            throw ToolException.invalid("the box holds " + ((long) sx * sy * sz) + " blocks; the limit is " + MAX_BLOCKS);
        }
        boolean server = "server".equals(args.string("side", "client"));
        BlockPos min = from;
        JsonObject out;
        if (server) {
            env.requireIntegratedServer();
            out = env.world().computeOnServerPlayer(player -> readBlocks(player.level(), min, sx, sy, sz));
        } else {
            out = env.client(mc -> readBlocks(mc.level, min, sx, sy, sz));
        }
        out.add("from", Describe.pos(from));
        out.add("size", Json.ints(sx, sy, sz));
        out.addProperty("side", server ? "server" : "client");
        String summary = sx * sy * sz == 1
                ? "Block at " + from.toShortString() + ": " + firstState(out) + "."
                : sx * sy * sz + " blocks, " + out.getAsJsonArray("palette").size() + " distinct states.";
        return ToolResult.structured(summary, out);
    }

    private static String firstState(JsonObject out) {
        int index = out.getAsJsonArray("blocks").get(0).getAsInt();
        return index < 0 ? "unloaded" : out.getAsJsonArray("palette").get(index).getAsString();
    }

    private static JsonObject readBlocks(Level level, BlockPos min, int sx, int sy, int sz) {
        Map<String, Integer> palette = new LinkedHashMap<>();
        JsonArray blocks = new JsonArray();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    cursor.set(min.getX() + x, min.getY() + y, min.getZ() + z);
                    if (!level.isLoaded(cursor)) {
                        blocks.add(-1);
                        continue;
                    }
                    String state = Describe.blockState(level.getBlockState(cursor));
                    blocks.add(palette.computeIfAbsent(state, key -> palette.size()));
                }
            }
        }
        JsonObject out = new JsonObject();
        JsonArray paletteJson = new JsonArray();
        palette.keySet().forEach(paletteJson::add);
        out.add("palette", paletteJson);
        out.add("blocks", blocks);
        return out;
    }

    private static ToolResult listEntities(Args args, ToolEnv env) {
        String type = args.string("type", null);
        double radius = Math.min(256.0, args.number("radius", 32.0));
        boolean server = "server".equals(args.string("side", "client"));
        env.requireWorld();
        JsonArray entities;
        if (server) {
            env.requireIntegratedServer();
            entities = env.world().computeOnServerPlayer(player ->
                    nearby(((ServerLevel) player.level()).getAllEntities(), player, type, radius));
        } else {
            entities = env.client(mc -> nearby(mc.level.entitiesForRendering(), mc.player, type, radius));
        }
        JsonObject out = new JsonObject();
        out.add("entities", entities);
        out.addProperty("side", server ? "server" : "client");
        return ToolResult.structured(entities.size() + " entities within " + radius + " blocks.", out);
    }

    private static JsonArray nearby(Iterable<Entity> all, Player player, String type, double radius) {
        Vec3 origin = player.position();
        List<Entity> matches = new ArrayList<>();
        for (Entity entity : all) {
            if (entity == player || entity.getId() == player.getId()) {
                continue;
            }
            if (type != null && !BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(type)) {
                continue;
            }
            if (entity.position().distanceTo(origin) <= radius) {
                matches.add(entity);
            }
        }
        matches.sort(Comparator.comparingDouble(entity -> entity.position().distanceTo(origin)));
        JsonArray out = new JsonArray();
        for (int i = 0; i < Math.min(MAX_ENTITIES, matches.size()); i++) {
            out.add(Describe.entity(matches.get(i), origin));
        }
        return out;
    }

    private static ToolResult getStat(Args args, ToolEnv env) {
        String typeId = args.string("type", "minecraft:custom");
        String id = args.string("id");
        env.requireIntegratedServer();
        StatType<?> type = BuiltInRegistries.STAT_TYPE.get(Identifier.parse(typeId))
                .orElseThrow(() -> ToolException.invalid("unknown stat type " + typeId))
                .value();
        Stat<?> stat = statOf(type, id);
        int value = env.world().getStat(stat);
        JsonObject out = new JsonObject();
        out.addProperty("type", typeId);
        out.addProperty("id", id);
        out.addProperty("value", value);
        return ToolResult.structured(typeId + " " + id + " = " + value + ".", out);
    }

    private static <T> Stat<T> statOf(StatType<T> type, String id) {
        T value = type.getRegistry().get(Identifier.parse(id))
                .orElseThrow(() -> ToolException.invalid("unknown " + id + " for stat type " + type))
                .value();
        return type.get(value);
    }
}
