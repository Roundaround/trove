package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import me.roundaround.trove.mixin.AbstractContainerScreenAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the strings and ids an agent sends into the objects the driver takes. Everything that reads a
 * screen or level runs on the render thread (callers pass the live {@link Minecraft}).
 */
public final class Selectors {
    private static final int DEFAULT_WIDGET_DEPTH = 8;

    private Selectors() {
    }

    /** {@code [x, y, z]}, or {@code {"rel": [dx, dy, dz]}} relative to the player's block position. */
    public static BlockPos blockPos(JsonElement value, ToolEnv env) {
        if (value == null) {
            throw ToolException.invalid("missing position");
        }
        if (value.isJsonArray()) {
            int[] xyz = triple(value.getAsJsonArray());
            return new BlockPos(xyz[0], xyz[1], xyz[2]);
        }
        if (value.isJsonObject() && value.getAsJsonObject().has("rel")) {
            int[] offset = triple(value.getAsJsonObject().getAsJsonArray("rel"));
            BlockPos origin = env.requireWorld().playerBlockPos();
            return origin.offset(offset[0], offset[1], offset[2]);
        }
        throw ToolException.invalid("a position is [x, y, z] or {\"rel\": [dx, dy, dz]}");
    }

    private static int[] triple(JsonArray array) {
        if (array == null || array.size() != 3) {
            throw ToolException.invalid("a position needs exactly three numbers");
        }
        return new int[] {
                (int) Math.floor(array.get(0).getAsDouble()),
                (int) Math.floor(array.get(1).getAsDouble()),
                (int) Math.floor(array.get(2).getAsDouble())};
    }

    /** The client-side entity with network id {@code id}; ids come from list_entities and player_state. */
    public static Entity entity(Minecraft mc, int id) {
        if (mc.level == null) {
            throw ToolException.notInWorld();
        }
        Entity entity = mc.level.getEntity(id);
        if (entity == null) {
            throw new ToolException("STALE_ENTITY", false, "no entity with id " + id + "; call list_entities again");
        }
        return entity;
    }

    /** A key mapping by its name, e.g. {@code key.inventory}, including mods' own mappings; null if none. */
    public static KeyMapping keyMapping(Minecraft mc, String name) {
        for (KeyMapping mapping : mc.options.keyMappings) {
            if (mapping.getName().equals(name)) {
                return mapping;
            }
        }
        return null;
    }

    /** Whether {@code screen} is of the class named {@code name} (simple or full name, superclasses included). */
    public static boolean screenMatches(Screen screen, String name) {
        if (screen == null) {
            return false;
        }
        for (Class<?> type = screen.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            if (type.getSimpleName().equals(name) || type.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Every visible widget on {@code screen}, depth-first through layouts, lists and panels — the order
     * describe_screen reports indices in.
     */
    public static List<AbstractWidget> widgets(Screen screen) {
        return widgets(screen, DEFAULT_WIDGET_DEPTH);
    }

    public static List<AbstractWidget> widgets(Screen screen, int depth) {
        List<AbstractWidget> out = new ArrayList<>();
        if (screen != null) {
            collect(screen.children(), out, depth);
        }
        return out;
    }

    private static void collect(List<? extends GuiEventListener> children, List<AbstractWidget> out, int depth) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget widget && widget.isVisible()) {
                out.add(widget);
            }
            if (depth > 0 && child instanceof ContainerEventHandler container) {
                collect(container.children(), out, depth - 1);
            }
        }
    }

    /**
     * Resolve a widget selector: {@code {"label": "Done"}}, {@code {"key": "gui.done"}}, {@code {"index": 3}},
     * or {@code {"type": "CycleButton", "nth": 1}}.
     */
    public static AbstractWidget widget(Screen screen, JsonObject selector) {
        if (screen == null) {
            throw ToolException.noScreen();
        }
        List<AbstractWidget> all = widgets(screen);
        String where = " on " + screen.getClass().getSimpleName();
        if (selector.has("index")) {
            int index = selector.get("index").getAsInt();
            if (index < 0 || index >= all.size()) {
                throw new ToolException("NO_SUCH_WIDGET", false,
                        "no widget at index " + index + where + " (it has " + all.size() + "); call describe_screen again");
            }
            return all.get(index);
        }
        if (selector.has("label") || selector.has("key")) {
            String label = selector.has("label")
                    ? selector.get("label").getAsString()
                    : Component.translatable(selector.get("key").getAsString()).getString();
            for (AbstractWidget widget : all) {
                if (label.equals(widget.getMessage().getString())) {
                    return widget;
                }
            }
            throw new ToolException("NO_SUCH_WIDGET", false, "no widget labelled \"" + label + "\"" + where);
        }
        if (selector.has("type")) {
            String type = selector.get("type").getAsString();
            int nth = selector.has("nth") ? selector.get("nth").getAsInt() : 0;
            int seen = 0;
            for (AbstractWidget widget : all) {
                if (classMatches(widget.getClass(), type) && seen++ == nth) {
                    return widget;
                }
            }
            throw new ToolException("NO_SUCH_WIDGET", false, "no " + type + " number " + nth + where);
        }
        throw ToolException.invalid("a widget selector needs label, key, index, or type (with optional nth)");
    }

    private static boolean classMatches(Class<?> type, String name) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            if (current.getSimpleName().equals(name) || current.getName().equals(name)
                    || Describe.typeName(current).equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** The GUI-coordinate centre of menu slot {@code index} on the open container screen. */
    public static double[] slotCenter(Screen screen, int index) {
        if (!(screen instanceof AbstractContainerScreen<?> container)) {
            throw new ToolException("NO_CONTAINER", false, "no container screen is open");
        }
        List<Slot> slots = container.getMenu().slots;
        if (index < 0 || index >= slots.size()) {
            throw ToolException.invalid("slot " + index + " is out of range (the menu has " + slots.size() + ")");
        }
        Slot slot = slots.get(index);
        AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) (Object) container;
        return new double[] {accessor.trove$getLeftPos() + slot.x + 8, accessor.trove$getTopPos() + slot.y + 8};
    }

    /**
     * A point on the open screen: {@code {"x": …, "y": …}}, {@code {"slot": n}}, or any widget selector
     * (its centre).
     */
    public static double[] point(Screen screen, JsonObject at) {
        if (at.has("x") && at.has("y")) {
            return new double[] {at.get("x").getAsDouble(), at.get("y").getAsDouble()};
        }
        if (at.has("slot")) {
            return slotCenter(screen, at.get("slot").getAsInt());
        }
        AbstractWidget widget = widget(screen, at);
        return new double[] {widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0};
    }
}
