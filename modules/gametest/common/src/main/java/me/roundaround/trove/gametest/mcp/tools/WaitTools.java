package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonObject;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** {@code wait}: a number of ticks, or until a condition from a closed set holds. */
public final class WaitTools {
    private static final int MAX_TICKS = 2400;

    private WaitTools() {
    }

    public static void register(ToolRegistry tools) {
        tools.add(Tool.builder("wait")
                .title("Wait")
                .description("Wait some ticks (20 per second), or until a condition holds: a screen is open (or "
                        + "none, with null), a world is loaded or not, a block matches, or a new chat message "
                        + "matches a regex. Fails with WAIT_TIMEOUT after timeout_ticks. Read-only.")
                .readOnly()
                .budgetSeconds(MAX_TICKS / 20 + 10)
                .schema(Schema.object()
                        .prop("ticks", Schema.integer("Just wait this long, 1–2400."))
                        .prop("until", Schema.anyObject("One of {\"screen\": \"ContainerScreen\" or null}, "
                                + "{\"world_loaded\": true}, {\"block\": {\"pos\": [x, y, z], \"is\": \"minecraft:air\"}}, "
                                + "{\"chat\": \"regex\"}."))
                        .prop("timeout_ticks", Schema.integer("Give up after this many ticks, 1–2400. Default 200.")))
                .handler(WaitTools::waitFor));
    }

    private static ToolResult waitFor(Args args, ToolEnv env) {
        JsonObject until = args.object("until");
        if (until == null) {
            int ticks = args.integer("ticks", 20, 1, MAX_TICKS);
            env.context().waitTicks(ticks);
            return ToolResult.text("Waited " + ticks + " ticks.");
        }
        int timeout = args.integer("timeout_ticks", 200, 1, MAX_TICKS);
        String[] matched = new String[1];
        Predicate<Minecraft> condition = condition(until, env, matched);
        int waited;
        try {
            waited = env.context().waitFor(condition, timeout);
        } catch (me.roundaround.trove.gametest.GameTestAssertionException e) {
            if (e.getCause() instanceof ToolException tool) {
                throw tool;
            }
            if (e.getMessage() != null && e.getMessage().contains("not met within")) {
                throw new ToolException("WAIT_TIMEOUT", true,
                        "condition " + Json.GSON.toJson(until) + " did not hold within " + timeout + " ticks");
            }
            throw e;
        }
        JsonObject out = new JsonObject();
        out.addProperty("ticks", waited);
        if (matched[0] != null) {
            out.add("message", Json.untrusted(matched[0]));
        }
        return ToolResult.structured("Condition held after " + waited + " ticks.", out);
    }

    private static Predicate<Minecraft> condition(JsonObject until, ToolEnv env, String[] matched) {
        if (until.has("screen")) {
            if (until.get("screen").isJsonNull()) {
                return mc -> mc.gui.screen() == null;
            }
            String name = until.get("screen").getAsString();
            return mc -> Selectors.screenMatches(mc.gui.screen(), name);
        }
        if (until.has("world_loaded")) {
            boolean loaded = until.get("world_loaded").getAsBoolean();
            return mc -> (mc.level != null && mc.player != null) == loaded;
        }
        if (until.has("block")) {
            Args block = new Args(until.getAsJsonObject("block"));
            BlockPos pos = Selectors.blockPos(block.get("pos"), env);
            String is = block.string("is");
            return mc -> {
                if (mc.level == null) {
                    return false;
                }
                BlockState state = mc.level.getBlockState(pos);
                return is.contains("[")
                        ? Describe.blockState(state).equals(is)
                        : BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(is);
            };
        }
        if (until.has("chat")) {
            Pattern pattern;
            try {
                pattern = Pattern.compile(until.get("chat").getAsString());
            } catch (PatternSyntaxException e) {
                throw ToolException.invalid("chat is not a valid regex: " + e.getDescription());
            }
            Set<GuiMessage> before = WorldTools.chatSnapshot(env);
            return mc -> {
                List<GuiMessage> all = WorldTools.chat(mc);
                for (GuiMessage message : all) {
                    if (!before.contains(message)) {
                        String text = message.content().getString();
                        if (pattern.matcher(text).find()) {
                            matched[0] = text;
                            return true;
                        }
                    }
                }
                return false;
            };
        }
        throw ToolException.invalid("until needs screen, world_loaded, block or chat");
    }
}
