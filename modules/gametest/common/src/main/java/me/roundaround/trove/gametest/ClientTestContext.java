package me.roundaround.trove.gametest;

import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.event.Subscription;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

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

    ClientTestContext(int timeoutSeconds) {
        this.timeoutTicks = Math.max(20, timeoutSeconds * 20);
    }

    /** Begin observing client ticks. Called by the runner before the first test. */
    void attach() {
        if (tickSubscription == null) {
            tickSubscription = ClientLifecycle.onTick(this::onClientTick);
        }
    }

    /** Stop observing client ticks. Called by the runner after the last test. */
    void detach() {
        if (tickSubscription != null) {
            tickSubscription.close();
            tickSubscription = null;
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
        waitFor(mc -> screenClass == null ? mc.screen == null : screenClass.isInstance(mc.screen));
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
            } else if (!(mc.screen instanceof TitleScreen)) {
                mc.setScreen(new TitleScreen());
            }
        });
        // The disconnect above already blocked until the server shut down, so this
        // guard normally passes on the first poll; it just refuses to hand control
        // back until the baseline is provably clean.
        waitFor(mc -> mc.level == null
                && mc.player == null
                && mc.getSingleplayerServer() == null, 20 * 30);
    }

    // ------------------------------------------------------------------
    // Screen / UI driving (works on any screen, in-world or menu)
    // ------------------------------------------------------------------

    /** The currently open screen, or null. */
    public Screen currentScreen() {
        return computeOnClient(mc -> mc.screen);
    }

    /** Open the supplied screen. */
    public void setScreen(java.util.function.Supplier<Screen> screen) {
        runOnClient(mc -> mc.setScreen(screen.get()));
    }

    /**
     * Click the {@code index}-th interactable widget (in {@link Screen#children()}
     * order) on the open screen. Fails if there is no screen or the index is out
     * of range.
     */
    public void clickButton(int index) {
        runOnClient(mc -> {
            List<AbstractWidget> widgets = widgetsOf(mc.screen);
            if (index < 0 || index >= widgets.size()) {
                throw new GameTestAssertionException(
                        "clickButton(" + index + "): screen has " + widgets.size() + " widgets");
            }
            clickWidget(widgets.get(index));
        });
    }

    /**
     * Click the first interactable widget whose label (resolved
     * {@link AbstractWidget#getMessage()}) equals {@code label}. Fails if none
     * matches.
     */
    public void clickButton(String label) {
        runOnClient(mc -> {
            for (AbstractWidget widget : widgetsOf(mc.screen)) {
                if (label.equals(widget.getMessage().getString())) {
                    clickWidget(widget);
                    return;
                }
            }
            throw new GameTestAssertionException(
                    "clickButton(\"" + label + "\"): no widget with that label on " + screenName(mc.screen));
        });
    }

    /** Click the first widget whose label matches the resolved translation key {@code key}. */
    public void clickButtonByKey(String key) {
        clickButton(Component.translatable(key).getString());
    }

    /** Assert the open screen is an instance of {@code screenClass}. */
    public void assertScreen(Class<? extends Screen> screenClass) {
        runOnClient(mc -> {
            if (!screenClass.isInstance(mc.screen)) {
                throw new GameTestAssertionException(
                        "expected screen " + screenClass.getSimpleName() + " but was " + screenName(mc.screen));
            }
        });
    }

    /** Save a screenshot under {@code run/screenshots/}; returns its path. */
    public Path screenshot(String name) {
        return computeOnClient(mc -> {
            // MC 26.1: grab(gameDir, name, renderTarget, downscaleFactor, messageConsumer).
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), 1, msg -> {
            });
            return mc.gameDirectory.toPath().resolve("screenshots").resolve(name + ".png");
        });
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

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

    private static void clickWidget(AbstractWidget widget) {
        // MC 26.1's input rework routes mouseClicked through a MouseButtonEvent;
        // for the buttons / cycle-buttons this harness targets, invoke the
        // action directly via AbstractButton#onPress (same effect, no synthetic
        // event needed).
        if (widget instanceof AbstractButton button) {
            // MC 26.1 onPress takes the triggering input; a synthetic left-click
            // (button 0, no modifiers) is the headless equivalent of a mouse press.
            button.onPress(new MouseButtonInfo(0, 0));
            return;
        }
        throw new GameTestAssertionException(
                "widget \"" + widget.getMessage().getString() + "\" is not a button (cannot click)");
    }

    private static String screenName(Screen screen) {
        return screen == null ? "<no screen>" : screen.getClass().getSimpleName();
    }
}
