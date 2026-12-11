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
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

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
    private static final String EXPERIMENTAL_BACKUP_QUESTION = "selectWorld.backupQuestion.experimental";
    private static final String SKIP_BACKUP_BUTTON = "selectWorld.backupJoinSkipButton";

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

        tools.add(Tool.builder("open_world")
                .title("Open world")
                .description("Load an existing single-player save by its folder name and wait until the player is "
                        + "in. Without name, lists the saves. Reports whether the save allows commands, since "
                        + "run_command and most setup tools need them. Confirms the experimental-settings warning "
                        + "that create_world saves show; any other prompt (a version backup, missing data packs) "
                        + "ends the call at once, naming the screen, so click_widget can answer it.")
                .destructive()
                .budgetSeconds(180)
                .schema(Schema.object().prop("name", Schema.string("The save's folder name under saves/.")))
                .handler(WorldTools::openWorld));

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

    private static ToolResult openWorld(Args args, ToolEnv env) throws java.io.IOException {
        java.nio.file.Path saves = env.client(mc -> mc.gameDirectory.toPath().resolve("saves"));
        if (!args.has("name")) {
            JsonArray names = new JsonArray();
            if (java.nio.file.Files.isDirectory(saves)) {
                try (var stream = java.nio.file.Files.list(saves)) {
                    stream.filter(java.nio.file.Files::isDirectory)
                            .map(path -> path.getFileName().toString())
                            .sorted()
                            .forEach(names::add);
                }
            }
            JsonObject out = new JsonObject();
            out.add("saves", names);
            return ToolResult.structured(names.size() + " saves.", out);
        }
        String name = args.string("name");
        if (name.contains("/") || name.contains("\\") || name.contains("..")
                || !java.nio.file.Files.isDirectory(saves.resolve(name))) {
            throw new ToolException("NO_SUCH_WORLD", false, "no save folder named " + name + "; call open_world without name to list them");
        }
        if (env.client(mc -> mc.level != null || mc.getConnection() != null)) {
            env.context().returnToTitle();
        }
        env.client(mc -> {
            mc.createWorldOpenFlows().openWorld(name, () -> mc.setScreenAndShow(new TitleScreen()));
            return null;
        });
        boolean confirmed = false;
        while (true) {
            env.context().waitFor(mc -> isInWorld(mc) || awaitsInput(mc.gui.screen()), 20 * 150);
            Screen prompt = env.client(mc -> isInWorld(mc) ? null : mc.gui.screen());
            if (prompt == null) {
                break;
            }
            if (!confirmed && hasTitleKey(prompt, EXPERIMENTAL_BACKUP_QUESTION)) {
                confirmed = true;
                env.context().clickWidget(env.context()
                        .widgets(AbstractButton.class)
                        .stream()
                        .filter(button -> hasKey(button.getMessage(), SKIP_BACKUP_BUTTON))
                        .findFirst()
                        .orElseThrow(() -> new ToolException("ACTION_FAILED", false,
                                "the experimental-settings warning has no \"I Know What I'm Doing!\" button")));
                env.context().waitFor(mc -> mc.gui.screen() != prompt, 20 * 10);
                continue;
            }
            if (prompt instanceof TitleScreen) {
                throw new ToolException("WORLD_NOT_OPENED", false, "opening " + name
                        + " went back to the title screen; read_log may say why");
            }
            throw new ToolException("WORLD_NEEDS_INPUT", false, "opening " + name + " stopped at "
                    + prompt.getClass().getSimpleName() + " \"" + prompt.getTitle().getString()
                    + "\"; answer it with describe_screen and click_widget, then poll game_status");
        }
        JsonObject out = env.client(mc -> {
            JsonObject json = new JsonObject();
            json.addProperty("name", name);
            json.addProperty("commands_allowed", mc.getSingleplayerServer().getWorldData().isAllowCommands());
            json.add("pos", Json.doubles(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
            return json;
        });
        boolean cheats = out.get("commands_allowed").getAsBoolean();
        return ToolResult.structured("Opened \"" + name + "\"" + (cheats ? "." : "; commands are OFF in this save, so run_command "
                + "and the setup tools will fail."), out);
    }

    private static boolean isInWorld(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.getSingleplayerServer() != null
                && mc.getSingleplayerServer().isReady()
                && !mc.getSingleplayerServer().getPlayerList().getPlayers().isEmpty();
    }

    // Loading screens have no buttons; anything with one is waiting for the player.
    private static boolean awaitsInput(Screen screen) {
        return screen != null && screen.children()
                .stream()
                .anyMatch(child -> child instanceof AbstractButton button && button.active && button.isVisible());
    }

    private static boolean hasTitleKey(Screen screen, String key) {
        return screen instanceof BackupConfirmScreen && hasKey(screen.getTitle(), key);
    }

    private static boolean hasKey(Component text, String key) {
        return text.getContents() instanceof TranslatableContents contents && contents.getKey().equals(key);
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
