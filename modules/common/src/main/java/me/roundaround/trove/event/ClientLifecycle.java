package me.roundaround.trove.event;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

// Trove SPEC §5.1: coarse client-lifecycle event surface. Loader-side glue
// invokes the dispatch* methods at the appropriate moments; consumer mods
// only ever interact with subscribe*. The dispatch API is public so loader
// subprojects in different packages (me.roundaround.trove.fabric.*,
// me.roundaround.trove.neoforge.*) can reach it; consumers should not call
// dispatch.
public final class ClientLifecycle {
    private static final List<Runnable> START_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<Runnable> STOP_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<Runnable> TICK_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<ResourceReloadListener> RELOAD_LISTENERS = new CopyOnWriteArrayList<>();

    private ClientLifecycle() {
    }

    public static Subscription onStart(Runnable callback) {
        START_LISTENERS.add(callback);
        return () -> START_LISTENERS.remove(callback);
    }

    public static Subscription onStop(Runnable callback) {
        STOP_LISTENERS.add(callback);
        return () -> STOP_LISTENERS.remove(callback);
    }

    public static Subscription onTick(Runnable callback) {
        TICK_LISTENERS.add(callback);
        return () -> TICK_LISTENERS.remove(callback);
    }

    public static Subscription onResourceReload(ResourceReloadListener callback) {
        RELOAD_LISTENERS.add(callback);
        return () -> RELOAD_LISTENERS.remove(callback);
    }

    public static void dispatchStart() {
        for (Runnable r : START_LISTENERS) {
            r.run();
        }
    }

    public static void dispatchStop() {
        for (Runnable r : STOP_LISTENERS) {
            r.run();
        }
    }

    public static void dispatchTick() {
        for (Runnable r : TICK_LISTENERS) {
            r.run();
        }
    }

    public static void dispatchResourceReload(Phase phase) {
        for (ResourceReloadListener listener : RELOAD_LISTENERS) {
            listener.onReload(phase);
        }
    }

    public enum Phase {
        BEFORE,
        AFTER
    }

    @FunctionalInterface
    public interface ResourceReloadListener {
        void onReload(Phase phase);
    }
}
