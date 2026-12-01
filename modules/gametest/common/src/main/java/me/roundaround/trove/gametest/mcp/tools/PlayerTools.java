package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import me.roundaround.trove.gametest.ClientWorld;
import me.roundaround.trove.gametest.mcp.Args;
import me.roundaround.trove.gametest.mcp.Schema;
import me.roundaround.trove.gametest.mcp.Selectors;
import me.roundaround.trove.gametest.mcp.Tool;
import me.roundaround.trove.gametest.mcp.ToolEnv;
import me.roundaround.trove.gametest.mcp.ToolException;
import me.roundaround.trove.gametest.mcp.ToolRegistry;
import me.roundaround.trove.gametest.mcp.ToolResult;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Tools that act as the player: look, move, press keys, mine, use, attack, and set up vitals and gear. */
public final class PlayerTools {
    private PlayerTools() {
    }

    public static void register(ToolRegistry tools) {
        tools.add(Tool.builder("look")
                .title("Look")
                .description("Turn the player: to a yaw and pitch, at a block, at an entity, or to a direction "
                        + "(north, south, east, west, up, down, horizon). Yaw: south 0, west 90, north 180, east -90.")
                .availableIn(Tool.Availability.IN_WORLD)
                .schema(Schema.object()
                        .prop("yaw", Schema.number("Degrees."))
                        .prop("pitch", Schema.number("Degrees, -90 up to 90 down."))
                        .prop("at", Schema.position("A block to aim at."))
                        .prop("entity_id", Schema.integer("An entity to aim at."))
                        .prop("direction", Schema.enumOf("A fixed direction.",
                                "north", "south", "east", "west", "up", "down", "horizon")))
                .handler(PlayerTools::look));

        tools.add(Tool.builder("move")
                .title("Move")
                .description("Hold movement keys for a number of ticks (20 per second), then release them.")
                .availableIn(Tool.Availability.IN_WORLD)
                .schema(Schema.object()
                        .prop("direction", Schema.enumOf("Default forward; none just holds the modifiers.",
                                "forward", "backward", "left", "right", "none"))
                        .prop("ticks", Schema.integer("1–400. Default 10."))
                        .prop("sprint", Schema.bool("Hold sprint too."))
                        .prop("sneak", Schema.bool("Hold sneak too."))
                        .prop("jump", Schema.bool("Hold jump too.")))
                .budgetSeconds(40)
                .handler(PlayerTools::move));

        tools.add(Tool.builder("press_key")
                .title("Press key")
                .description("Press a key mapping by name (e.g. key.inventory, key.jump, or a mod's own mapping) "
                        + "or raw keys by name (key.keyboard.f3, key.mouse.right). keys presses several at once in "
                        + "order, e.g. [\"key.keyboard.f3\", \"key.keyboard.m\"] for F3+M. hold_ticks holds instead "
                        + "of tapping.")
                .schema(Schema.object()
                        .prop("key", Schema.string("A key mapping name or a raw key name."))
                        .prop("keys", Schema.arrayOf("Raw key names pressed together.", Schema.string("A raw key name.")))
                        .prop("hold_ticks", Schema.integer("Hold for this many ticks, 1–400.")))
                .budgetSeconds(40)
                .handler(PlayerTools::pressKey));

        tools.add(Tool.builder("mine_block")
                .title("Mine block")
                .description("Look at a block and break it: instantly in creative, progressively in survival.")
                .availableIn(Tool.Availability.IN_WORLD)
                .budgetSeconds(45)
                .schema(Schema.object().required("pos", Schema.position("The block.")))
                .handler((args, env) -> {
                    BlockPos pos = Selectors.blockPos(args.get("pos"), env);
                    env.requireWorld().mineBlock(pos);
                    return ToolResult.text("Mined " + pos.toShortString() + ".");
                }));

        tools.add(Tool.builder("use_item")
                .title("Use item")
                .description("Use (right-click) the held item: in the air, on a block, or on an entity.")
                .availableIn(Tool.Availability.IN_WORLD)
                .schema(Schema.object()
                        .prop("on", Schema.position("A block to use the item on."))
                        .prop("entity_id", Schema.integer("An entity to use the item on.")))
                .handler(PlayerTools::useItem));

        tools.add(Tool.builder("attack")
                .title("Attack")
                .description("Attack an entity by id, or whatever the crosshair is on.")
                .availableIn(Tool.Availability.IN_WORLD)
                .schema(Schema.object().prop("entity_id", Schema.integer("The entity; omit for the crosshair target.")))
                .handler(PlayerTools::attack));

        tools.add(Tool.builder("set_player")
                .title("Set player")
                .description("Set up the player on the integrated server: vitals, game mode, effects, equipment "
                        + "and items. Every field is optional.")
                .destructive()
                .availableIn(Tool.Availability.IN_WORLD, Tool.Availability.CONTAINER_OPEN)
                .schema(Schema.object()
                        .prop("health", Schema.number("Hit points; 20 is full."))
                        .prop("food", Schema.integer("0–20."))
                        .prop("saturation", Schema.number("At most the food level."))
                        .prop("air", Schema.integer("0–300."))
                        .prop("fire_ticks", Schema.integer("Ticks to burn."))
                        .prop("frozen_ticks", Schema.integer("140 is fully frozen."))
                        .prop("game_mode", Schema.enumOf("", "creative", "survival", "adventure", "spectator"))
                        .prop("clear_effects", Schema.bool("Remove every effect first."))
                        .prop("effects", Schema.arrayOf("Effects to add.", Schema.anyObject("{id, seconds, amplifier}")))
                        .prop("equipment", Schema.anyObject("Slot to item id, e.g. {\"mainhand\": \"minecraft:diamond_sword\"}; "
                                + "slots: mainhand, offhand, head, chest, legs, feet."))
                        .prop("give", Schema.arrayOf("Items to give.", Schema.anyObject("{id, count}"))))
                .handler(PlayerTools::setPlayer));
    }

    private static ToolResult look(Args args, ToolEnv env) {
        ClientWorld world = env.requireWorld();
        if (args.has("direction")) {
            switch (args.string("direction")) {
                case "north" -> world.lookNorth();
                case "south" -> world.lookSouth();
                case "east" -> world.lookEast();
                case "west" -> world.lookWest();
                case "up" -> world.lookUp();
                case "down" -> world.lookDown();
                case "horizon" -> world.lookHorizon();
                default -> throw ToolException.invalid("unknown direction");
            }
        } else if (args.has("at")) {
            world.lookAt(Selectors.blockPos(args.get("at"), env));
        } else if (args.has("entity_id")) {
            int id = args.integer("entity_id");
            Entity target = env.client(mc -> Selectors.entity(mc, id));
            world.lookAt(target);
        } else if (args.has("yaw") || args.has("pitch")) {
            float[] current = env.client(mc -> new float[] {mc.player.getYRot(), mc.player.getXRot()});
            world.look((float) args.number("yaw", current[0]), (float) args.number("pitch", current[1]));
        } else {
            throw ToolException.invalid("give yaw/pitch, at, entity_id or direction");
        }
        float[] now = env.client(mc -> new float[] {mc.player.getYRot(), mc.player.getXRot()});
        return ToolResult.text("Facing yaw " + Math.round(now[0]) + ", pitch " + Math.round(now[1]) + ".");
    }

    private static ToolResult move(Args args, ToolEnv env) {
        env.requireWorld();
        String direction = args.string("direction", "forward");
        int ticks = args.integer("ticks", 10, 1, 400);
        List<Function<Minecraft, KeyMapping>> held = new ArrayList<>();
        switch (direction) {
            case "forward" -> held.add(mc -> mc.options.keyUp);
            case "backward" -> held.add(mc -> mc.options.keyDown);
            case "left" -> held.add(mc -> mc.options.keyLeft);
            case "right" -> held.add(mc -> mc.options.keyRight);
            case "none" -> {
            }
            default -> throw ToolException.invalid("direction is forward, backward, left, right or none");
        }
        if (args.bool("sprint", false)) {
            held.add(mc -> mc.options.keySprint);
        }
        if (args.bool("sneak", false)) {
            held.add(mc -> mc.options.keyShift);
        }
        if (args.bool("jump", false)) {
            held.add(mc -> mc.options.keyJump);
        }
        double[] start = env.client(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ()});
        env.client(mc -> {
            held.forEach(mapping -> mapping.apply(mc).setDown(true));
            return null;
        });
        try {
            env.context().waitTicks(ticks);
        } finally {
            boolean interrupted = Thread.interrupted();
            try {
                env.client(mc -> {
                    held.forEach(mapping -> mapping.apply(mc).setDown(false));
                    return null;
                });
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        env.context().waitTick();
        double[] end = env.client(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ()});
        double distance = Math.sqrt(Math.pow(end[0] - start[0], 2) + Math.pow(end[1] - start[1], 2) + Math.pow(end[2] - start[2], 2));
        return ToolResult.text(String.format(Locale.ROOT, "Moved %.2f blocks; now at %.2f %.2f %.2f.",
                distance, end[0], end[1], end[2]));
    }

    private static ToolResult pressKey(Args args, ToolEnv env) {
        int holdTicks = args.integer("hold_ticks", 0, 0, 400);
        if (args.has("keys")) {
            List<String> keys = args.strings("keys");
            if (keys.isEmpty()) {
                throw ToolException.invalid("keys is empty");
            }
            String[] names = keys.toArray(String[]::new);
            if (holdTicks > 0) {
                env.context().holdKeys(holdTicks, names);
            } else {
                env.context().pressKeys(names);
            }
            return ToolResult.text("Pressed " + String.join(" + ", keys) + ".");
        }
        String name = args.string("key");
        boolean isMapping = env.client(mc -> Selectors.keyMapping(mc, name) != null);
        if (isMapping) {
            Function<Minecraft, KeyMapping> mapping = mc -> Selectors.keyMapping(mc, name);
            ClientWorld world = env.world();
            if (holdTicks > 0) {
                world.holdKey(mapping, holdTicks);
            } else {
                world.clickKey(mapping);
            }
            return ToolResult.text((holdTicks > 0 ? "Held " : "Pressed ") + name + ".");
        }
        if (name.startsWith("key.keyboard.") || name.startsWith("key.mouse.")) {
            try {
                InputConstants.getKey(name);
            } catch (RuntimeException e) {
                throw ToolException.invalid("unknown key " + name);
            }
            if (holdTicks > 0) {
                env.context().holdKeys(holdTicks, name);
            } else {
                env.context().pressKeys(name);
            }
            return ToolResult.text((holdTicks > 0 ? "Held " : "Pressed ") + name + ".");
        }
        throw ToolException.invalid("no key mapping named " + name
                + "; mapping names look like key.inventory, raw keys like key.keyboard.e");
    }

    private static ToolResult useItem(Args args, ToolEnv env) {
        ClientWorld world = env.requireWorld();
        if (args.has("entity_id")) {
            int id = args.integer("entity_id");
            Entity target = env.client(mc -> Selectors.entity(mc, id));
            world.useItemOn(target);
            return ToolResult.text("Used the held item on entity " + id + ".");
        }
        if (args.has("on")) {
            BlockPos pos = Selectors.blockPos(args.get("on"), env);
            world.useItemOn(pos);
            return ToolResult.text("Used the held item on " + pos.toShortString() + ".");
        }
        world.useItem();
        return ToolResult.text("Used the held item.");
    }

    private static ToolResult attack(Args args, ToolEnv env) {
        ClientWorld world = env.requireWorld();
        if (args.has("entity_id")) {
            int id = args.integer("entity_id");
            world.attack(env.client(mc -> Selectors.entity(mc, id)));
            return ToolResult.text("Attacked entity " + id + ".");
        }
        if (!world.attackLookedAtEntity()) {
            throw new ToolException("NO_TARGET", false, "the crosshair is not on an entity; look at one first");
        }
        return ToolResult.text("Attacked the entity under the crosshair.");
    }

    private static ToolResult setPlayer(Args args, ToolEnv env) {
        env.requireIntegratedServer();
        ClientWorld world = env.world();
        List<String> done = new ArrayList<>();
        if (args.has("game_mode")) {
            world.setGameMode(args.string("game_mode"));
            done.add("game mode");
        }
        if (args.has("health")) {
            world.setHealth((float) args.number("health"));
            done.add("health");
        }
        if (args.has("food") || args.has("saturation")) {
            int food = args.integer("food", world.getFood());
            world.setHunger(food, (float) args.number("saturation", Math.min(world.getSaturation(), food)));
            done.add("hunger");
        }
        if (args.has("air")) {
            world.setAir(args.integer("air"));
            done.add("air");
        }
        if (args.has("fire_ticks")) {
            world.setOnFireTicks(args.integer("fire_ticks"));
            done.add("fire");
        }
        if (args.has("frozen_ticks")) {
            world.setFrozenTicks(args.integer("frozen_ticks"));
            done.add("freezing");
        }
        if (args.bool("clear_effects", false)) {
            world.runCommand("effect clear @s");
            done.add("cleared effects");
        }
        JsonArray effects = args.array("effects");
        if (effects != null) {
            for (JsonElement element : effects) {
                Args effect = new Args(element.getAsJsonObject());
                world.effect(effect.string("id"), effect.integer("seconds", 30), effect.integer("amplifier", 0));
            }
            done.add(effects.size() + " effects");
        }
        JsonObject equipment = args.object("equipment");
        if (equipment != null) {
            for (String slotName : equipment.keySet()) {
                world.setEquipment(slot(slotName), equipment.get(slotName).getAsString());
            }
            done.add("equipment");
        }
        JsonArray give = args.array("give");
        if (give != null) {
            for (JsonElement element : give) {
                Args item = new Args(element.getAsJsonObject());
                world.give(item.string("id"), item.integer("count", 1));
            }
            done.add(give.size() + " items");
        }
        if (done.isEmpty()) {
            throw ToolException.invalid("nothing to set");
        }
        world.settle();
        return ToolResult.text("Set " + String.join(", ", done) + ".");
    }

    private static EquipmentSlot slot(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "mainhand" -> EquipmentSlot.MAINHAND;
            case "offhand" -> EquipmentSlot.OFFHAND;
            case "head" -> EquipmentSlot.HEAD;
            case "chest" -> EquipmentSlot.CHEST;
            case "legs" -> EquipmentSlot.LEGS;
            case "feet" -> EquipmentSlot.FEET;
            default -> throw ToolException.invalid("unknown equipment slot " + name);
        };
    }
}
