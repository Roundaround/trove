package me.roundaround.trove.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.event.ScreenTooltips;
import me.roundaround.trove.event.Subscription;
import me.roundaround.trove.gametest.screenshot.ScreenshotHarness;
import me.roundaround.trove.gametest.screenshot.ScreenshotSpec;
import me.roundaround.trove.mixin.ChatComponentAccessor;
import me.roundaround.trove.mixin.MouseHandlerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.FormattedCharSequence;
import me.roundaround.trove.mixin.KeyboardHandlerAccessor;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The driver handed to every {@link ClientGameTest}. Owns the test-thread ⇄
 * render-thread bridge and the screen/tick wait primitives; world-level actions
 * live on {@link ClientWorld}, obtained via {@link #worldBuilder()}.
 *
 * <p>Threading contract: the test body runs on a dedicated test thread. Every
 * method here either marshals work onto the render thread and blocks until it
 * finishes ({@link #runOnClient}, {@link #computeOnClient}) or blocks the test
 * thread until the client tick loop reaches a condition ({@link #waitTick},
 * {@link #waitFor}, {@link #waitForScreen}). Tick progress is observed through
 * Trove's {@link ClientLifecycle#onTick} dispatch, which trove-core fires on
 * every loader, so no per-loader hook is needed here.
 */
public final class ClientTestContext {
    /** Default per-action / per-wait budget, in ticks (20/s). Overridden by the launch timeout. */
    static final int DEFAULT_TIMEOUT_TICKS = 20 * 30;

    private final Object tickLock = new Object();
    private volatile int ticks;
    private final int timeoutTicks;
    private Subscription tickSubscription;
    private Subscription tooltipSubscription;
    private volatile List<FormattedCharSequence> queuedTooltip;
    private final List<Runnable> cleanups = new ArrayList<>();

    ClientTestContext(int timeoutSeconds) {
        this.timeoutTicks = Math.max(20, timeoutSeconds * 20);
    }

    /** Begin observing client ticks. Called by the runner before the first test. */
    void attach() {
        if (tickSubscription == null) {
            tickSubscription = ClientLifecycle.onTick(this::onClientTick);
        }
        if (tooltipSubscription == null) {
            tooltipSubscription = ScreenTooltips.onQueued((lines, x, y) -> queuedTooltip = lines);
        }
    }

    /** Stop observing client ticks. Called by the runner after the last test. */
    void detach() {
        if (tickSubscription != null) {
            tickSubscription.close();
            tickSubscription = null;
        }
        if (tooltipSubscription != null) {
            tooltipSubscription.close();
            tooltipSubscription = null;
        }
    }

    private void onClientTick() {
        synchronized (tickLock) {
            ticks++;
            tickLock.notifyAll();
        }
    }

    // ------------------------------------------------------------------
    // Render-thread marshaling
    // ------------------------------------------------------------------

    /** The live client. Safe to read identity off the test thread; do not touch game state directly — use {@link #runOnClient}. */
    public Minecraft minecraft() {
        return Minecraft.getInstance();
    }

    /** Run {@code action} on the render thread and block the test thread until it completes (or throws). */
    public void runOnClient(Consumer<Minecraft> action) {
        computeOnClient(mc -> {
            action.accept(mc);
            return null;
        });
    }

    /** Run {@code fn} on the render thread, returning its result to the test thread. */
    public <T> T computeOnClient(Function<Minecraft, T> fn) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            throw new GameTestAssertionException("Minecraft client is not running");
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        mc.execute(() -> {
            try {
                future.complete(fn.apply(mc));
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            // Generous ceiling so a frozen render thread fails the test instead of hanging forever.
            return future.get((timeoutTicks / 20) + 10, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new GameTestAssertionException("runOnClient timed out (render thread unresponsive)", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new GameTestAssertionException("runOnClient action threw: " + cause, cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GameTestAssertionException("interrupted waiting for render thread", e);
        }
    }

    // ------------------------------------------------------------------
    // Tick / condition waits
    // ------------------------------------------------------------------

    /** Block until one client tick elapses. */
    public void waitTick() {
        waitTicks(1);
    }

    /** Block until {@code count} client ticks elapse. */
    public void waitTicks(int count) {
        synchronized (tickLock) {
            int target = ticks + count;
            long deadline = System.nanoTime() + (long) (count + timeoutTicks) * 50_000_000L;
            while (ticks < target) {
                if (System.nanoTime() > deadline) {
                    throw new GameTestAssertionException("waitTicks(" + count + ") timed out");
                }
                try {
                    tickLock.wait(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new GameTestAssertionException("interrupted in waitTicks", e);
                }
            }
        }
    }

    /** Poll {@code predicate} once per tick until it is true or the default timeout elapses. Returns ticks waited. */
    public int waitFor(Predicate<Minecraft> predicate) {
        return waitFor(predicate, timeoutTicks);
    }

    /** Poll {@code predicate} once per tick until true or {@code timeout} ticks elapse. */
    public int waitFor(Predicate<Minecraft> predicate, int timeout) {
        int waited = 0;
        while (true) {
            if (computeOnClient(predicate::test)) {
                return waited;
            }
            if (waited >= timeout) {
                throw new GameTestAssertionException("waitFor condition not met within " + timeout + " ticks");
            }
            waitTick();
            waited++;
        }
    }

    /** Block until the open screen is an instance of {@code screenClass} (or the screen is cleared for {@code null}). */
    public void waitForScreen(Class<? extends Screen> screenClass) {
        waitFor(mc -> screenClass == null ? mc.gui.screen() == null : screenClass.isInstance(mc.gui.screen()));
    }

    // ------------------------------------------------------------------
    // Remote-server connection (two-process integration runs)
    // ------------------------------------------------------------------

    /**
     * Connect this test client to a remote dedicated server — the server half of a
     * two-process integration run — and block until it has fully joined (a level
     * and player exist). The address comes from {@code -Dtrove.gametest.serverAddress}
     * (Allay's {@code runIntegrationTests} sets it to {@code localhost:<port>}).
     *
     * <p>Drives the live client, so a live run needs a display — the maintainer
     * step, like every {@code @ClientGameTest}.
     */
    public void connectToRemoteServer() {
        String address = System.getProperty("trove.gametest.serverAddress");
        if (address == null || address.isBlank()) {
            throw new GameTestAssertionException("no -Dtrove.gametest.serverAddress set; the integration "
                    + "run must provide the dedicated server's host:port");
        }
        connectToRemoteServer(address);
    }

    /** Connect to {@code address} ({@code host:port}) and block until fully joined. */
    public void connectToRemoteServer(String address) {
        runOnClient(mc -> {
            ServerAddress parsed = ServerAddress.parseString(address);
            ServerData data = new ServerData("trove-gametest", address, ServerData.Type.OTHER);
            ConnectScreen.startConnecting(new TitleScreen(), mc, parsed, data, false, null);
        });
        waitFor(mc -> mc.level != null && mc.player != null, 20 * 60);
    }

    // ------------------------------------------------------------------
    // World lifecycle
    // ------------------------------------------------------------------

    /** Start building a throwaway single-player test world. */
    public TestWorldBuilder worldBuilder() {
        return new TestWorldBuilder(this);
    }

    /**
     * Tear down whatever world / server connection is currently up and return to
     * the title screen, <em>synchronously</em>. {@code Minecraft#disconnect}
     * halts the integrated server and blocks the render thread until it is fully
     * shut down (so the save files are closed and safe to delete), then nulls
     * {@code level} / {@code player} / {@code singleplayerServer} and shows the
     * given screen. Idempotent: when nothing is loaded it just ensures the title
     * screen is up.
     *
     * <p>This is the per-test reset that keeps a leaked or half-driven world from
     * poisoning the tests that follow — the runner calls it after every test, and
     * {@link ClientWorld#close()} delegates here so a test that creates a second
     * world after closing the first starts from a clean slate.
     */
    public void returnToTitle() {
        runOnClient(mc -> {
            if (mc.getConnection() != null || mc.getSingleplayerServer() != null || mc.level != null) {
                mc.disconnect(new TitleScreen(), false);
            } else if (!(mc.gui.screen() instanceof TitleScreen)) {
                mc.setScreenAndShow(new TitleScreen());
            }
        });
        // The disconnect above already blocked until the server shut down, so this
        // guard normally passes on the first poll; it just refuses to hand control
        // back until the baseline is provably clean.
        waitFor(mc -> mc.level == null
                && mc.player == null
                && mc.getSingleplayerServer() == null, 20 * 30);
    }

    /**
     * Register {@code restore} to run after the current test finishes — pass or fail. Use it to undo
     * state a test mutates outside the throwaway world (e.g. a config flag), so the restore isn't
     * lost on an assertion failure the way a trailing line would be. Restores run LIFO; a throwing
     * restore is logged and the rest still run. The runner drains these before the per-test
     * title-screen reset.
     */
    public void onCleanup(Runnable restore) {
        cleanups.add(restore);
    }

    /** Drain the registered {@link #onCleanup} restores (LIFO, best-effort). Called by the runner per test. */
    void runCleanups() {
        for (int i = cleanups.size() - 1; i >= 0; i--) {
            try {
                cleanups.get(i).run();
            } catch (RuntimeException e) {
                System.err.println("[trove-gametest] cleanup restore failed: " + e);
            }
        }
        cleanups.clear();
    }

    // ------------------------------------------------------------------
    // Screen / UI driving (works on any screen, in-world or menu)
    // ------------------------------------------------------------------

    /** The currently open screen, or null. */
    public Screen currentScreen() {
        return computeOnClient(mc -> mc.gui.screen());
    }

    /** Open the supplied screen. */
    public void setScreen(java.util.function.Supplier<Screen> screen) {
        runOnClient(mc -> mc.setScreenAndShow(screen.get()));
    }

    /**
     * Click the {@code index}-th interactable widget (in {@link Screen#children()}
     * order) on the open screen. Fails if there is no screen or the index is out
     * of range.
     */
    public void clickButton(int index) {
        runOnClient(mc -> {
            List<AbstractWidget> widgets = widgetsOf(mc.gui.screen());
            if (index < 0 || index >= widgets.size()) {
                throw new GameTestAssertionException(
                        "clickButton(" + index + "): screen has " + widgets.size() + " widgets");
            }
            pressWidget(widgets.get(index), 0);
        });
    }

    /**
     * Click the first interactable widget whose label (resolved
     * {@link AbstractWidget#getMessage()}) equals {@code label}. Fails if none
     * matches.
     */
    public void clickButton(String label) {
        runOnClient(mc -> {
            for (AbstractWidget widget : widgetsOf(mc.gui.screen())) {
                if (label.equals(widget.getMessage().getString())) {
                    pressWidget(widget, 0);
                    return;
                }
            }
            throw new GameTestAssertionException(
                    "clickButton(\"" + label + "\"): no widget with that label on " + screenName(mc.gui.screen()));
        });
    }

    /** Click the first widget whose label matches the resolved translation key {@code key}. */
    public void clickButtonByKey(String key) {
        clickButton(Component.translatable(key).getString());
    }

    /**
     * Every widget of {@code type} in the open screen's widget tree (recursive, so widgets nested
     * inside layouts / panels are found). Order is depth-first by {@link Screen#children()}. Lets a
     * test reach an icon-only button (empty {@code getMessage()}) that {@link #clickButton(String)}
     * can't, then filter to the one it wants.
     */
    public <T extends AbstractWidget> List<T> widgets(Class<T> type) {
        return computeOnClient(mc -> {
            List<T> out = new ArrayList<>();
            if (mc.gui.screen() != null) {
                collectWidgets(mc.gui.screen().children(), type, out);
            }
            return out;
        });
    }

    /** The single widget of {@code type} on the open screen; fails if there are zero or more than one. */
    public <T extends AbstractWidget> T widget(Class<T> type) {
        List<T> all = widgets(type);
        if (all.size() != 1) {
            throw new GameTestAssertionException(
                    "widget(" + type.getSimpleName() + "): expected exactly 1 but found " + all.size());
        }
        return all.get(0);
    }

    /** Click {@code widget} (no modifiers) — works on any reachable button, not just by label / index. */
    public void clickWidget(AbstractWidget widget) {
        clickWidget(widget, Set.of());
    }

    /**
     * Click {@code widget} with {@code modifiers} held — e.g. {@code Set.of(Modifier.CTRL)} for a
     * Ctrl+click. The modifiers ride on the synthetic click event, so a modifier-aware widget reads
     * them back via {@code input.hasControlDown()} etc.
     */
    public void clickWidget(AbstractWidget widget, Set<Modifier> modifiers) {
        int bits = Modifier.bits(modifiers);
        runOnClient(mc -> pressWidget(widget, bits));
    }

    /**
     * Every message the chat HUD has received this session, newest first — chat, system messages and
     * command feedback alike. The player's own sent commands are not in it. Cleared when the client
     * leaves a world.
     */
    public List<Component> chatMessages() {
        return computeOnClient(mc -> ((ChatComponentAccessor) mc.gui.hud.getChat()).trove$getAllMessages().stream()
                .map(GuiMessage::content)
                .toList());
    }

    /** Wait for a chat message whose plain text contains {@code text}, and return it. */
    public Component waitForChatMessage(String text) {
        Component[] found = new Component[1];
        try {
            waitFor(mc -> {
                found[0] = ((ChatComponentAccessor) mc.gui.hud.getChat()).trove$getAllMessages().stream()
                        .map(GuiMessage::content)
                        .filter(message -> message.getString().contains(text))
                        .findFirst()
                        .orElse(null);
                return found[0] != null;
            });
        } catch (GameTestAssertionException e) {
            throw new GameTestAssertionException("no chat message containing \"" + text + "\" arrived");
        }
        return found[0];
    }

    /** Assert the open screen is an instance of {@code screenClass}. */
    public void assertScreen(Class<? extends Screen> screenClass) {
        runOnClient(mc -> {
            if (!screenClass.isInstance(mc.gui.screen())) {
                throw new GameTestAssertionException(
                        "expected screen " + screenClass.getSimpleName() + " but was " + screenName(mc.gui.screen()));
            }
        });
    }

    /**
     * Snapshot some state, run {@code action}, snapshot again, and fail if it changed — the "do X,
     * assert nothing moved" no-op check. The supplier is read twice; pass something that returns a
     * value-comparable copy (e.g. {@link ClientWorld#getInventoryItem},
     * {@link ClientWorld#containerSnapshot}). {@link ItemStack} and {@code List<ItemStack>} compare
     * by value (item + count + components); anything else by {@link Objects#equals}.
     */
    public <T> void assertUnchanged(Supplier<T> snapshot, Runnable action) {
        T before = snapshot.get();
        action.run();
        T after = snapshot.get();
        if (!snapshotsEqual(before, after)) {
            throw new GameTestAssertionException("assertUnchanged: state changed (" + before + " -> " + after + ")");
        }
    }

    // ------------------------------------------------------------------
    // Pointer and raw keys — through MouseHandler / KeyboardHandler, the
    // same entry points real input takes. Coordinates are GUI-scaled.
    // ------------------------------------------------------------------

    /** Move the cursor to {@code (x, y)}, so hover states and tooltips show on the next frame. */
    public void moveMouse(double x, double y) {
        runOnClient(mc -> {
            placeCursor(mc, x, y);
            Screen screen = mc.gui.screen();
            if (screen != null) {
                screen.mouseMoved(x, y);
                screen.afterMouseMove();
            }
        });
        waitTicks(2);
    }

    /** Left-click at {@code (x, y)}. */
    public void clickAt(double x, double y) {
        clickAt(x, y, MouseButton.LEFT, Set.of());
    }

    /** Press and release {@code button} at {@code (x, y)} with {@code modifiers} held. */
    public void clickAt(double x, double y, MouseButton button, Set<Modifier> modifiers) {
        mouseDown(x, y, button, modifiers);
        mouseUp(x, y, button, modifiers);
    }

    public void mouseDown(double x, double y, MouseButton button, Set<Modifier> modifiers) {
        sendButton(x, y, button, Modifier.bits(modifiers), 1);
    }

    public void mouseUp(double x, double y, MouseButton button, Set<Modifier> modifiers) {
        sendButton(x, y, button, Modifier.bits(modifiers), 0);
    }

    /** Left-drag from {@code (fromX, fromY)} to {@code (toX, toY)} in eight steps, one per tick. */
    public void drag(double fromX, double fromY, double toX, double toY) {
        drag(fromX, fromY, toX, toY, MouseButton.LEFT, 8);
    }

    /**
     * Press {@code button} at the start, move to the end in {@code steps} ticks — each step a
     * {@code mouseMoved} plus {@code mouseDragged} on the open screen — then release. The button is
     * released even if the drag is interrupted.
     */
    public void drag(double fromX, double fromY, double toX, double toY, MouseButton button, int steps) {
        int count = Math.max(1, steps);
        mouseDown(fromX, fromY, button, Set.of());
        try {
            double lastX = fromX;
            double lastY = fromY;
            for (int i = 1; i <= count; i++) {
                double x = fromX + (toX - fromX) * i / count;
                double y = fromY + (toY - fromY) * i / count;
                double dx = x - lastX;
                double dy = y - lastY;
                runOnClient(mc -> {
                    placeCursor(mc, x, y);
                    Screen screen = mc.gui.screen();
                    if (screen != null) {
                        screen.mouseMoved(x, y);
                        screen.mouseDragged(new MouseButtonEvent(x, y, new MouseButtonInfo(button.code, 0)), dx, dy);
                        screen.afterMouseMove();
                    }
                });
                lastX = x;
                lastY = y;
                waitTick();
            }
        } finally {
            releaseEvenIfInterrupted(() -> mouseUp(toX, toY, button, Set.of()));
        }
    }

    /**
     * Turn the wheel {@code amount} notches (positive scrolls up) with the cursor at {@code (x, y)}. With
     * no screen open the wheel changes the selected hotbar slot, as in play.
     */
    public void scroll(double x, double y, double amount) {
        awaitNoOverlay();
        runOnClient(mc -> {
            placeCursor(mc, x, y);
            mouse(mc).trove$onScroll(mc.getWindow().handle(), 0.0, amount);
        });
        waitTicks(2);
    }

    /** Turn the wheel {@code amount} notches where the cursor already is. */
    public void scroll(double amount) {
        awaitNoOverlay();
        runOnClient(mc -> mouse(mc).trove$onScroll(mc.getWindow().handle(), 0.0, amount));
        waitTicks(2);
    }

    /**
     * Press {@code keys} together for one tick, in order, then release them in reverse. Keys are
     * {@link InputConstants} names such as {@code "key.keyboard.f3"} or {@code "key.mouse.right"}, so
     * debug combinations like F3+M and keys no key mapping owns work too.
     */
    public void pressKeys(String... keys) {
        holdKeys(1, keys);
    }

    /** Hold {@code keys} together for {@code ticks} ticks; see {@link #pressKeys}. Released even if interrupted. */
    public void holdKeys(int ticks, String... keys) {
        List<InputConstants.Key> resolved = new ArrayList<>(keys.length);
        for (String name : keys) {
            try {
                resolved.add(InputConstants.getKey(name));
            } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
                throw new GameTestAssertionException("unknown key name \"" + name + "\" (expected e.g. key.keyboard.f3)");
            }
        }
        awaitNoOverlay();
        int[] pressed = {0};
        try {
            for (InputConstants.Key key : resolved) {
                int modifiers = modifierBits(resolved.subList(0, pressed[0] + 1));
                runOnClient(mc -> sendKey(mc, key, 1, modifiers));
                pressed[0]++;
            }
            waitTicks(Math.max(1, ticks));
        } finally {
            releaseEvenIfInterrupted(() -> {
                for (int i = pressed[0] - 1; i >= 0; i--) {
                    InputConstants.Key key = resolved.get(i);
                    int modifiers = modifierBits(resolved.subList(0, i));
                    runOnClient(mc -> sendKey(mc, key, 0, modifiers));
                }
                waitTick();
            });
        }
    }

    /** Type {@code text} into whatever has focus on the open screen, one character event per code point. */
    public void typeText(String text) {
        awaitNoOverlay();
        runOnClient(mc -> {
            long handle = mc.getWindow().handle();
            text.codePoints().forEach(codepoint -> keyboard(mc).trove$charTyped(handle, new CharacterEvent(codepoint)));
        });
        waitTick();
    }

    /**
     * The tooltip showing right now, one string per text line, or an empty list when none is. Reads
     * whatever the last frames queued — widget, item and custom tooltips alike — so hover first with
     * {@link #moveMouse}.
     */
    public List<String> tooltip() {
        runOnClient(mc -> queuedTooltip = null);
        waitTicks(2);
        List<FormattedCharSequence> lines = queuedTooltip;
        if (lines == null) {
            return List.of();
        }
        return computeOnClient(mc -> lines.stream().map(ScreenTooltips::plainText).toList());
    }

    private void sendButton(double x, double y, MouseButton button, int modifiers, int action) {
        awaitNoOverlay();
        runOnClient(mc -> {
            placeCursor(mc, x, y);
            mouse(mc).trove$onButton(mc.getWindow().handle(), new MouseButtonInfo(button.code, modifiers), action);
        });
        waitTick();
    }

    /** Vanilla drops mouse and key input while a loading overlay is up (startup, resource reloads). */
    private void awaitNoOverlay() {
        waitFor(mc -> mc.gui.overlay() == null);
    }

    private static void sendKey(Minecraft mc, InputConstants.Key key, int action, int modifiers) {
        long handle = mc.getWindow().handle();
        if (key.getType() == InputConstants.Type.MOUSE) {
            mouse(mc).trove$onButton(handle, new MouseButtonInfo(key.getValue(), modifiers), action);
            return;
        }
        // 26.2 keys are GLFW key codes; the event also carries the platform scancode.
        int keycode = key.getValue();
        keyboard(mc).trove$keyPress(handle, action, new KeyEvent(keycode, GLFW.glfwGetKeyScancode(keycode), modifiers));
    }

    private static int modifierBits(List<InputConstants.Key> held) {
        int bits = 0;
        for (InputConstants.Key key : held) {
            if (key.getType() != InputConstants.Type.KEYSYM) {
                continue;
            }
            bits |= switch (key.getValue()) {
                case InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT -> Modifier.SHIFT.bit;
                case InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL -> Modifier.CTRL.bit;
                case InputConstants.KEY_LALT, InputConstants.KEY_RALT -> Modifier.ALT.bit;
                default -> 0;
            };
        }
        return bits;
    }

    // MouseHandler and KeyboardHandler keep their input entry points private on 26.2.
    private static MouseHandlerAccessor mouse(Minecraft mc) {
        return (MouseHandlerAccessor) (Object) mc.mouseHandler;
    }

    private static KeyboardHandlerAccessor keyboard(Minecraft mc) {
        return (KeyboardHandlerAccessor) (Object) mc.keyboardHandler;
    }

    /** Window coordinates are what MouseHandler tracks and what screens read hover from each frame. */
    private static void placeCursor(Minecraft mc, double x, double y) {
        Window window = mc.getWindow();
        MouseHandlerAccessor mouse = (MouseHandlerAccessor) (Object) mc.mouseHandler;
        mouse.trove$setXpos(x * window.getScreenWidth() / window.getGuiScaledWidth());
        mouse.trove$setYpos(y * window.getScreenHeight() / window.getGuiScaledHeight());
    }

    /** Run a release step even when the thread was interrupted, so no key or button stays held. */
    static void releaseEvenIfInterrupted(Runnable release) {
        boolean interrupted = Thread.interrupted();
        try {
            release.run();
        } catch (RuntimeException e) {
            System.err.println("[trove-gametest] input release failed: " + e);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Save a screenshot under {@code run/screenshots/}; returns its path. */
    public Path screenshot(String name) {
        return computeOnClient(mc -> {
            Screenshot.grab(mc.gameDirectory, name + ".png", mainRenderTarget(mc), 1, msg -> {
            });
            return mc.gameDirectory.toPath().resolve("screenshots").resolve(name + ".png");
        });
    }

    /**
     * The one MC-version seam in the capture path: 26.2 moved the main render
     * target off Minecraft onto GameRenderer. Everything that grabs frames
     * (plain {@link #screenshot} and the golden pipeline) goes through here.
     */
    static com.mojang.blaze3d.pipeline.RenderTarget mainRenderTarget(Minecraft mc) {
        return mc.gameRenderer.mainRenderTarget();
    }

    // ------------------------------------------------------------------
    // Golden screenshots
    // ------------------------------------------------------------------

    private ScreenshotHarness screenshotHarness;
    private String currentTestClassName;

    /** Full-frame golden compare; equivalent to {@code assertScreenshot(ScreenshotSpec.named(name))}. */
    public void assertScreenshot(String name) {
        this.assertScreenshot(ScreenshotSpec.named(name));
    }

    /**
     * Capture the frame (in memory), apply the spec's redactions and crop, and
     * compare against the golden PNG resolved from the build's golden dirs.
     * Implicitly {@link #stabilizeForScreenshots() stabilizes} first. A missing
     * golden is a hard fail (the capture is saved for review); with
     * {@code -PupdateGoldens} the processed capture is written back to the
     * golden's source location instead and the assertion passes.
     */
    public void assertScreenshot(ScreenshotSpec spec) {
        this.screenshotHarness().assertScreenshot(spec);
    }

    /**
     * Pin the capture environment (windowed 854x480, GUI scale 2 by default —
     * see the Allay {@code screenshots} DSL). Runs implicitly on the first
     * {@link #assertScreenshot}; call it directly to take the window resize
     * early. Restored through the cleanup stack after the test.
     */
    public void stabilizeForScreenshots() {
        this.screenshotHarness().stabilize();
    }

    ScreenshotHarness screenshotHarness() {
        if (this.screenshotHarness == null) {
            this.screenshotHarness = new ScreenshotHarness(
                    this, ClientTestContext::mainRenderTarget, () -> this.currentTestClassName);
        }
        return this.screenshotHarness;
    }

    /** Set by the runner around each test; golden and artifact paths key off the simple class name. */
    void setCurrentTest(String testFqn) {
        this.currentTestClassName = testFqn == null
                ? null
                : testFqn.substring(testFqn.lastIndexOf('.') + 1);
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private static <T extends AbstractWidget> void collectWidgets(
            List<? extends GuiEventListener> children, Class<T> type, List<T> out) {
        for (GuiEventListener child : children) {
            if (type.isInstance(child)) {
                out.add(type.cast(child));
            }
            if (child instanceof ContainerEventHandler container) {
                collectWidgets(container.children(), type, out);
            }
        }
    }

    /** Value-equal for {@link ItemStack} / {@code List<ItemStack>}, {@link Objects#equals} otherwise. */
    private static boolean snapshotsEqual(Object a, Object b) {
        if (a instanceof ItemStack sa && b instanceof ItemStack sb) {
            return ItemStack.matches(sa, sb);
        }
        if (a instanceof List<?> la && b instanceof List<?> lb) {
            if (la.size() != lb.size()) {
                return false;
            }
            for (int i = 0; i < la.size(); i++) {
                if (!snapshotsEqual(la.get(i), lb.get(i))) {
                    return false;
                }
            }
            return true;
        }
        return Objects.equals(a, b);
    }

    private static List<AbstractWidget> widgetsOf(Screen screen) {
        List<AbstractWidget> widgets = new ArrayList<>();
        if (screen == null) {
            return widgets;
        }
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.visible && widget.isActive()) {
                widgets.add(widget);
            }
        }
        return widgets;
    }

    private static void pressWidget(AbstractWidget widget, int modifiers) {
        // MC 26.1's input rework routes mouseClicked through a MouseButtonEvent;
        // for the buttons / cycle-buttons this harness targets, invoke the action
        // directly via AbstractButton#onPress (same effect, no synthetic event
        // needed). The modifier bits ride on the MouseButtonInfo, so a widget that
        // reads input.hasControlDown() etc. sees them without a real key held down.
        if (widget instanceof AbstractButton button) {
            button.onPress(new MouseButtonInfo(0, modifiers));
            return;
        }
        throw new GameTestAssertionException(
                "widget \"" + widget.getMessage().getString() + "\" is not a button (cannot click)");
    }

    private static String screenName(Screen screen) {
        return screen == null ? "<no screen>" : screen.getClass().getSimpleName();
    }
}
