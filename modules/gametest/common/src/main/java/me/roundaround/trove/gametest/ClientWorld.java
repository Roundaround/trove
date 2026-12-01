package me.roundaround.trove.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import me.roundaround.trove.mixin.KeyMappingAccessor;
import me.roundaround.trove.network.TroveNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Consumer;

/**
 * The in-world driver returned by {@link TestWorldBuilder#create()}. Every
 * method runs from the test thread and marshals onto the render thread (or the
 * integrated-server thread for {@link #runOnServer}) internally, so tests read
 * top-to-bottom. Movement / look helpers manipulate the live player exactly the
 * way a human's keyboard + mouse would; world-setup helpers go through commands
 * (the dev world must allow cheats); stat assertions read the authoritative
 * server-side {@code StatsCounter}.
 */
public final class ClientWorld implements AutoCloseable {
    private static final int MINE_TIMEOUT_TICKS = 20 * 30;
    /** Default budget for {@link #waitUntilDamaged()} — room for a mob to path over and hit, or an elytra glide to reach a wall. */
    private static final int DAMAGE_TIMEOUT_TICKS = 20 * 15;
    /** Default budget for {@link #waitForAbsorption()} — room to finish a ~32-tick golden-apple eat and for the effect to land. */
    private static final int ABSORPTION_TIMEOUT_TICKS = 20 * 10;

    private final ClientTestContext context;

    ClientWorld(ClientTestContext context) {
        this.context = context;
    }

    public ClientTestContext context() {
        return context;
    }

    // ------------------------------------------------------------------
    // Looking — set rotation AND prev-rotation so the camera doesn't lerp
    // ------------------------------------------------------------------

    public void look(float yaw, float pitch) {
        context.runOnClient(mc -> {
            LocalPlayer player = requirePlayer(mc);
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.yRotO = yaw;
            player.xRotO = pitch;
            player.setYHeadRot(yaw);
        });
        context.waitTick();
    }

    public void lookDown() {
        look(currentYaw(), 90.0f);
    }

    public void lookUp() {
        look(currentYaw(), -90.0f);
    }

    public void lookHorizon() {
        look(currentYaw(), 0.0f);
    }

    /** Cardinal yaws: south=0, west=90, north=180, east=-90 (vanilla convention). */
    public void lookNorth() {
        look(180.0f, 0.0f);
    }

    public void lookSouth() {
        look(0.0f, 0.0f);
    }

    public void lookWest() {
        look(90.0f, 0.0f);
    }

    public void lookEast() {
        look(-90.0f, 0.0f);
    }

    /** Aim the crosshair at the centre of {@code target}. */
    public void lookAt(BlockPos target) {
        aimAt(Vec3.atCenterOf(target));
    }

    /** Aim the crosshair at {@code target}'s eye position. */
    public void lookAt(Entity target) {
        aimAt(target.getEyePosition());
    }

    private void aimAt(Vec3 target) {
        context.runOnClient(mc -> {
            LocalPlayer player = requirePlayer(mc);
            Vec3 eye = player.getEyePosition();
            double dx = target.x - eye.x;
            double dy = target.y - eye.y;
            double dz = target.z - eye.z;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            float pitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.yRotO = yaw;
            player.xRotO = pitch;
            player.setYHeadRot(yaw);
        });
        context.waitTick();
    }

    private float currentYaw() {
        return context.computeOnClient(mc -> requirePlayer(mc).getYRot());
    }

    // ------------------------------------------------------------------
    // Movement — drive vanilla key mappings, held across ticks
    // ------------------------------------------------------------------

    /** Hold {@code mapping} down for {@code ticks} client ticks, then release — even if interrupted. */
    public void holdKey(Function<Minecraft, KeyMapping> mapping, int ticks) {
        context.runOnClient(mc -> mapping.apply(mc).setDown(true));
        try {
            context.waitTicks(ticks);
        } finally {
            ClientTestContext.releaseEvenIfInterrupted(() -> {
                context.runOnClient(mc -> mapping.apply(mc).setDown(false));
                context.waitTick();
            });
        }
    }

    /** Tap {@code mapping} for a single tick (drives poll-based bindings, e.g. movement). */
    public void pressKey(Function<Minecraft, KeyMapping> mapping) {
        holdKey(mapping, 1);
    }

    /**
     * Register a single synthetic "click" on {@code mapping}'s bound key — the
     * primitive {@code Minecraft#handleKeybinds} consumes via {@code consumeClick()}.
     * Use this (not {@link #pressKey}) for click-based bindings like toggle
     * perspective, open inventory, swap hands, etc., whose handlers poll click
     * counts rather than the held state.
     */
    public void clickKey(Function<Minecraft, KeyMapping> mapping) {
        context.runOnClient(mc -> {
            KeyMapping km = mapping.apply(mc);
            InputConstants.Key key = ((KeyMappingAccessor) (Object) km).trove$getKey();
            if (key != null && !key.equals(InputConstants.UNKNOWN)) {
                KeyMapping.click(key);
            }
        });
        context.waitTicks(2);
    }

    public void moveForward(int ticks) {
        holdKey(mc -> mc.options.keyUp, ticks);
    }

    public void moveBackward(int ticks) {
        holdKey(mc -> mc.options.keyDown, ticks);
    }

    public void strafeLeft(int ticks) {
        holdKey(mc -> mc.options.keyLeft, ticks);
    }

    public void strafeRight(int ticks) {
        holdKey(mc -> mc.options.keyRight, ticks);
    }

    public void jump() {
        holdKey(mc -> mc.options.keyJump, 2);
    }

    public void sneak(int ticks) {
        holdKey(mc -> mc.options.keyShift, ticks);
    }

    /** Sprint forward for {@code ticks} (sprint + forward held together). */
    public void sprintForward(int ticks) {
        context.runOnClient(mc -> {
            mc.options.keySprint.setDown(true);
            mc.options.keyUp.setDown(true);
        });
        try {
            context.waitTicks(ticks);
        } finally {
            ClientTestContext.releaseEvenIfInterrupted(() -> {
                context.runOnClient(mc -> {
                    mc.options.keySprint.setDown(false);
                    mc.options.keyUp.setDown(false);
                });
                context.waitTick();
            });
        }
    }

    /**
     * Coast for {@code ticks} client ticks with <em>no</em> movement input held —
     * the player travels on its own physics. Use this, not {@link #moveForward},
     * when the player should move under existing momentum: an elytra glide keeps
     * carrying it forward (and downward, per the current look pitch), a fall keeps
     * falling. Releases every movement key first, so a key a prior helper left held
     * can't leak into the idle.
     */
    public void idle(int ticks) {
        context.runOnClient(mc -> {
            mc.options.keyUp.setDown(false);
            mc.options.keyDown.setDown(false);
            mc.options.keyLeft.setDown(false);
            mc.options.keyRight.setDown(false);
            mc.options.keyJump.setDown(false);
            mc.options.keySprint.setDown(false);
            mc.options.keyShift.setDown(false);
        });
        context.waitTicks(ticks);
    }

    // ------------------------------------------------------------------
    // Block / item interaction
    // ------------------------------------------------------------------

    /**
     * Look at {@code pos} and break the block there: an instant
     * {@code destroyBlock} in creative, else a progressive
     * {@code start/continueDestroyBlock} loop until the block becomes air or the
     * mine timeout elapses.
     */
    public void mineBlock(BlockPos pos) {
        lookAt(pos);
        boolean creative = context.computeOnClient(mc -> requirePlayer(mc).isCreative());
        if (creative) {
            context.runOnClient(mc -> mc.gameMode.destroyBlock(pos));
            context.waitFor(mc -> mc.level != null && mc.level.getBlockState(pos).isAir(), 20);
            return;
        }
        Direction face = lookedAtFace(pos);
        context.runOnClient(mc -> mc.gameMode.startDestroyBlock(pos, face));
        int waited = 0;
        while (waited++ < MINE_TIMEOUT_TICKS) {
            boolean broken = context.computeOnClient(mc -> {
                if (mc.level != null && mc.level.getBlockState(pos).isAir()) {
                    return true;
                }
                mc.gameMode.continueDestroyBlock(pos, face);
                return false;
            });
            if (broken) {
                context.runOnClient(mc -> mc.gameMode.stopDestroyBlock());
                return;
            }
            context.waitTick();
        }
        throw new GameTestAssertionException("mineBlock(" + pos.toShortString() + ") did not break in time");
    }

    /** Right-click (use) the held item against {@code pos}. */
    public void useItemOn(BlockPos pos) {
        lookAt(pos);
        context.waitTick();
        Direction face = lookedAtFace(pos);
        context.runOnClient(mc -> {
            LocalPlayer player = requirePlayer(mc);
            Vec3 hit = Vec3.atCenterOf(pos);
            BlockHitResult bhr = new BlockHitResult(hit, face, pos, false);
            mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, bhr);
        });
        context.waitTick();
    }

    /** Right-click (use) the held item in the air. */
    public void useItem() {
        context.runOnClient(mc -> mc.gameMode.useItem(requirePlayer(mc), InteractionHand.MAIN_HAND));
        context.waitTick();
    }

    /**
     * Use (right-click) the held item on {@code target} — drives the entity-interaction path
     * ({@code Entity#interact} → {@code Mob#mobInteract}), the same as right-clicking a mob with an
     * item (feeding, breeding, age-locking, …). The server validates interaction range (~6 blocks to
     * the entity's box), so the target need only be nearby — not in the crosshair, whose client-side
     * entity pick only reaches ~3 blocks. Pair with {@link #nearestEntity} to grab a spawned mob.
     */
    public void useItemOn(Entity target) {
        context.runOnClient(mc -> {
            LocalPlayer player = requirePlayer(mc);
            mc.gameMode.interact(player, target, new EntityHitResult(target), InteractionHand.MAIN_HAND);
        });
        context.waitTick();
    }

    /**
     * The nearest entity of {@code type} within {@code radius} blocks of the player (excluding the
     * player), or {@code null} if none. Useful to grab a freshly-spawned mob to {@link #useItemOn} or
     * {@link #attack} without relying on the crosshair.
     */
    public <E extends Entity> E nearestEntity(Class<E> type, double radius) {
        return context.computeOnClient(mc -> {
            LocalPlayer player = requirePlayer(mc);
            E best = null;
            double bestSq = radius * radius;
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity != player && type.isInstance(entity)) {
                    double distSq = entity.distanceToSqr(player);
                    if (distSq <= bestSq) {
                        bestSq = distSq;
                        best = type.cast(entity);
                    }
                }
            }
            return best;
        });
    }

    /**
     * Right-click the block at {@code pos} to open its menu, wait until the matching
     * {@link AbstractContainerScreen} is up, and return a {@link ClientMenu} driver
     * for it. The block must carry a menu (anvil, enchanting table, chest, …) and the
     * held item must not suppress the open (use an empty hand or a non-placeable item).
     */
    public ClientMenu openMenu(BlockPos pos, Class<? extends AbstractContainerScreen<?>> screenClass) {
        useItemOn(pos);
        context.waitForScreen(screenClass);
        return new ClientMenu(context);
    }

    /**
     * A {@link ClientMenu} handle over whatever container menu is currently open — e.g. the player
     * inventory after pressing the inventory key, or any screen not opened via {@link #openMenu}.
     */
    public ClientMenu menu() {
        return new ClientMenu(context);
    }

    /**
     * Right-click {@code target} to open its menu (horse / llama / villager / any entity-backed
     * container), wait until the matching {@link AbstractContainerScreen} is up, and return a
     * {@link ClientMenu} driver. Drives the same entity-interaction path as {@link #useItemOn(Entity)},
     * so the target need only be within interaction range — pair with {@link #nearestEntity} or a
     * {@link #summon} handle to grab it.
     */
    public ClientMenu openMenu(Entity target, Class<? extends AbstractContainerScreen<?>> screenClass) {
        useItemOn(target);
        context.waitForScreen(screenClass);
        return new ClientMenu(context);
    }

    /** Press the inventory key, wait for the {@link InventoryScreen}, and return a {@link ClientMenu} over it. */
    public ClientMenu openInventory() {
        clickKey(mc -> mc.options.keyInventory);
        context.waitForScreen(InventoryScreen.class);
        return new ClientMenu(context);
    }

    /** Attack {@code target} once (server-authoritative) and swing the main hand. */
    public void attack(Entity target) {
        context.runOnClient(mc -> {
            LocalPlayer player = requirePlayer(mc);
            mc.gameMode.attack(player, target);
            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        });
        context.waitTick();
    }

    /**
     * Attack whatever entity the crosshair is currently on — look at it first with
     * {@link #lookAt} or a {@code look*} helper. Returns {@code false} if nothing is
     * targeted (so a caller can re-aim and retry), {@code true} once a hit is dealt.
     */
    public boolean attackLookedAtEntity() {
        boolean hit = context.computeOnClient(mc -> {
            Entity target = mc.crosshairPickEntity;
            if (target == null) {
                return false;
            }
            LocalPlayer player = requirePlayer(mc);
            mc.gameMode.attack(player, target);
            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            return true;
        });
        context.waitTick();
        return hit;
    }

    // ------------------------------------------------------------------
    // Block reads
    // ------------------------------------------------------------------

    /**
     * The block state at {@code pos}, read from the client level (server-synced).
     * Gives both the block and its state properties — poll a property to wait for a
     * block to reach a state, or assert a placement / mine took effect.
     */
    public BlockState getBlockState(BlockPos pos) {
        return context.computeOnClient(mc -> {
            if (mc.level == null) {
                throw new GameTestAssertionException("no client level");
            }
            return mc.level.getBlockState(pos);
        });
    }

    /** The block at {@code pos} (client level). Shorthand for {@link #getBlockState(BlockPos)}{@code .getBlock()}. */
    public Block getBlock(BlockPos pos) {
        return getBlockState(pos).getBlock();
    }

    // ------------------------------------------------------------------
    // Elytra
    // ------------------------------------------------------------------

    /**
     * Equip an elytra, get airborne, and start gliding. Fails if the player is
     * not gliding shortly after. Useful for crash/impact stats.
     */
    public void startGliding() {
        runCommand("item replace entity @s armor.chest with minecraft:elytra");
        runCommand("tp @s ~ ~40 ~");
        // Wait until clear of the ground and descending.
        context.waitFor(mc -> {
            LocalPlayer p = requirePlayer(mc);
            return !p.onGround() && p.getDeltaMovement().y < 0;
        }, 20 * 10);
        // A jump-key tap mid-air triggers LocalPlayer's start-fall-flying path.
        pressKey(mc -> mc.options.keyJump);
        context.waitFor(this::isGlidingNow, 20 * 5);
    }

    public boolean isGliding() {
        return context.computeOnClient(this::isGlidingNow);
    }

    private boolean isGlidingNow(Minecraft mc) {
        return mc.player != null && mc.player.isFallFlying();
    }

    // ------------------------------------------------------------------
    // Commands / world setup (dev world must allow cheats)
    // ------------------------------------------------------------------

    /** Send a server command (no leading slash) as the player. */
    public void runCommand(String command) {
        context.runOnClient(mc -> {
            if (mc.getConnection() == null) {
                throw new GameTestAssertionException("no server connection for command: " + command);
            }
            mc.getConnection().sendCommand(command);
        });
        context.waitTick();
    }

    public void give(String itemId, int count) {
        runCommand("give @s " + itemId + " " + count);
    }

    public void give(String itemId) {
        give(itemId, 1);
    }

    public void setBlock(BlockPos pos, String blockId) {
        runCommand("setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + blockId);
    }

    public void teleport(double x, double y, double z) {
        runCommand("tp @s " + x + " " + y + " " + z);
        context.waitTicks(2);
    }

    public void setGameMode(String mode) {
        runCommand("gamemode " + mode);
    }

    public void effect(String effectId, int seconds, int amplifier) {
        runCommand("effect give @s " + effectId + " " + seconds + " " + amplifier);
    }

    /** Summon {@code entityId} centred on {@code pos} (x/z centred, feet at the block's Y). */
    public void summon(String entityId, BlockPos pos) {
        runCommand("summon " + entityId + " " + (pos.getX() + 0.5) + " " + pos.getY() + " " + (pos.getZ() + 0.5));
    }

    /** Summon {@code entityId} centred on {@code pos} with SNBT {@code nbt} (e.g. "{NoAI:1b}"). */
    public void summon(String entityId, BlockPos pos, String nbt) {
        runCommand("summon " + entityId + " " + (pos.getX() + 0.5) + " " + pos.getY() + " " + (pos.getZ() + 0.5) + " " + nbt);
    }

    /** Replace the player's main-hand item with one {@code itemId}. */
    public void setMainHandItem(String itemId) { setEquipment(EquipmentSlot.MAINHAND, itemId); }

    /** Replace the player's main-hand item with {@code count} of {@code itemId}. */
    public void setMainHandItem(String itemId, int count) { setEquipment(EquipmentSlot.MAINHAND, itemId, count); }

    /** Replace the player's off-hand item with one {@code itemId}. */
    public void setOffHandItem(String itemId) { setEquipment(EquipmentSlot.OFFHAND, itemId); }

    /** Replace the player's off-hand item with {@code count} of {@code itemId}. */
    public void setOffHandItem(String itemId, int count) { setEquipment(EquipmentSlot.OFFHAND, itemId, count); }

    /** Replace the item in {@code slot} (a hand or an armor slot) with one {@code itemId}. */
    public void setEquipment(EquipmentSlot slot, String itemId) {
        runCommand("item replace entity @s " + slotPath(slot) + " with " + itemId);
    }

    /** Replace the item in {@code slot} (a hand or an armor slot) with {@code count} of {@code itemId}. */
    public void setEquipment(EquipmentSlot slot, String itemId, int count) {
        runCommand("item replace entity @s " + slotPath(slot) + " with " + itemId + " " + count);
    }

    /** Fill the inclusive region from {@code from} to {@code to} with {@code blockId}. */
    public void fill(BlockPos from, BlockPos to, String blockId) {
        runCommand("fill " + from.getX() + " " + from.getY() + " " + from.getZ() + " "
                + to.getX() + " " + to.getY() + " " + to.getZ() + " " + blockId);
    }

    /** Summon {@code type} centred on {@code pos} and return the spawned entity once it syncs to the client. */
    public <E extends Entity> E summon(EntityType<E> type, BlockPos pos) {
        summon(idOf(type), pos);
        return requireSpawned(type, pos);
    }

    /** Summon {@code type} centred on {@code pos} with SNBT {@code nbt} (e.g. "{NoAI:1b}"), returning the spawned entity. */
    public <E extends Entity> E summon(EntityType<E> type, BlockPos pos, String nbt) {
        summon(idOf(type), pos, nbt);
        return requireSpawned(type, pos);
    }

    /** Replace the player's main-hand item with one {@code item}. */
    public void setMainHandItem(Item item) { setMainHandItem(idOf(item)); }

    /** Replace the player's main-hand item with {@code count} of {@code item}. */
    public void setMainHandItem(Item item, int count) { setMainHandItem(idOf(item), count); }

    /**
     * Replace the player's main-hand item with {@code stack} — set directly (as a copy) on the
     * authoritative server player, so component-laden stacks (damage, enchantments, …) need no
     * command-string encoding. Build the stack server-side (e.g. inside {@link #computeOnServerPlayer})
     * when it carries dynamic-registry data such as enchantments, so the holders resolve correctly.
     */
    public void setMainHandItem(ItemStack stack) {
        runOnServerPlayer(player -> player.setItemInHand(InteractionHand.MAIN_HAND, stack.copy()));
    }

    // ------------------------------------------------------------------
    // Inventory / container by slot index (authoritative server side)
    // ------------------------------------------------------------------

    /**
     * Set player main-inventory slot {@code slot} (0–8 hotbar, 9–35 grid) to {@code stack} — set
     * directly (as a copy) on the authoritative server player, so component-laden stacks ride along
     * (matching {@link #setMainHandItem(ItemStack)}). Use this to seed a precise layout that
     * {@link #give} (append-only) and {@link #setEquipment} (hands/armor only) can't express.
     */
    public void setInventoryItem(int slot, ItemStack stack) {
        runOnServerPlayer(player -> player.getInventory().setItem(slot, stack.copy()));
    }

    /** A copy of the stack in player main-inventory slot {@code slot} (0–35). */
    public ItemStack getInventoryItem(int slot) {
        return computeOnServerPlayer(player -> player.getInventory().getItem(slot).copy());
    }

    /** A copy of player main-inventory slots 0–35, in order — a snapshot to diff or assert over. */
    public List<ItemStack> inventorySnapshot() {
        return computeOnServerPlayer(player -> {
            List<ItemStack> out = new ArrayList<>(36);
            for (int i = 0; i < 36; i++) {
                out.add(player.getInventory().getItem(i).copy());
            }
            return out;
        });
    }

    /** Set slot {@code slot} of the container block-entity at {@code pos} to {@code stack} (a copy). */
    public void setContainerItem(BlockPos pos, int slot, ItemStack stack) {
        runOnServer(server -> {
            Container container = containerAt(server, pos);
            container.setItem(slot, stack.copy());
            container.setChanged();
        });
    }

    /** A copy of every slot of the container block-entity at {@code pos}, in order. */
    public List<ItemStack> containerSnapshot(BlockPos pos) {
        Object[] box = new Object[1];
        runOnServer(server -> {
            Container container = containerAt(server, pos);
            List<ItemStack> out = new ArrayList<>(container.getContainerSize());
            for (int i = 0; i < container.getContainerSize(); i++) {
                out.add(container.getItem(i).copy());
            }
            box[0] = out;
        });
        @SuppressWarnings("unchecked")
        List<ItemStack> result = (List<ItemStack>) box[0];
        return result;
    }

    private static Container containerAt(MinecraftServer server, BlockPos pos) {
        ServerPlayer player = firstPlayer(server);
        BlockEntity blockEntity = player.level().getBlockEntity(pos);
        if (!(blockEntity instanceof Container container)) {
            throw new GameTestAssertionException("no container block-entity at " + pos.toShortString()
                    + " (found " + (blockEntity == null ? "nothing" : blockEntity.getClass().getSimpleName()) + ")");
        }
        return container;
    }

    /** Set ender-chest slot {@code slot} (0–26) to {@code stack} (a copy) on the authoritative server player. */
    public void setEnderChestItem(int slot, ItemStack stack) {
        runOnServerPlayer(player -> player.getEnderChestInventory().setItem(slot, stack.copy()));
    }

    /** A copy of the stack in ender-chest slot {@code slot} (0–26). */
    public ItemStack getEnderChestItem(int slot) {
        return computeOnServerPlayer(player -> player.getEnderChestInventory().getItem(slot).copy());
    }

    /** A copy of all ender-chest slots, in order — a snapshot to diff or assert over. */
    public List<ItemStack> enderChestSnapshot() {
        return computeOnServerPlayer(player -> {
            Container enderChest = player.getEnderChestInventory();
            List<ItemStack> out = new ArrayList<>(enderChest.getContainerSize());
            for (int i = 0; i < enderChest.getContainerSize(); i++) {
                out.add(enderChest.getItem(i).copy());
            }
            return out;
        });
    }

    /** Replace the player's off-hand item with one {@code item}. */
    public void setOffHandItem(Item item) { setOffHandItem(idOf(item)); }

    /** Replace the player's off-hand item with {@code count} of {@code item}. */
    public void setOffHandItem(Item item, int count) { setOffHandItem(idOf(item), count); }

    /** Replace the item in {@code slot} (a hand or an armor slot) with one {@code item}. */
    public void setEquipment(EquipmentSlot slot, Item item) { setEquipment(slot, idOf(item)); }

    /** Replace the item in {@code slot} (a hand or an armor slot) with {@code count} of {@code item}. */
    public void setEquipment(EquipmentSlot slot, Item item, int count) { setEquipment(slot, idOf(item), count); }

    /** Fill the inclusive region from {@code from} to {@code to} with {@code block}. */
    public void fill(BlockPos from, BlockPos to, Block block) { fill(from, to, idOf(block)); }

    /** Give the player one {@code item}. */
    public void give(Item item) { give(idOf(item)); }

    /** Give the player {@code count} of {@code item}. */
    public void give(Item item, int count) { give(idOf(item), count); }

    /** Set the block at {@code pos} to {@code block}. */
    public void setBlock(BlockPos pos, Block block) { setBlock(pos, idOf(block)); }

    /** Set the block at {@code pos} to {@code state} — a block with specific state properties. */
    public void setBlock(BlockPos pos, BlockState state) { setBlock(pos, idOf(state)); }

    /** Fill the inclusive region from {@code from} to {@code to} with {@code state}. */
    public void fill(BlockPos from, BlockPos to, BlockState state) { fill(from, to, idOf(state)); }

    // ------------------------------------------------------------------
    // Server-thread access + stat assertions (authoritative server side)
    // ------------------------------------------------------------------

    /** Run {@code action} on the integrated-server thread and block until it completes. */
    public void runOnServer(Consumer<MinecraftServer> action) {
        MinecraftServer server = context.computeOnClient(Minecraft::getSingleplayerServer);
        if (server == null) {
            throw new GameTestAssertionException("no integrated server (single-player world not loaded)");
        }
        CompletableFuture<Void> future = new CompletableFuture<>();
        server.execute(() -> {
            try {
                action.accept(server);
                future.complete(null);
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            future.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new GameTestAssertionException("runOnServer failed: " + cause, cause);
        }
    }

    /** Run {@code action} against the authoritative first server player, on the server thread. */
    public void runOnServerPlayer(Consumer<ServerPlayer> action) {
        runOnServer(server -> action.accept(firstPlayer(server)));
    }

    /** Compute a value from the authoritative first server player, on the server thread. */
    public <T> T computeOnServerPlayer(Function<ServerPlayer, T> fn) {
        Object[] box = new Object[1];
        runOnServer(server -> box[0] = fn.apply(firstPlayer(server)));
        @SuppressWarnings("unchecked")
        T result = (T) box[0];
        return result;
    }

    /**
     * Block until a client-driven action has round-tripped to the server and back: wait for the
     * integrated server to advance two full ticks (the first handles a just-sent C2S packet, the
     * second packs any resulting state change into the S2C sync), then one client tick to apply
     * that sync. Replaces the blind {@code waitTicks(3)} every custom-C2S test hand-tunes with a
     * deterministic barrier.
     */
    public void settle() {
        MinecraftServer server = context.computeOnClient(Minecraft::getSingleplayerServer);
        if (server == null) {
            // No integrated server in play; fall back to a fixed budget.
            context.waitTicks(3);
            return;
        }
        int start = serverTick(server);
        int waited = 0;
        while (serverTick(server) - start < 2) {
            if (waited++ > 60) {
                throw new GameTestAssertionException("settle: integrated server did not advance");
            }
            context.waitTick();
        }
        context.waitTick();
    }

    /** Send {@code payload} to the server via Trove networking, then {@link #settle()} for the round-trip. */
    public void send(CustomPacketPayload payload) {
        context.runOnClient(mc -> TroveNetworking.sendToServer(payload));
        settle();
    }

    private int serverTick(MinecraftServer server) {
        int[] box = new int[1];
        runOnServer(s -> box[0] = s.getTickCount());
        return box[0];
    }

    /** The current value of {@code stat} on the authoritative server-side player. */
    public int getStat(Stat<?> stat) {
        int[] box = new int[1];
        runOnServer(server -> {
            ServerPlayer player = firstPlayer(server);
            box[0] = player.getStats().getValue(stat);
        });
        return box[0];
    }

    public void assertStat(Stat<?> stat, int expected) {
        int actual = getStat(stat);
        if (actual != expected) {
            throw new GameTestAssertionException(
                    "stat " + stat.getValue() + " expected " + expected + " but was " + actual);
        }
    }

    public void assertStatAtLeast(Stat<?> stat, int min) {
        int actual = getStat(stat);
        if (actual < min) {
            throw new GameTestAssertionException(
                    "stat " + stat.getValue() + " expected >= " + min + " but was " + actual);
        }
    }

    /** Snapshot {@code stat}, run {@code action}, and assert the value rose by at least {@code delta}. */
    public void assertStatIncreasesBy(Stat<?> stat, int delta, Runnable action) {
        int before = getStat(stat);
        action.run();
        int after = getStat(stat);
        if (after - before < delta) {
            throw new GameTestAssertionException(
                    "stat " + stat.getValue() + " expected to increase by >= " + delta
                            + " but went " + before + " -> " + after);
        }
    }

    public BlockPos playerBlockPos() {
        return context.computeOnClient(mc -> requirePlayer(mc).blockPosition());
    }

    // ------------------------------------------------------------------
    // Player vitals + effects — mutate the authoritative ServerPlayer so
    // natural-damage and effect-driven stats can be set up deterministically.
    // Setters run on the server thread; doing them client-side would be
    // overwritten on the next server tick.
    // ------------------------------------------------------------------

    /** Set the player's health (vanilla clamps to max health). Drop to ~1 to make the next natural hit lethal. */
    public void setHealth(float health) {
        runOnServerPlayer(player -> player.setHealth(health));
    }

    public float getHealth() {
        return computeOnServerPlayer(ServerPlayer::getHealth);
    }

    /**
     * Block until the player takes damage — their health drops below what it was
     * when this was called — or {@code timeoutTicks} elapse (then fail). Use this
     * in place of a blind {@code waitTicks} after staging a hit whose timing isn't
     * fixed: a mob that has to path over and attack, an elytra glide carrying the
     * player into a wall. It returns the moment the blow lands (so a damage-driven
     * stat is ready to assert) and fails fast with a clear message if the hit never
     * comes. Baseline and poll both read the client (server-synced) player health,
     * so they come from the same source.
     *
     * @return the number of ticks waited before the damage landed
     */
    public int waitUntilDamaged(int timeoutTicks) {
        float baseline = context.computeOnClient(mc -> requirePlayer(mc).getHealth());
        return context.waitFor(mc -> mc.player != null && mc.player.getHealth() < baseline, timeoutTicks);
    }

    /** Block until the player takes damage, with a default timeout. See {@link #waitUntilDamaged(int)}. */
    public int waitUntilDamaged() {
        return waitUntilDamaged(DAMAGE_TIMEOUT_TICKS);
    }

    /**
     * The player's current absorption ("bonus") health — the extra hearts a golden
     * apple's Absorption effect stacks on top of the normal health bar. 0 when no
     * absorption is active.
     */
    public float getAbsorption() {
        return computeOnServerPlayer(ServerPlayer::getAbsorptionAmount);
    }

    /**
     * Block until the player has golden-apple bonus health — any absorption hearts on
     * top of the normal health bar — or {@code timeoutTicks} elapse (then fail). A
     * golden apple grants its Absorption effect a tick or two after the ~32-tick eat
     * animation finishes, so wait on the synced absorption amount instead of guessing a
     * fixed {@code waitTicks} after triggering the eat. Polls the client (server-synced)
     * player, so it reads the same value the HUD shows.
     *
     * @return the number of ticks waited before absorption appeared
     */
    public int waitForAbsorption(int timeoutTicks) {
        return context.waitFor(mc -> mc.player != null && mc.player.getAbsorptionAmount() > 0.0f, timeoutTicks);
    }

    /** Block until the player has any golden-apple bonus health, with a default timeout. See {@link #waitForAbsorption(int)}. */
    public int waitForAbsorption() {
        return waitForAbsorption(ABSORPTION_TIMEOUT_TICKS);
    }

    /** Set the food level (0–20); set to 0 to begin starving. */
    public void setFood(int food) {
        runOnServerPlayer(player -> player.getFoodData().setFoodLevel(food));
    }

    /** Set the hidden saturation reserve (vanilla never lets it exceed the food level). */
    public void setSaturation(float saturation) {
        runOnServerPlayer(player -> player.getFoodData().setSaturation(saturation));
    }

    /**
     * Set the food (hunger) bar and its hidden saturation reserve together, in a
     * single server-thread hop. Saturation must be drained before the food bar
     * itself drops, so set both to stage a hunger scenario deterministically:
     * {@code setHunger(0, 0)} to begin starving on the next tick, or
     * {@code setHunger(20, 20)} for a full, well-fed bar. Vanilla keeps saturation
     * &le; food level, so pass {@code saturation <= food}.
     */
    public void setHunger(int food, float saturation) {
        runOnServerPlayer(player -> {
            FoodData foodData = player.getFoodData();
            foodData.setFoodLevel(food);
            foodData.setSaturation(saturation);
        });
    }

    public int getFood() {
        return computeOnServerPlayer(player -> player.getFoodData().getFoodLevel());
    }

    /** The player's current hidden saturation reserve. */
    public float getSaturation() {
        return computeOnServerPlayer(player -> player.getFoodData().getSaturationLevel());
    }

    /** Set remaining air (max 300); set to 0 to start drowning immediately. */
    public void setAir(int air) {
        runOnServerPlayer(player -> player.setAirSupply(air));
    }

    public int getAir() {
        return computeOnServerPlayer(ServerPlayer::getAirSupply);
    }

    /** Set accumulated freeze ticks; the player is fully frozen at 140. */
    public void setFrozenTicks(int ticks) {
        runOnServerPlayer(player -> player.setTicksFrozen(ticks));
    }

    public int getFrozenTicks() {
        return computeOnServerPlayer(ServerPlayer::getTicksFrozen);
    }

    /** Set remaining fire ticks (the player burns for this many ticks). */
    public void setOnFireTicks(int ticks) {
        runOnServerPlayer(player -> player.setRemainingFireTicks(ticks));
    }

    /**
     * Apply an <em>ambient</em> mob effect — the kind a beacon grants — to the server
     * player. Unlike the {@code /effect} command (which grants non-ambient effects),
     * this sets the ambient flag, so stats that key off
     * {@code MobEffectInstance#isAmbient()} (e.g. beacon time) fire without building a
     * beacon. {@code effectId} is a namespaced id, e.g. {@code "minecraft:regeneration"}.
     */
    public void ambientEffect(String effectId, int seconds, int amplifier) {
        runOnServerPlayer(player -> {
            Holder<MobEffect> effect = BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(effectId))
                    .orElseThrow(() -> new GameTestAssertionException("unknown mob effect: " + effectId));
            player.addEffect(new MobEffectInstance(effect, seconds * 20, amplifier, true, true));
        });
    }

    // ------------------------------------------------------------------
    // Dimension
    // ------------------------------------------------------------------

    /** The client player's current dimension (e.g. {@link Level#OVERWORLD}, {@link Level#NETHER}). */
    public ResourceKey<Level> dimension() {
        return context.computeOnClient(mc -> requirePlayer(mc).level().dimension());
    }

    /**
     * Block until the client player is in {@code key} — i.e. a portal teleport has
     * completed — or the timeout elapses (then fails). Build/enter the portal with the
     * command + interaction helpers first, then wait on the destination dimension.
     */
    public void waitForDimension(ResourceKey<Level> key, int timeout) {
        context.waitFor(mc -> mc.player != null && mc.player.level().dimension().equals(key), timeout);
    }

    @Override
    public void close() {
        // Disconnect back to the title screen so the next test starts clean.
        // returnToTitle halts the integrated server synchronously (blocks until it
        // has fully shut down), so a test that creates a second world after this
        // one closes starts from a provably clean slate rather than racing a
        // still-stopping server.
        context.returnToTitle();
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private Direction lookedAtFace(BlockPos fallback) {
        return context.computeOnClient(mc -> {
            if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
                return bhr.getDirection();
            }
            return Direction.UP;
        });
    }

    /** Map an {@link EquipmentSlot} to its {@code /item replace entity} slot string. */
    private static String slotPath(EquipmentSlot slot) {
        return switch (slot) {
            case MAINHAND -> "weapon.mainhand";
            case OFFHAND -> "weapon.offhand";
            case FEET -> "armor.feet";
            case LEGS -> "armor.legs";
            case CHEST -> "armor.chest";
            case HEAD -> "armor.head";
            case BODY -> "armor.body";
            case SADDLE -> "saddle";
            default -> "armor." + slot.getName();
        };
    }

    private static String idOf(EntityType<?> type) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
    }

    private static String idOf(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    private static String idOf(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    private static String idOf(BlockState state) {
        return BlockStateParser.serialize(state);
    }

    /**
     * Poll the client level until an entity of {@code type} appears near {@code pos} (the just-run
     * summon command syncs the new entity over the next tick or two), then return it. Fails if none
     * shows up within the budget.
     */
    private <E extends Entity> E requireSpawned(EntityType<E> type, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        int waited = 0;
        while (true) {
            E found = context.computeOnClient(mc -> {
                if (mc.level == null) {
                    return null;
                }
                E best = null;
                double bestSq = 4.0 * 4.0;
                for (Entity entity : mc.level.entitiesForRendering()) {
                    if (entity.getType() == type) {
                        double distSq = entity.distanceToSqr(center);
                        if (distSq <= bestSq) {
                            bestSq = distSq;
                            @SuppressWarnings("unchecked")
                            E typed = (E) entity;
                            best = typed;
                        }
                    }
                }
                return best;
            });
            if (found != null) {
                return found;
            }
            if (waited++ >= 40) {
                throw new GameTestAssertionException("summon: no " + idOf(type) + " appeared near " + pos.toShortString());
            }
            context.waitTick();
        }
    }

    private static ServerPlayer firstPlayer(MinecraftServer server) {
        if (server.getPlayerList().getPlayers().isEmpty()) {
            throw new GameTestAssertionException("no players on the integrated server");
        }
        return server.getPlayerList().getPlayers().get(0);
    }

    static LocalPlayer requirePlayer(Minecraft mc) {
        if (mc.player == null) {
            throw new GameTestAssertionException("no client player");
        }
        return mc.player;
    }
}
