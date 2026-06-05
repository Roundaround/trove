package me.roundaround.trove.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import me.roundaround.trove.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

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
        context.runOnClient(mc -> {
            LocalPlayer player = requirePlayer(mc);
            Vec3 eye = player.getEyePosition();
            double dx = (target.getX() + 0.5) - eye.x;
            double dy = (target.getY() + 0.5) - eye.y;
            double dz = (target.getZ() + 0.5) - eye.z;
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

    /** Hold {@code mapping} down for {@code ticks} client ticks, then release. */
    public void holdKey(Function<Minecraft, KeyMapping> mapping, int ticks) {
        context.runOnClient(mc -> mapping.apply(mc).setDown(true));
        context.waitTicks(ticks);
        context.runOnClient(mc -> mapping.apply(mc).setDown(false));
        context.waitTick();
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
        context.waitTicks(ticks);
        context.runOnClient(mc -> {
            mc.options.keySprint.setDown(false);
            mc.options.keyUp.setDown(false);
        });
        context.waitTick();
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

    @Override
    public void close() {
        // Disconnect back to the title screen so the next test starts clean.
        context.runOnClient(mc -> {
            if (mc.level != null) {
                mc.level.disconnect(Component.literal("trove-gametest: end of test"));
            }
        });
        context.waitTicks(20);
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

    private static ServerPlayer firstPlayer(MinecraftServer server) {
        if (server.getPlayerList().getPlayers().isEmpty()) {
            throw new GameTestAssertionException("no players on the integrated server");
        }
        return server.getPlayerList().getPlayers().get(0);
    }

    private static LocalPlayer requirePlayer(Minecraft mc) {
        if (mc.player == null) {
            throw new GameTestAssertionException("no client player");
        }
        return mc.player;
    }
}
