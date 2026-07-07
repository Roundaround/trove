package me.roundaround.trove.gametest.screenshot;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Golden PNG resolution over the source-tree directories Allay passes via
 * {@code -Dtrove.gametest.goldenDirs} (CSV, loader dir first, then common).
 * Reads take the first hit; update mode writes back to where the golden
 * already lives, else the LAST dir — the shared common tree in a multi-loader
 * layout, the only dir otherwise. Directory paths (not classpath) because
 * update mode has to write into the source tree.
 */
final class GoldenStore {
  private final List<Path> dirs;
  private final String loaderId;
  private final boolean updateMode;

  GoldenStore(List<Path> dirs, String loaderId, boolean updateMode) {
    this.dirs = dirs;
    this.loaderId = loaderId;
    this.updateMode = updateMode;
  }

  static GoldenStore fromSystemProperties() {
    String csv = System.getProperty("trove.gametest.goldenDirs", "");
    List<Path> dirs = csv.isBlank()
        ? List.of()
        : java.util.Arrays.stream(csv.split(",")).filter(s -> !s.isBlank()).map(Path::of).toList();
    return new GoldenStore(
        dirs,
        System.getProperty("trove.gametest.loader", ""),
        "true".equals(System.getProperty("trove.gametest.updateGoldens")));
  }

  boolean isConfigured() {
    return !this.dirs.isEmpty();
  }

  boolean isUpdateMode() {
    return this.updateMode;
  }

  String fileName(ScreenshotSpec spec) {
    if (!spec.isPerLoader()) {
      return spec.name() + ".png";
    }
    if (this.loaderId.isBlank()) {
      throw new IllegalStateException(
          "perLoader() golden '" + spec.name() + "' needs -Dtrove.gametest.loader (update Allay)");
    }
    return spec.name() + "." + this.loaderId + ".png";
  }

  /** First dir containing the golden, or null when none does. */
  Path find(String testClassName, String fileName) {
    for (Path dir : this.dirs) {
      Path candidate = dir.resolve(testClassName).resolve(fileName);
      if (Files.isRegularFile(candidate)) {
        return candidate;
      }
    }
    return null;
  }

  /** Where update mode writes: the golden's current home, else the last (common) dir. */
  Path updateTarget(String testClassName, String fileName) {
    Path existing = this.find(testClassName, fileName);
    if (existing != null) {
      return existing;
    }
    return this.dirs.get(this.dirs.size() - 1).resolve(testClassName).resolve(fileName);
  }

  List<Path> searchedPaths(String testClassName, String fileName) {
    return this.dirs.stream().map(dir -> dir.resolve(testClassName).resolve(fileName)).toList();
  }

  /** Append to the update manifest the Allay summary reads for its "N golden(s) updated" banner. */
  static void recordUpdate(Path reportScreenshotsDir, Path golden) {
    try {
      Files.createDirectories(reportScreenshotsDir);
      Files.writeString(
          reportScreenshotsDir.resolve("updated-goldens.txt"),
          golden.toAbsolutePath() + System.lineSeparator(),
          StandardCharsets.UTF_8,
          StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (IOException e) {
      throw new UncheckedIOException("Failed to record golden update", e);
    }
  }
}
