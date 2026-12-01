package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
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
import me.roundaround.trove.network.TroveNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueOutput;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Read-only tools that look inside the game: saved data, registries, the mod's channels, and performance. */
public final class InspectTools {
    private static final int MAX_IDS = 500;
    private static final int MAX_RECIPES = 20;

    private InspectTools() {
    }

    public static void register(ToolRegistry tools) {
        tools.add(Tool.builder("inspect")
                .title("Inspect")
                .description("The integrated server's full saved data for an entity, a block (its state plus block-entity "
                        + "data), or an inventory slot, as JSON: what the client copy usually lacks, such as an age, a "
                        + "persistence flag or a sign's contents. Text inside may be player-written.")
                .readOnly()
                .availableIn(Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object()
                        .prop("entity_id", Schema.integer("An entity, from list_entities."))
                        .prop("block", Schema.position("A block."))
                        .prop("slot", Schema.integer("A player inventory slot, 0–40 (36–39 armor, 40 off hand).")))
                .handler(InspectTools::inspect));

        tools.add(Tool.builder("registry")
                .title("Registry")
                .description("Look up registered content. With registry alone: its ids, optionally only one namespace "
                        + "(e.g. your mod id). With id too: that entry's tags. With recipes_for: the ids and JSON of "
                        + "recipes that mention an item. Registries are named like item, block, entity_type, menu, "
                        + "sound_event, or fully, e.g. minecraft:enchantment.")
                .readOnly()
                .schema(Schema.object()
                        .prop("registry", Schema.string("Registry name."))
                        .prop("namespace", Schema.string("Only ids in this namespace."))
                        .prop("id", Schema.string("One entry, to list its tags."))
                        .prop("recipes_for", Schema.string("An item id; needs a single-player world.")))
                .handler(InspectTools::registry));

        tools.add(Tool.builder("network")
                .title("Network channels")
                .description("The mod's Trove network channels in each direction and, in a single-player world, whether "
                        + "the server can send each one to this client. Traffic itself arrives as payload events in "
                        + "poll_events.")
                .readOnly()
                .handler(InspectTools::network));

        tools.add(Tool.builder("perf")
                .title("Performance sample")
                .description("Sample frames per second, the integrated server's tick time and heap use over some ticks.")
                .readOnly()
                .budgetSeconds(40)
                .schema(Schema.object().prop("ticks", Schema.integer("How long to sample, 1–600. Default 40.")))
                .handler(InspectTools::perf));
    }

    private static ToolResult inspect(Args args, ToolEnv env) {
        env.requireIntegratedServer();
        JsonObject out;
        if (args.has("entity_id")) {
            int id = args.integer("entity_id");
            out = env.world().computeOnServerPlayer(player -> {
                Entity entity = null;
                for (ServerLevel level : player.level().getServer().getAllLevels()) {
                    entity = level.getEntity(id);
                    if (entity != null) {
                        break;
                    }
                }
                if (entity == null) {
                    throw new ToolException("STALE_ENTITY", false, "no entity with id " + id + " on the server");
                }
                TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
                entity.saveWithoutId(output);
                JsonObject json = Describe.entity(entity, player.position());
                json.add("data", nbtToJson(output.buildResult()));
                return json;
            });
        } else if (args.has("block")) {
            BlockPos pos = Selectors.blockPos(args.get("block"), env);
            out = env.world().computeOnServerPlayer(player -> {
                JsonObject json = new JsonObject();
                json.add("pos", Describe.pos(pos));
                if (!player.level().isLoaded(pos)) {
                    throw new ToolException("UNLOADED", false, pos.toShortString() + " is in an unloaded chunk");
                }
                json.addProperty("state", Describe.blockState(player.level().getBlockState(pos)));
                BlockEntity blockEntity = player.level().getBlockEntity(pos);
                if (blockEntity != null) {
                    json.addProperty("block_entity", BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType()).toString());
                    json.add("data", nbtToJson(blockEntity.saveWithFullMetadata(player.level().registryAccess())));
                }
                return json;
            });
        } else if (args.has("slot")) {
            int slot = args.integer("slot", 0, 0, 40);
            out = env.world().computeOnServerPlayer(player -> {
                ItemStack stack = player.getInventory().getItem(slot);
                JsonObject json = Describe.item(stack, player.level().registryAccess());
                json.addProperty("slot", slot);
                if (!stack.isEmpty()) {
                    ItemStack.CODEC.encodeStart(player.level().registryAccess().createSerializationContext(JsonOps.INSTANCE), stack)
                            .result()
                            .ifPresent(data -> json.add("data", data));
                }
                return json;
            });
        } else {
            throw ToolException.invalid("give entity_id, block or slot");
        }
        out.addProperty("untrusted", true);
        return ToolResult.structured("Inspected " + (out.has("type") ? out.get("type").getAsString()
                : out.has("state") ? out.get("state").getAsString() : out.get("id").getAsString()) + ".", out);
    }

    private static JsonElement nbtToJson(CompoundTag tag) {
        return NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, tag);
    }

    private static ToolResult registry(Args args, ToolEnv env) {
        if (args.has("recipes_for")) {
            return recipes(args.string("recipes_for"), env);
        }
        String name = args.string("registry");
        Identifier registryId = Identifier.parse(name.contains(":") ? name : "minecraft:" + name);
        String namespace = args.string("namespace", null);
        String id = args.string("id", null);
        JsonObject out = env.client(mc -> {
            RegistryAccess access = mc.level != null ? mc.level.registryAccess() : null;
            Registry<?> registry = access != null
                    ? access.lookup(ResourceKey.createRegistryKey(registryId)).orElse(null)
                    : BuiltInRegistries.REGISTRY.getValue(registryId);
            if (registry == null) {
                throw ToolException.invalid("no registry named " + registryId
                        + (access == null ? " among the built-in ones (data-driven registries need a world)" : ""));
            }
            return describeRegistry(registry, registryId, namespace, id);
        });
        String summary = out.has("tags")
                ? id + " has " + out.getAsJsonArray("tags").size() + " tags."
                : out.get("count").getAsInt() + " ids in " + registryId + (namespace == null ? "" : " under " + namespace) + ".";
        return ToolResult.structured(summary, out);
    }

    private static <T> JsonObject describeRegistry(Registry<T> registry, Identifier registryId, String namespace, String id) {
        JsonObject out = new JsonObject();
        out.addProperty("registry", registryId.toString());
        if (id != null) {
            Identifier entry = Identifier.parse(id);
            var holder = registry.get(entry).orElseThrow(() -> new ToolException("NOT_REGISTERED", false,
                    id + " is not registered in " + registryId));
            JsonArray tags = new JsonArray();
            holder.tags().map(tag -> tag.location().toString()).sorted().forEach(tags::add);
            out.addProperty("id", id);
            out.add("tags", tags);
            return out;
        }
        List<String> ids = new ArrayList<>();
        for (Identifier key : registry.keySet()) {
            if (namespace == null || key.getNamespace().equals(namespace)) {
                ids.add(key.toString());
            }
        }
        ids.sort(null);
        JsonArray list = new JsonArray();
        ids.stream().limit(MAX_IDS).forEach(list::add);
        out.addProperty("count", ids.size());
        out.add("ids", list);
        if (ids.size() > MAX_IDS) {
            out.addProperty("truncated", true);
        }
        return out;
    }

    private static ToolResult recipes(String itemId, ToolEnv env) {
        env.requireIntegratedServer();
        String needle = "\"" + (itemId.contains(":") ? itemId : "minecraft:" + itemId) + "\"";
        JsonObject out = env.world().computeOnServerPlayer(player -> {
            MinecraftServer server = player.level().getServer();
            var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            JsonArray matches = new JsonArray();
            int total = 0;
            for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
                JsonElement json = Recipe.DIRECT_CODEC.encodeStart(ops, holder.value()).result().orElse(null);
                if (json == null || !Json.GSON.toJson(json).contains(needle)) {
                    continue;
                }
                total++;
                if (matches.size() < MAX_RECIPES) {
                    JsonObject match = new JsonObject();
                    match.addProperty("id", holder.id().identifier().toString());
                    match.add("recipe", json);
                    matches.add(match);
                }
            }
            JsonObject json = new JsonObject();
            json.addProperty("item", needle.replace("\"", ""));
            json.addProperty("count", total);
            json.add("recipes", matches);
            return json;
        });
        return ToolResult.structured(out.get("count").getAsInt() + " recipes mention " + out.get("item").getAsString() + ".", out);
    }

    private static ToolResult network(Args args, ToolEnv env) {
        boolean integrated = env.client(mc -> mc.player != null && mc.getSingleplayerServer() != null);
        JsonArray c2s = new JsonArray();
        for (TroveNetworking.C2SRegistration<?> registration : TroveNetworking.c2sRegistrations()) {
            c2s.add(registration.type().id().toString());
        }
        JsonArray s2c = new JsonArray();
        List<TroveNetworking.S2CRegistration<?>> outbound = TroveNetworking.s2cRegistrations();
        if (integrated) {
            JsonArray described = env.world().computeOnServerPlayer(player -> {
                JsonArray out = new JsonArray();
                for (TroveNetworking.S2CRegistration<?> registration : outbound) {
                    JsonObject channel = new JsonObject();
                    channel.addProperty("type", registration.type().id().toString());
                    channel.addProperty("can_send", canSend(player, registration));
                    out.add(channel);
                }
                return out;
            });
            s2c = described;
        } else {
            for (TroveNetworking.S2CRegistration<?> registration : outbound) {
                s2c.add(registration.type().id().toString());
            }
        }
        JsonObject out = new JsonObject();
        out.add("client_to_server", c2s);
        out.add("server_to_client", s2c);
        return ToolResult.structured(c2s.size() + " client-to-server and " + s2c.size() + " server-to-client channels.", out);
    }

    private static boolean canSend(ServerPlayer player, TroveNetworking.S2CRegistration<?> registration) {
        try {
            return TroveNetworking.canSend(player, registration.type());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static ToolResult perf(Args args, ToolEnv env) {
        int ticks = args.integer("ticks", 40, 1, 600);
        int[] fps = new int[ticks];
        double[] mspt = new double[ticks];
        boolean server = env.client(mc -> mc.getSingleplayerServer() != null);
        Runtime runtime = Runtime.getRuntime();
        long heapBefore = runtime.totalMemory() - runtime.freeMemory();
        for (int i = 0; i < ticks; i++) {
            env.context().waitTick();
            double[] sample = env.client(mc -> new double[] {
                    mc.getFps(),
                    mc.getSingleplayerServer() == null ? -1 : mc.getSingleplayerServer().getAverageTickTimeNanos() / 1_000_000.0});
            fps[i] = (int) sample[0];
            mspt[i] = sample[1];
        }
        long heapAfter = runtime.totalMemory() - runtime.freeMemory();
        JsonObject out = new JsonObject();
        out.addProperty("ticks", ticks);
        out.add("fps", stats(java.util.Arrays.stream(fps).asDoubleStream().toArray()));
        if (server) {
            out.add("server_mspt", stats(mspt));
        }
        JsonObject heap = new JsonObject();
        heap.addProperty("used_mb", heapAfter / (1024 * 1024));
        heap.addProperty("change_mb", (heapAfter - heapBefore) / (1024 * 1024));
        heap.addProperty("max_mb", runtime.maxMemory() / (1024 * 1024));
        out.add("heap", heap);
        return ToolResult.structured(String.format(Locale.ROOT, "FPS avg %.0f (min %.0f)%s; heap %d MB.",
                out.getAsJsonObject("fps").get("avg").getAsDouble(), out.getAsJsonObject("fps").get("min").getAsDouble(),
                server ? String.format(Locale.ROOT, ", server tick %.2f ms", out.getAsJsonObject("server_mspt").get("avg").getAsDouble()) : "",
                heapAfter / (1024 * 1024)), out);
    }

    private static JsonObject stats(double[] values) {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        double sum = 0;
        for (double value : values) {
            min = Math.min(min, value);
            max = Math.max(max, value);
            sum += value;
        }
        JsonObject out = new JsonObject();
        out.addProperty("avg", Math.round(sum / values.length * 100.0) / 100.0);
        out.addProperty("min", Math.round(min * 100.0) / 100.0);
        out.addProperty("max", Math.round(max * 100.0) / 100.0);
        return out;
    }
}
