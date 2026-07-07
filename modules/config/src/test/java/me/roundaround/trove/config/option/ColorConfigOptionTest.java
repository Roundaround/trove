package me.roundaround.trove.config.option;

import me.roundaround.trove.config.ConfigPath;
import me.roundaround.trove.util.Color;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ColorConfigOptionTest {
  private static ColorConfigOption.Builder builder() {
    return ColorConfigOption.builder(ConfigPath.of("test", "color"))
        .setDefaultValue(Color.ofRgb(0x123456));
  }

  @Test
  void serializesToHexString() {
    ColorConfigOption option = builder().build();
    option.setValue(Color.ofRgb(0xAA00FF));

    assertEquals("#AA00FF", option.serialize());
  }

  @Test
  void serializeDeserializeRoundTrips() {
    ColorConfigOption option = builder().build();
    option.setValue(Color.ofRgb(0x00FFAA));
    Object serialized = option.serialize();

    ColorConfigOption fresh = builder().build();
    fresh.deserialize(serialized);
    assertEquals(Color.ofRgb(0x00FFAA), fresh.getPendingValue());
  }

  @Test
  void alphaRoundTripsWhenAllowed() {
    ColorConfigOption option = builder().allowAlpha().build();
    option.setValue(new Color(0x80FF0000));

    assertEquals("#80FF0000", option.serialize());

    ColorConfigOption fresh = builder().allowAlpha().build();
    fresh.deserialize("#80FF0000");
    assertEquals(new Color(0x80FF0000), fresh.getPendingValue());
  }

  @Test
  void alphaPinnedOpaqueWhenNotAllowed() {
    ColorConfigOption option = builder().build();
    option.deserialize("#80FF0000");

    assertEquals(Color.ofRgb(0xFF0000), option.getPendingValue());
  }

  @Test
  void lenientNumberDeserializesAsPackedColor() {
    ColorConfigOption option = builder().allowAlpha().build();

    option.deserialize(0xFF0000);
    assertEquals(Color.ofRgb(0xFF0000), option.getPendingValue(), "zero alpha bits read as plain RGB");

    option.deserialize(0x80FF0000);
    assertEquals(new Color(0x80FF0000), option.getPendingValue());
  }

  @Test
  void unparseableFallsBackToDefault() {
    ColorConfigOption option = builder().build();
    option.setValue(Color.ofRgb(0xAA00FF));

    option.deserialize("not-a-color");
    assertEquals(Color.ofRgb(0x123456), option.getPendingValue());

    option.deserialize(List.of(1, 2, 3));
    assertEquals(Color.ofRgb(0x123456), option.getPendingValue());
  }

  @Test
  void pendingValueAsStringIsHex() {
    ColorConfigOption option = builder().build();
    option.setValue(Color.ofRgb(0xABCDEF));

    assertEquals("#ABCDEF", option.getPendingValueAsString());
  }

  @Test
  void presetsDefaultToTheSixteenFormattingColors() {
    ColorConfigOption option = builder().build();

    assertEquals(16, option.getPresets().size());
    assertEquals(Color.ofRgb(0x000000), option.getPresets().get(0));
    assertEquals(Color.ofRgb(0xFFFFFF), option.getPresets().get(15));
  }

  @Test
  void presetsAreConsumerSuppliable() {
    List<Color> custom = List.of(Color.ofRgb(0x111111), Color.ofRgb(0x222222));
    ColorConfigOption option = builder().setPresets(custom).build();

    assertEquals(custom, option.getPresets());
  }
}
