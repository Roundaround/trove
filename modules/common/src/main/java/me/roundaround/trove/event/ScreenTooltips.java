package me.roundaround.trove.event;

import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Fires whenever a GUI tooltip is queued for the next frame — widget tooltips, item tooltips and any
 * mod's custom tooltip alike, since they all go through the same deferred-tooltip call. Fires every
 * frame the tooltip stays up, on the render thread. Only text lines are reported; image components
 * (bundle contents, maps) are skipped.
 *
 * <p>The dispatch side is driven by a {@code GuiGraphicsExtractor} mixin in trove-common; consumers
 * only call {@link #onQueued}.
 */
public final class ScreenTooltips {
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private ScreenTooltips() {
    }

    public static Subscription onQueued(Listener listener) {
        LISTENERS.add(listener);
        return () -> LISTENERS.remove(listener);
    }

    public static boolean hasListeners() {
        return !LISTENERS.isEmpty();
    }

    public static void dispatchQueued(List<FormattedCharSequence> lines, int x, int y) {
        for (Listener listener : LISTENERS) {
            listener.onTooltip(lines, x, y);
        }
    }

    /** Converts a rendered tooltip line back to plain text. */
    public static String plainText(FormattedCharSequence line) {
        StringBuilder out = new StringBuilder();
        line.accept((index, style, codepoint) -> {
            out.appendCodePoint(codepoint);
            return true;
        });
        return out.toString();
    }

    @FunctionalInterface
    public interface Listener {
        void onTooltip(List<FormattedCharSequence> lines, int x, int y);
    }
}
