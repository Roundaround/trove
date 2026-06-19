package me.roundaround.trove.gametest;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Detects whether any Minecraft client class has been pulled into a dedicated
 * server JVM — the automated form of the manual "boot the server and watch for a
 * {@code NoClassDefFoundError}" check (workspace WS-003). Deliberately references
 * no client type itself (only string names), so loading the probe never loads
 * what it is looking for.
 *
 * <p>Two detection layers, strongest first:
 * <ol>
 *   <li><b>Loaded</b> — reflectively calls the protected
 *       {@code ClassLoader#findLoadedClass} over the harness classloader chain.
 *       This reports a canary only if it was actually <em>defined</em> into the
 *       JVM, so it distinguishes "a client class got loaded server-side" from "a
 *       client class merely sits unused on the classpath". Needs
 *       {@code --add-opens java.base/java.lang=ALL-UNNAMED} (Allay's server
 *       gametest launch adds it); if reflection is blocked, this layer returns
 *       {@code null} to mean "could not introspect".</li>
 *   <li><b>Present</b> — the fallback when introspection is unavailable: resolves
 *       each canary with {@code Class.forName(name, false, loader)} and reports
 *       the ones that are loadable at all. On a properly client-stripped
 *       dedicated server (every loader provisions one) a client class is absent,
 *       so a present canary is itself abnormal and worth failing on.</li>
 * </ol>
 */
final class ClientClassProbe {

    /**
     * Representative client classes a mod is most likely to leak onto a server:
     * the client entry point, the screen/menu types behind the recurring
     * dedicated-server CNFE crashes, the renderer, and the Blaze3D root.
     */
    private static final List<String> CANARIES = List.of(
            "net.minecraft.client.Minecraft",
            "net.minecraft.client.gui.screens.Screen",
            "net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",
            "net.minecraft.client.renderer.GameRenderer",
            "net.minecraft.client.KeyMapping",
            "com.mojang.blaze3d.systems.RenderSystem",
            "com.mojang.blaze3d.platform.Window");

    private ClientClassProbe() {
    }

    /**
     * The canary classes actually loaded (defined) into this JVM, or {@code null}
     * if {@code findLoadedClass} reflection is unavailable (module access denied).
     * A non-null empty list is a positive "nothing client-side was loaded".
     */
    static List<String> loadedClientClasses() {
        Method findLoadedClass = resolveFindLoadedClass();
        if (findLoadedClass == null) {
            return null;
        }
        List<String> hits = new ArrayList<>();
        for (ClassLoader loader : loaderChain()) {
            for (String name : CANARIES) {
                if (hits.contains(name)) {
                    continue;
                }
                try {
                    if (findLoadedClass.invoke(loader, name) != null) {
                        hits.add(name);
                    }
                } catch (ReflectiveOperationException ignored) {
                    // A single loader rejecting the call doesn't invalidate the rest.
                }
            }
        }
        return hits;
    }

    /**
     * The canary classes that are loadable (present on the classpath) at all,
     * regardless of whether anything has used them yet. Resolving with
     * {@code initialize=false} avoids running their static initializers.
     */
    static List<String> presentClientClasses() {
        ClassLoader loader = probeLoader();
        List<String> hits = new ArrayList<>();
        for (String name : CANARIES) {
            try {
                Class.forName(name, false, loader);
                hits.add(name);
            } catch (ClassNotFoundException | LinkageError | RuntimeException absent) {
                // Absent on a client-stripped server: the class isn't on the classpath
                // (ClassNotFoundException), a supertype is missing (LinkageError covers
                // NoClassDefFoundError), or the loader actively refuses it — Forge's dist
                // cleaner throws a RuntimeException ("Attempted to load class … for invalid
                // dist DEDICATED_SERVER"), which is itself proof the client class is stripped.
            }
        }
        return hits;
    }

    private static Method resolveFindLoadedClass() {
        try {
            Method method = ClassLoader.class.getDeclaredMethod("findLoadedClass", String.class);
            method.setAccessible(true);
            return method;
        } catch (RuntimeException | ReflectiveOperationException blocked) {
            // InaccessibleObjectException (no --add-opens) or absent method —
            // fall back to the presence check.
            return null;
        }
    }

    private static ClassLoader probeLoader() {
        ClassLoader loader = ClientClassProbe.class.getClassLoader();
        return loader != null ? loader : ClassLoader.getSystemClassLoader();
    }

    /**
     * The harness classloader, its ancestors, the thread context loader, and the
     * system loader — deduplicated by identity. In a dev launch the loader that
     * defines Minecraft classes is somewhere on this chain, so probing all of them
     * covers wherever a leaked client class would have landed.
     */
    private static List<ClassLoader> loaderChain() {
        Map<ClassLoader, Boolean> seen = new IdentityHashMap<>();
        List<ClassLoader> chain = new ArrayList<>();
        addChain(probeLoader(), seen, chain);
        addChain(Thread.currentThread().getContextClassLoader(), seen, chain);
        addChain(ClassLoader.getSystemClassLoader(), seen, chain);
        return chain;
    }

    private static void addChain(ClassLoader loader, Map<ClassLoader, Boolean> seen, List<ClassLoader> chain) {
        for (ClassLoader cl = loader; cl != null; cl = cl.getParent()) {
            if (seen.put(cl, Boolean.TRUE) == null) {
                chain.add(cl);
            }
        }
    }
}
