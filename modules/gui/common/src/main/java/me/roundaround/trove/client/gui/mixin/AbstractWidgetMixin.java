package me.roundaround.trove.client.gui.mixin;

import me.roundaround.trove.client.gui.widget.LayoutElementExt;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;

// Universal SpongePowered Mixin — both Fabric and NeoForge consume the same bytecode.
// Pairs with the InjectedInterface annotation on LayoutElementExt: SpongePowered
// Mixin sees `implements LayoutElementExt` on the targeting type and inserts the
// interface into AbstractWidget's runtime declaration. Default methods on
// LayoutElementExt then become callable on every AbstractWidget instance.
//
// Single target by design: Allay's source-tree scan behind updateInterfaceInjections
// captures one target per Mixin annotation. AbstractWidget is the natural choice —
// every vanilla button / edit box / slider extends it, and Trove's DrawableWidget
// chain does too. Layouts (LinearLayout, GridLayout, etc.) implement LayoutElement
// directly and do not pick up the helpers via this mixin.
@Mixin(AbstractWidget.class)
public abstract class AbstractWidgetMixin implements LayoutElementExt {
}
