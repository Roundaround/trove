package me.roundaround.trove.client.gui.widget.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

import me.roundaround.trove.client.gui.widget.config.ConfigListWidget.OptionEntry;
import me.roundaround.trove.config.ConfigPath;
import me.roundaround.trove.config.option.BooleanConfigOption;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Unit tests for the pure {@link OptionEntry#buildTooltipLines} resolver. The
 * method is I18n-free by construction (the key-existence probe is injected), so
 * these run in a plain JVM with no client bootstrap.
 */
class ConfigTooltipTest {
  private static final String MOD_ID = "testmod";

  private static final Predicate<String> NO_KEYS = (key) -> false;
  private static final Predicate<String> ALL_KEYS = (key) -> true;

  private static BooleanConfigOption option(ConfigPath path) {
    BooleanConfigOption option = BooleanConfigOption.builder(path).setDefaultValue(false).build();
    option.setModId(MOD_ID);
    return option;
  }

  private static BooleanConfigOption optionWithDescription(ConfigPath path, Component description) {
    BooleanConfigOption option = BooleanConfigOption.builder(path)
        .setDefaultValue(false)
        .setDescription(description)
        .build();
    option.setModId(MOD_ID);
    return option;
  }

  /**
   * The "visible text key" of a component: the translation key for a
   * translatable component, otherwise the rendered string (for a literal, this
   * is the literal text; for an unresolved translatable in a non-bootstrapped
   * JVM, getString() also returns the key — but the explicit branch keeps the
   * intent clear and lets us catch a raw-key leak in any form).
   */
  private static String contents(Component component) {
    if (component.getContents() instanceof TranslatableContents translatable) {
      return translatable.getKey();
    }
    return component.getString();
  }

  private static void assertGreyPath(Component line, ConfigPath path) {
    assertEquals(Component.literal(path.toString()).withStyle(ChatFormatting.GRAY), line);
    assertEquals(path.toString(), contents(line));
  }

  @Test
  void explicitDescriptionShownUnconditionally() {
    ConfigPath path = ConfigPath.of("modEnabled");
    Component description = Component.literal("Hi");
    BooleanConfigOption option = optionWithDescription(path, description);

    // Predicate returns false for everything; explicit desc must still show.
    List<Component> lines = OptionEntry.buildTooltipLines(option, NO_KEYS);

    assertEquals(3, lines.size());
    assertEquals(option.getLabel(), lines.get(0));
    assertEquals(description, lines.get(1));
    assertGreyPath(lines.get(2), path);
  }

  @Test
  void derivedKeyShownWhenItExists() {
    ConfigPath path = ConfigPath.of("grouping", "dynamicGroups");
    BooleanConfigOption option = option(path);

    List<Component> lines = OptionEntry.buildTooltipLines(option, ALL_KEYS);

    assertEquals(3, lines.size());
    assertEquals(option.getLabel(), lines.get(0));
    assertEquals(option.getDefaultDescriptionKey(), contents(lines.get(1)));
    assertEquals(Component.translatable(option.getDefaultDescriptionKey()), lines.get(1));
    assertGreyPath(lines.get(2), path);
  }

  @Test
  void nothingShownAndNoRawKeyLeakWhenAbsent() {
    ConfigPath path = ConfigPath.of("showSort");
    BooleanConfigOption option = option(path);
    String derivedKey = option.getDefaultDescriptionKey();

    List<Component> lines = OptionEntry.buildTooltipLines(option, NO_KEYS);

    assertEquals(2, lines.size());
    assertEquals(option.getLabel(), lines.get(0));
    assertGreyPath(lines.get(1), path);

    // No element leaks the raw derived key as visible text.
    for (Component line : lines) {
      assertFalse(derivedKey.equals(contents(line)),
          "tooltip line leaked raw missing key: " + derivedKey);
    }
  }

  @Test
  void labelAndGreyPathPreservedInEveryBranch() {
    ConfigPath path = ConfigPath.of("grouping", "id");

    BooleanConfigOption explicit = optionWithDescription(path, Component.literal("desc"));
    BooleanConfigOption derived = option(path);
    BooleanConfigOption none = option(path);

    List<Component> explicitLines = OptionEntry.buildTooltipLines(explicit, NO_KEYS);
    List<Component> derivedLines = OptionEntry.buildTooltipLines(derived, ALL_KEYS);
    List<Component> noneLines = OptionEntry.buildTooltipLines(none, NO_KEYS);

    assertEquals(explicit.getLabel(), explicitLines.get(0));
    assertGreyPath(explicitLines.get(explicitLines.size() - 1), path);

    assertEquals(derived.getLabel(), derivedLines.get(0));
    assertGreyPath(derivedLines.get(derivedLines.size() - 1), path);

    assertEquals(none.getLabel(), noneLines.get(0));
    assertGreyPath(noneLines.get(noneLines.size() - 1), path);
  }

  @Test
  void explicitDescriptionTakesPrecedenceOverExistingDerivedKey() {
    ConfigPath path = ConfigPath.of("sortMode");
    Component description = Component.literal("explicit body");
    BooleanConfigOption option = optionWithDescription(path, description);

    // Even though the derived key "exists", the explicit override wins.
    List<Component> lines = OptionEntry.buildTooltipLines(option, ALL_KEYS);

    assertEquals(3, lines.size());
    assertEquals(description, lines.get(1));
    assertEquals("explicit body", contents(lines.get(1)));
    // The derived translatable key must NOT be used.
    assertFalse(option.getDefaultDescriptionKey().equals(contents(lines.get(1))));
  }

  @Test
  void getDescriptionReturnsNullWhenUnsetAndDerivedKeyFollowsLabelFormula() {
    ConfigPath path = ConfigPath.of("grouping", "dynamicGroups");
    BooleanConfigOption option = option(path);

    // Critical divergence from getLabel(): no fallback when unset.
    assertNull(option.getDescription());
    assertNotNull(option.getDefaultDescriptionKey());
    assertEquals(MOD_ID + ".grouping.dynamicGroups.tooltip", option.getDefaultDescriptionKey());

    BooleanConfigOption withDesc = optionWithDescription(ConfigPath.of("x"), Component.literal("y"));
    assertTrue(withDesc.getDescription() != null);
  }
}
