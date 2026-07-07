package me.roundaround.trove.gametest.screenshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A golden-screenshot assertion: the golden's name plus how to process and
 * compare the capture. Defaults for {@link #channelTolerance} and
 * {@link #maxDiffPercent} come from the build
 * ({@code -Dtrove.gametest.screenshot.*}); everything else defaults here.
 *
 * <pre>{@code
 * context.assertScreenshot(ScreenshotSpec.named("chest-highlights")
 *     .crop(Region.gui(20, 20, 200, 120))
 *     .redact(Region.widget(fpsWidget))
 *     .channelTolerance(12)
 *     .maxDiffPercent(0.10)
 *     .waitForStableFrame());
 * }</pre>
 */
public final class ScreenshotSpec {
  private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9._-]+");

  private final String name;
  private final List<Region> redactions = new ArrayList<>();

  private Region crop;
  private Integer channelTolerance;
  private Double maxDiffPercent;
  private boolean ignoreAlpha = true;
  private boolean waitForStableFrame = false;
  private boolean perLoader = false;

  private ScreenshotSpec(String name) {
    this.name = name;
  }

  /** Start a spec for the golden {@code name} (unique within the test class). */
  public static ScreenshotSpec named(String name) {
    if (name == null || !VALID_NAME.matcher(name).matches()) {
      throw new IllegalArgumentException(
          "golden name must be non-empty [A-Za-z0-9._-], got: " + name);
    }
    return new ScreenshotSpec(name);
  }

  /** Compare only this region (at most one crop per spec). */
  public ScreenshotSpec crop(Region region) {
    if (this.crop != null) {
      throw new IllegalStateException("crop already set for golden " + this.name);
    }
    this.crop = region;
    return this;
  }

  /** Black out this region before compare (and before any file is written). */
  public ScreenshotSpec redact(Region region) {
    this.redactions.add(region);
    return this;
  }

  /** Per-channel 0-255 slack; a pixel with any channel over it counts as a mismatch. */
  public ScreenshotSpec channelTolerance(int tolerance) {
    this.channelTolerance = tolerance;
    return this;
  }

  /** Fraction of compared pixels allowed to mismatch, e.g. {@code 0.05} = 0.05%. */
  public ScreenshotSpec maxDiffPercent(double percent) {
    this.maxDiffPercent = percent;
    return this;
  }

  public ScreenshotSpec ignoreAlpha(boolean ignoreAlpha) {
    this.ignoreAlpha = ignoreAlpha;
    return this;
  }

  /** Settle animated screens: capture until two consecutive frames match before comparing. */
  public ScreenshotSpec waitForStableFrame() {
    this.waitForStableFrame = true;
    return this;
  }

  /** Resolve the golden loader-qualified ({@code <name>.<loader>.png}) for shots that legitimately differ per loader. */
  public ScreenshotSpec perLoader() {
    this.perLoader = true;
    return this;
  }

  public String name() {
    return this.name;
  }

  Region cropRegion() {
    return this.crop;
  }

  List<Region> redactions() {
    return Collections.unmodifiableList(this.redactions);
  }

  int channelToleranceOr(int fallback) {
    return this.channelTolerance != null ? this.channelTolerance : fallback;
  }

  double maxDiffPercentOr(double fallback) {
    return this.maxDiffPercent != null ? this.maxDiffPercent : fallback;
  }

  boolean isIgnoreAlpha() {
    return this.ignoreAlpha;
  }

  boolean isWaitForStableFrame() {
    return this.waitForStableFrame;
  }

  boolean isPerLoader() {
    return this.perLoader;
  }
}
