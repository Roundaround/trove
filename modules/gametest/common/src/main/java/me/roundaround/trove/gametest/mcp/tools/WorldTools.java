package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.roundaround.trove.gametest.ClientWorld;
import me.roundaround.trove.gametest.mcp.Args;
import me.roundaround.trove.gametest.mcp.Json;
import me.roundaround.trove.gametest.mcp.Schema;
import me.roundaround.trove.gametest.mcp.Tool;
import me.roundaround.trove.gametest.mcp.ToolEnv;
import me.roundaround.trove.gametest.mcp.ToolException;
import me.roundaround.trove.gametest.mcp.ToolRegistry;
import me.roundaround.trove.gametest.mcp.ToolResult;
import me.roundaround.trove.mixin.ChatComponentAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Tools that load, join or leave worlds, and run commands in them. */
public final class WorldTools {
    static final String WORLD_PREFIX = "trove-mcp-";

    private WorldTools() {
    }

    public static void register(ToolRegistry tools) {
        tools.add(Tool.builder("create_world")
                .title("Create world")
                .description("Create and join a fresh flat single-player world with cheats on (seed 0). Leaves any "
                        + "loaded world first. Worlds are named trove-mcp-… and are never deleted automatically.")
                .destructive()
                .budgetSeconds(180)
                .schema(Schema.object()
                        .prop("game_mode", Schema.enumOf("Default creative.", "creative", "survival", "adventure", "spectator"))
                        .prop("keep_inventory", Schema.bool("Default true."))
                        .prop("stop_time", Schema.bool("Freeze time at noon. Default true."))
                        .prop("clear_weather", Schema.bool("Default true.")))
                .handler(WorldTools::createWorld));

        tools.add(Tool.builder("connect_server")
                .title("Connect to server")
                .description("Join a server by host:port and wait until the player is in. Loopback addresses only "
                        + "unless the build set allowRemoteServers. Leaves any loaded world first.")
                .destructive()
                .budgetSeconds(90)
                .schema(Schema.object().required("address", Schema.string("host:port, e.g. localhost:25565.")))
                .handler(WorldTools::connectServer));

        tools.add(Tool.builder("return_to_title")
                .title("Return to title")
                .description("Leave the current world or server and wait at the title screen. A single-player "
                        + "world is saved and its server stopped first.")
                .destructive()
                .budgetSeconds(60)
                .handler((args, env) -> {
                    env.context().returnToTitle();
                    return ToolResult.text("At the title screen.");
                }));

        tools.add(Tool.builder("run_command")
                .title("Run command")
                .description("Run a command as the player (no leading slash needed) and return the chat feedback "
                        + "it produced. Needs cheats, like any player.")
                .destructive()
                .availableIn(Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object().required("command", Schema.string("e.g. setblock ~2 ~ ~ minecraft:chest")))
                .handler(WorldTools::runCommand));
    }

    private static ToolResult createWorld(Args args, ToolEnv env) {
        String mode = args.string("game_mode", "creative").toLowerCase(Locale.ROOT);
        if (!Set.of("creative", "survival", "adventure", "spectator").contains(mode)) {
            throw ToolException.invalid("game_mode is creative, survival, adventure or spectator");
        }
        if (env.client(mc -> mc.level != null || mc.getConnection() != null)) {
            env.context().returnToTitle();
        }
        ClientWorld world = env.context().worldBuilder()
                .levelNamePrefix(WORLD_PREFIX)
                .gameMode(mode)
                .keepInventory(args.bool("keep_inventory", true))
                .stopTime(args.bool("stop_time", true))
                .clearWeather(args.bool("clear_weather", true))
                .create();
        JsonObject out = env.client(mc -> {
            JsonObject json = new JsonObject();
            json.addProperty("name", mc.getSingleplayerServer().getWorldData().getLevelName());
            json.add("pos", Json.doubles(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
            json.addProperty("facing", mc.player.getDirection().getSerializedName());
            json.addProperty("game_mode", mode);
            return json;
        });
        BlockPos pos = world.playerBlockPos();
        return ToolResult.structured("World \"" + out.get("name").getAsString() + "\" loaded. Player at "
                + pos.getX() + " " + pos.getY() + " " + pos.getZ() + ", facing " + out.get("facing").getAsString() + ".", out);
    }

    private static ToolResult connectServer(Args args, ToolEnv env) {
        String address = args.string("address").trim();
        ServerAddress parsed = ServerAddress.parseString(address);
        if (!env.allowRemoteServers() && !isLoopback(parsed.getHost())) {
            throw new ToolException("REMOTE_SERVER_REFUSED", false, "only loopback servers are allowed (" + address
                    + " is not); the build can set allowRemoteServers in allay { gametest { mcp { } } }");
        }
        if (env.client(mc -> mc.level != null || mc.getConnection() != null)) {
            env.context().returnToTitle();
        }
        env.context().connectToRemoteServer(address);
        return ToolResult.text("Connected to " + address + ".");
    }

    private static boolean isLoopback(String host) {
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress address : addresses) {
                if (!address.isLoopbackAddress()) {
                    return false;
                }
            }
            return addresses.length > 0;
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private static ToolResult runCommand(Args args, ToolEnv env) {
        String command = args.string("command").trim();
        if (command.startsWith("/")) {
            command = command.substring(1);
        }
        if (command.isEmpty()) {
            throw ToolException.invalid("command is empty");
        }
        ClientWorld world = env.requireWorld();
        Set<GuiMessage> before = chatSnapshot(env);
        world.runCommand(command);
        if (env.client(mc -> mc.getSingleplayerServer() != null)) {
            world.settle();
        } else {
            env.context().waitTicks(5);
        }
        List<GuiMessage> after = env.client(mc -> List.copyOf(chat(mc)));
        JsonArray feedback = new JsonArray();
        for (int i = after.size() - 1; i >= 0; i--) {
            GuiMessage message = after.get(i);
            if (!before.contains(message)) {
                feedback.add(Json.untrusted(message.content().getString()));
            }
        }
        JsonObject out = new JsonObject();
        out.addProperty("command", command);
        out.add("feedback", feedback);
        String summary = feedback.isEmpty()
                ? "Ran /" + command + "; no chat feedback."
                : "Ran /" + command + ": " + feedback.get(feedback.size() - 1).getAsJsonObject().get("text").getAsString();
        return ToolResult.structured(summary, out);
    }

    static Set<GuiMessage> chatSnapshot(ToolEnv env) {
        return env.client(mc -> {
            Set<GuiMessage> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            seen.addAll(chat(mc));
            return seen;
        });
    }

    static List<GuiMessage> chat(Minecraft mc) {
        return ((ChatComponentAccessor) mc.gui.hud.getChat()).trove$getAllMessages();
    }
}
