package me.roundaround.trove.gametest.screenshot;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import me.roundaround.trove.gametest.ClientTestContext;
import me.roundaround.trove.gametest.GameTestAssertionException;
import me.roundaround.trove.gametest.HandsOff;
import me.roundaround.trove.mixin.MouseHandlerAccessor;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLVideo;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Internal orchestration behind {@code ClientTestContext.assertScreenshot} /
 * {@code stabilizeForScreenshots}: capture (in memory, render thread), region
 * processing, golden resolve/compare/update, and failure artifacts. Test code
 * never touches this directly — the context methods are the API.
 */
public final class ScreenshotHarness {
  private static final int STABLE_FRAME_INTERVAL_TICKS = 5;
  private static final int STABLE_FRAME_BUDGET_TICKS = 60;

  private final ClientTestContext context;
  private final Function<Minecraft, RenderTarget> renderTarget;
  private final Supplier<String> currentTestClassName;
  private final GoldenStore store;
  private final Path reportScreenshotsDir;
  private final int windowWidth;
  private final int windowHeight;
  private final int guiScale;
  private final int defaultChannelTolerance;
  private final double defaultMaxDiffPercent;

  private boolean stabilized = false;

  public ScreenshotHarness(
      ClientTestContext context,
      Function<Minecraft, RenderTarget> renderTarget,
      Supplier<String> currentTestClassName
  ) {
    this.context = context;
    this.renderTarget = renderTarget;
    this.currentTestClassName = currentTestClassName;
    this.store = GoldenStore.fromSystemProperties();
    this.reportScreenshotsDir =
        Path.of(System.getProperty("trove.gametest.report", "run/test-results")).resolve("screenshots");

    // Window spec: "854x480x2" (width x height x guiScale).
    String[] window = System.getProperty("trove.gametest.screenshot.window", "854x480x2").split("x");
    this.windowWidth = Integer.parseInt(window[0]);
    this.windowHeight = Integer.parseInt(window[1]);
    this.guiScale = Integer.parseInt(window[2]);
    this.defaultChannelTolerance =
        Integer.parseInt(System.getProperty("trove.gametest.screenshot.channelTolerance", "8"));
    this.defaultMaxDiffPercent =
        Double.parseDouble(System.getProperty("trove.gametest.screenshot.maxDiffPercent", "0.05"));
  }

  /**
   * Pin the capture environment: windowed at the configured size, fixed GUI
   * scale. Idempotent per test; everything it changes is restored through the
   * context's cleanup stack. Verifies the framebuffer actually took the size so
   * a window manager that refused produces a clear failure, not a garbage diff.
   */
  public void stabilize() {
    if (this.stabilized) {
      return;
    }

    int[] restore = new int[4];
    this.context.runOnClient(mc -> {
      Window window = mc.getWindow();
      restore[0] = window.getScreenWidth();
      restore[1] = window.getScreenHeight();
      restore[2] = mc.options.guiScale().get();
      restore[3] = mc.options.showAutosaveIndicator().get() ? 1 : 0;
      resizeWindow(mc, this.windowWidth, this.windowHeight);
      mc.options.guiScale().set(this.guiScale);
      // The autosave toast fades in/out on the world-save cadence — a measured
      // run-to-run flake in the capture corner.
      mc.options.showAutosaveIndicator().set(false);
      mc.resizeGui();
    });
    this.context.onCleanup(() -> {
      this.stabilized = false;
      this.context.runOnClient(mc -> {
        mc.getWindow().setWindowed(restore[0], restore[1]);
        mc.options.guiScale().set(restore[2]);
        mc.options.showAutosaveIndicator().set(restore[3] == 1);
        mc.resizeGui();
      });
    });
    // The main target only resizes once the window's pixel-size event is
    // pumped, which the compositor may deliver a few frames late.
    int[] actual = null;
    for (int attempt = 0; attempt < 20; attempt++) {
      this.context.waitTicks(2);
      actual = this.context.computeOnClient(mc -> {
        RenderTarget target = this.renderTarget.apply(mc);
        return new int[] {target.width, target.height};
      });
      if (actual[0] == this.windowWidth && actual[1] == this.windowHeight) {
        break;
      }
    }
    if (actual[0] != this.windowWidth || actual[1] != this.windowHeight) {
      String windowState = this.context.computeOnClient(mc -> describeWindow(mc.getWindow()));
      throw new GameTestAssertionException(
          ("stabilizeForScreenshots: requested a %dx%d framebuffer but got %dx%d — the window manager"
              + " or display scaling refused the size; goldens can't be captured reliably here (%s)")
              .formatted(this.windowWidth, this.windowHeight, actual[0], actual[1], windowState));
    }

    this.stabilized = true;
  }

  /**
   * The golden {@code assertScreenshot(name)} would compare against inside {@code testClass}, or null when
   * none exists. Needs the golden directories a game-test or MCP-armed run is given.
   */
  public ImageDiff.Cropped readGolden(String testClass, String name, boolean perLoader) {
    if (!this.store.isConfigured()) {
      throw new GameTestAssertionException("no golden directories configured (-Dtrove.gametest.goldenDirs is unset;"
          + " enable allay { gametest { screenshots { } } })");
    }
    ScreenshotSpec spec = ScreenshotSpec.named(name);
    if (perLoader) {
      spec.perLoader();
    }
    Path golden = this.store.find(testClass, this.store.fileName(spec));
    if (golden == null) {
      return null;
    }
    Frame frame = readPng(golden);
    return new ImageDiff.Cropped(frame.pixels, frame.width, frame.height);
  }

  public int defaultChannelTolerance() {
    return this.defaultChannelTolerance;
  }

  public double defaultMaxDiffPercent() {
    return this.defaultMaxDiffPercent;
  }

  /** Make the window windowed at {@code width} × {@code height} screen pixels. Render thread only. */
  public static void resizeWindow(Minecraft mc, int width, int height) {
    Window window = mc.getWindow();
    // SDL silently drops SDL_SetWindowSize on a maximized/fullscreen window.
    long handle = window.handle();
    if ((SDLVideo.SDL_GetWindowFlags(handle) & (SDLVideo.SDL_WINDOW_FULLSCREEN | SDLVideo.SDL_WINDOW_MAXIMIZED)) != 0) {
      SDLVideo.SDL_RestoreWindow(handle);
      SDLVideo.SDL_SyncWindow(handle);
    }
    window.setWindowed(width, height);
    // setWindowed's size+position request gets reverted by some compositors
    // (COSMIC over XWayland); a bare size request afterwards sticks.
    SDLVideo.SDL_SetWindowSize(handle, width, height);
    SDLVideo.SDL_SyncWindow(handle);
  }

  private static String describeWindow(Window window) {
    long handle = window.handle();
    try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
      java.nio.IntBuffer w = stack.mallocInt(1);
      java.nio.IntBuffer h = stack.mallocInt(1);
      SDLVideo.SDL_GetWindowSize(handle, w, h);
      String logical = w.get(0) + "x" + h.get(0);
      SDLVideo.SDL_GetWindowSizeInPixels(handle, w, h);
      return "sdl flags=0x%x, sdl size=%s, sdl pixels=%dx%d, window=%dx%d, screen=%dx%d, lastError='%s'".formatted(
          SDLVideo.SDL_GetWindowFlags(handle), logical, w.get(0), h.get(0),
          window.getWidth(), window.getHeight(), window.getScreenWidth(), window.getScreenHeight(),
          org.lwjgl.sdl.SDLError.SDL_GetError());
    }
  }

  public void assertScreenshot(ScreenshotSpec spec) {
    String testClassName = this.currentTestClassName.get();
    if (testClassName == null) {
      throw new GameTestAssertionException("assertScreenshot can only run inside a test");
    }
    if (!this.store.isConfigured()) {
      throw new GameTestAssertionException(
          "assertScreenshot('" + spec.name() + "'): no golden directories configured"
              + " (-Dtrove.gametest.goldenDirs is unset — run through Allay's game-test tasks,"
              + " and check `allay { gametest { screenshots { } } }` is enabled)");
    }

    this.stabilize();
    this.parkPointer();

    Frame frame = spec.isWaitForStableFrame()
        ? this.captureStableFrame(spec)
        : this.capture();
    this.process(frame, spec);

    String fileName = this.store.fileName(spec);
    Path artifactDir = this.reportScreenshotsDir.resolve(testClassName).resolve(spec.name());

    if (this.store.isUpdateMode()) {
      Path golden = this.store.updateTarget(testClassName, fileName);
      writePng(golden, frame);
      GoldenStore.recordUpdate(this.reportScreenshotsDir, golden);
      System.out.println("[trove-gametest] UPDATED " + golden.toAbsolutePath());
      return;
    }

    Path golden = this.store.find(testClassName, fileName);
    if (golden == null) {
      Path actualPath = writePng(artifactDir.resolve("actual.png"), frame);
      throw new GameTestAssertionException(
          "no golden for '" + spec.name() + "' (searched "
              + this.store.searchedPaths(testClassName, fileName) + ");"
              + " review the capture at " + actualPath.toAbsolutePath()
              + " and re-run with -PupdateGoldens to adopt it");
    }

    Frame expected = readPng(golden);
    int tolerance = spec.channelToleranceOr(this.defaultChannelTolerance);
    double maxPercent = spec.maxDiffPercentOr(this.defaultMaxDiffPercent);
    ImageDiff.Result result = ImageDiff.compare(
        expected.pixels(), expected.width(), expected.height(),
        frame.pixels(), frame.width(), frame.height(),
        tolerance, maxPercent, spec.isIgnoreAlpha());
    if (result.passed()) {
      return;
    }

    Path actualPath = writePng(artifactDir.resolve("actual.png"), frame);
    Path expectedPath = writePng(artifactDir.resolve("expected.png"), expected);
    String detail;
    if (result.dimensionMismatch()) {
      detail = "dimensions differ: golden %dx%d vs capture %dx%d"
          .formatted(expected.width(), expected.height(), frame.width(), frame.height());
    } else {
      int[] diff = ImageDiff.diffImage(
          expected.pixels(), frame.pixels(), frame.width(), frame.height(), tolerance, spec.isIgnoreAlpha());
      Path diffPath = writePng(
          artifactDir.resolve("diff.png"), new Frame(diff, frame.width(), frame.height()));
      detail = "%d of %d pixels differ (%.4f%% > %.4f%% allowed at channel tolerance %d); diff: %s"
          .formatted(result.mismatches(), result.totalCompared(), result.percent(), maxPercent,
              tolerance, diffPath.toAbsolutePath());
    }
    throw new GameTestAssertionException(
        "screenshot '" + spec.name() + "' does not match golden " + golden.toAbsolutePath()
            + ": " + detail
            + "; actual: " + actualPath.toAbsolutePath()
            + ", expected: " + expectedPath.toAbsolutePath());
  }

  /** Capture until two consecutive frames match at the spec's tolerance (progress bars, cursors). */
  private Frame captureStableFrame(ScreenshotSpec spec) {
    int tolerance = spec.channelToleranceOr(this.defaultChannelTolerance);
    Frame previous = this.capture();
    for (int waited = 0; waited < STABLE_FRAME_BUDGET_TICKS; waited += STABLE_FRAME_INTERVAL_TICKS) {
      this.context.waitTicks(STABLE_FRAME_INTERVAL_TICKS);
      Frame current = this.capture();
      ImageDiff.Result result = ImageDiff.compare(
          previous.pixels(), previous.width(), previous.height(),
          current.pixels(), current.width(), current.height(),
          tolerance, 0.0, true);
      if (result.passed()) {
        return current;
      }
      previous = current;
    }
    throw new GameTestAssertionException(
        "screenshot '" + spec.name() + "': screen never stabilized within "
            + STABLE_FRAME_BUDGET_TICKS + " ticks — redact the animated region instead");
  }

  private Frame capture() {
    CompletableFuture<Frame> future = new CompletableFuture<>();
    this.context.runOnClient(mc -> Screenshot.takeScreenshot(this.renderTarget.apply(mc), image -> {
      try (image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
          for (int x = 0; x < width; x++) {
            pixels[y * width + x] = image.getPixel(x, y);
          }
        }
        future.complete(new Frame(pixels, width, height));
      } catch (Throwable t) {
        future.completeExceptionally(t);
      }
    }));
    try {
      // The readback callback may land on a later frame; the render thread keeps
      // ticking because this blocks only the test thread.
      return future.get(30, TimeUnit.SECONDS);
    } catch (TimeoutException e) {
      throw new GameTestAssertionException("screenshot capture timed out (no frame callback)", e);
    } catch (ExecutionException e) {
      throw new GameTestAssertionException("screenshot capture failed: " + e.getCause(), e.getCause());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new GameTestAssertionException("interrupted during screenshot capture", e);
    }
  }

  /** Redact (before anything is written), then crop — in that order, per the spec contract. */
  private void process(Frame frame, ScreenshotSpec spec) {
    for (Region redaction : spec.redactions()) {
      ImageDiff.redact(frame.pixels, frame.width, frame.height, this.resolve(redaction, frame));
    }
    if (spec.cropRegion() != null) {
      ImageDiff.Cropped cropped =
          ImageDiff.crop(frame.pixels, frame.width, frame.height, this.resolve(spec.cropRegion(), frame));
      if (cropped.width() == 0 || cropped.height() == 0) {
        throw new GameTestAssertionException(
            "screenshot '" + spec.name() + "': crop region lies outside the framebuffer");
      }
      frame.pixels = cropped.pixels();
      frame.width = cropped.width();
      frame.height = cropped.height();
    }
  }

  private Region.PixelRect resolve(Region region, Frame frame) {
    return switch (region.kind()) {
      case PIXELS -> region.scaled(1);
      case GUI -> region.scaled(this.liveGuiScale(frame));
      case WIDGET_INSTANCE -> this.widgetRect(region.widgetInstance(), frame);
      case WIDGET_CLASS -> this.widgetRect(this.context.widget(region.widgetType()), frame);
    };
  }

  private Region.PixelRect widgetRect(AbstractWidget widget, Frame frame) {
    int scale = this.liveGuiScale(frame);
    int[] bounds = this.context.computeOnClient(mc ->
        new int[] {widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()});
    return Region.gui(bounds[0], bounds[1], bounds[2], bounds[3]).scaled(scale);
  }

  private int liveGuiScale(Frame frame) {
    int guiScaledWidth = this.context.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
    return Math.max(1, Math.round(frame.width / (float) guiScaledWidth));
  }

  /**
   * Park the pointer in the corner right before capturing: hover state
   * (tooltips, highlighted widgets) must not depend on where the window
   * manager left it. Runs per assertion, after the resize settles — window
   * events re-deliver the real cursor position, clobbering an earlier park.
   */
  private void parkPointer() {
    this.context.runOnClient(mc -> {
      if (!HandsOff.ACTIVE) {
        org.lwjgl.sdl.SDLMouse.SDL_WarpMouseInWindow(mc.getWindow().handle(), 0f, 0f);
      }
      forceTrackedMousePosition(mc, 0, 0);
    });
    // Let a frame render with the parked position so stale hover leaves the target.
    this.context.waitTicks(2);
  }

  // The warp alone can't be trusted — Wayland refuses it, so the tracked fields never update.
  private static void forceTrackedMousePosition(Minecraft mc, double x, double y) {
    MouseHandlerAccessor mouse = (MouseHandlerAccessor) (Object) mc.mouseHandler;
    mouse.trove$setXpos(x);
    mouse.trove$setYpos(y);
  }

  /**
   * Capture the current frame in memory, cropped to {@code crop} when given. Unlike
   * {@link #assertScreenshot}, this neither stabilizes the window nor parks the pointer: it shows the
   * game as it is, hover included.
   */
  public ImageDiff.Cropped captureFrame(Region crop) {
    Frame frame = this.capture();
    if (crop != null) {
      ImageDiff.Cropped cropped =
          ImageDiff.crop(frame.pixels, frame.width, frame.height, this.resolve(crop, frame));
      if (cropped.width() == 0 || cropped.height() == 0) {
        throw new GameTestAssertionException("capture region lies outside the framebuffer");
      }
      return cropped;
    }
    return new ImageDiff.Cropped(frame.pixels, frame.width, frame.height);
  }

  private static Path writePng(Path path, Frame frame) {
    try {
      Files.createDirectories(path.getParent());
      try (NativeImage image = new NativeImage(frame.width(), frame.height(), false)) {
        for (int y = 0; y < frame.height(); y++) {
          for (int x = 0; x < frame.width(); x++) {
            image.setPixel(x, y, frame.pixels()[y * frame.width() + x]);
          }
        }
        image.writeToFile(path);
      }
      return path;
    } catch (IOException e) {
      throw new GameTestAssertionException("could not write " + path, e);
    }
  }

  private static Frame readPng(Path path) {
    try (InputStream in = Files.newInputStream(path); NativeImage image = NativeImage.read(in)) {
      int width = image.getWidth();
      int height = image.getHeight();
      int[] pixels = new int[width * height];
      for (int y = 0; y < height; y++) {
        for (int x = 0; x < width; x++) {
          pixels[y * width + x] = image.getPixel(x, y);
        }
      }
      return new Frame(pixels, width, height);
    } catch (IOException e) {
      throw new GameTestAssertionException("could not read golden " + path, e);
    }
  }

  private static final class Frame {
    private int[] pixels;
    private int width;
    private int height;

    private Frame(int[] pixels, int width, int height) {
      this.pixels = pixels;
      this.width = width;
      this.height = height;
    }

    private int[] pixels() {
      return this.pixels;
    }

    private int width() {
      return this.width;
    }

    private int height() {
      return this.height;
    }
  }
}
