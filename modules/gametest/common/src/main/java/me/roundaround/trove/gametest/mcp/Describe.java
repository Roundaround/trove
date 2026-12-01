package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.locale.Language;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** JSON encoders for game objects; call from the thread that owns them (render or server). */
public final class Describe {
    private Describe() {
    }

    /** {@code {"id", "count", "name", "components"}}; custom names are flagged untrusted. */
    public static JsonObject item(ItemStack stack, HolderLookup.Provider registries) {
        JsonObject out = new JsonObject();
        if (stack.isEmpty()) {
            out.addProperty("id", "minecraft:air");
            return out;
        }
        out.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        out.addProperty("count", stack.getCount());
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            out.add("custom_name", Json.untrusted(stack.getHoverName().getString()));
        } else {
            out.addProperty("name", stack.getHoverName().getString());
        }
        DataComponentPatch patch = stack.getComponentsPatch();
        if (!patch.isEmpty() && registries != null) {
            DataComponentPatch.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), patch)
                    .result()
                    .ifPresent(components -> out.add("components", components));
        }
        return out;
    }

    /** A readable class name: {@code Button.Plain} for nested classes, the superclass for anonymous ones. */
    public static String typeName(Class<?> type) {
        if (type.isAnonymousClass()) {
            return typeName(type.getSuperclass());
        }
        Class<?> enclosing = type.getEnclosingClass();
        return enclosing == null ? type.getSimpleName() : typeName(enclosing) + "." + type.getSimpleName();
    }

    public static String blockState(BlockState state) {
        return BlockStateParser.serialize(state);
    }

    public static JsonObject entity(Entity entity, Vec3 origin) {
        JsonObject out = new JsonObject();
        out.addProperty("id", entity.getId());
        out.addProperty("type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
        if (entity.hasCustomName()) {
            out.add("custom_name", Json.untrusted(entity.getName().getString()));
        } else {
            out.addProperty("name", entity.getName().getString());
        }
        Vec3 pos = entity.position();
        out.add("pos", Json.doubles(pos.x, pos.y, pos.z));
        if (origin != null) {
            out.addProperty("distance", Math.round(pos.distanceTo(origin) * 100.0) / 100.0);
        }
        out.add("rotation", Json.doubles(entity.getYRot(), entity.getXRot()));
        if (entity instanceof LivingEntity living) {
            out.addProperty("health", living.getHealth());
            out.addProperty("max_health", living.getMaxHealth());
            if (living.isBaby()) {
                out.addProperty("baby", true);
            }
        }
        return out;
    }

    public static JsonArray effects(LivingEntity entity) {
        JsonArray out = new JsonArray();
        for (MobEffectInstance effect : entity.getActiveEffects()) {
            JsonObject line = new JsonObject();
            line.addProperty("id", effect.getEffect().unwrapKey().map(key -> key.identifier().toString()).orElse("?"));
            line.addProperty("amplifier", effect.getAmplifier());
            line.addProperty("seconds", effect.getDuration() / 20);
            out.add(line);
        }
        return out;
    }

    public static JsonArray pos(BlockPos pos) {
        return Json.ints(pos.getX(), pos.getY(), pos.getZ());
    }

    /** A label, plus its translation key and a flag when the key has no translation (a raw key on screen). */
    public static void label(JsonObject out, Component message) {
        out.addProperty("label", message.getString());
        if (message.getContents() instanceof TranslatableContents translatable) {
            out.addProperty("key", translatable.getKey());
            if (!Language.getInstance().has(translatable.getKey())) {
                out.addProperty("missing_translation", true);
            }
        }
    }

    public static JsonElement nullable(String value) {
        return value == null ? com.google.gson.JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(value);
    }
}
