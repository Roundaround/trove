package me.roundaround.trove.client.gui.widget;

import me.roundaround.trove.client.gui.layout.screen.ThreeSectionLayoutWidget;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.widget.drawable.LabelWidget;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

// Loader-neutral port of Custom Paintings' VersionStamp. The original resolved
// the running mod's version through FabricLoader.getModContainer; here the
// caller passes their own version string (typically from the Allay-generated
// Constants.MOD_VERSION), keeping the helper free of loader-specific APIs.
public final class VersionStamp {
  private VersionStamp() {
  }

  public static LabelWidget create(Font font, ThreeSectionLayoutWidget layout, String version) {
    if (version == null || version.isEmpty()) {
      return null;
    }
    Component text = Component.nullToEmpty("v" + version);
    return layout.addNonPositioned(LabelWidget.builder(font, text)
        .hideBackground()
        .showShadow()
        .alignSelfRight()
        .alignSelfTop()
        .alignTextRight()
        .build(), (parent, self) -> self.setPosition(layout.getWidth() - GuiUtil.PADDING, GuiUtil.PADDING));
  }
}
