package me.roundaround.trove.client.gui.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

// Universal SpongePowered Mixin — both Fabric and NeoForge consume the same bytecode.
// Trove ships this in the loader-neutral `me.roundaround.trove.client.gui.mixin`
// package and registers it in both `trove-fabric-gui.mixins.json` and
// `trove-neoforge-gui.mixins.json`.
//
// `getScissorStack()` is intentionally absent: `GuiGraphicsExtractor.ScissorStack`
// is package-private in MC 26.1, so a Mixin `@Accessor` returning that type would
// fail to compile against the deobfuscated game JAR. `GuiUtil.peekScissor(...)`
// reaches the same data via cached reflection — see that method for the rationale.
@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorAccessor {
  @Accessor
  GuiRenderState getGuiRenderState();

  @Invoker
  void invokeInnerBlit(
      RenderPipeline pipeline,
      Identifier sprite,
      int x1,
      int x2,
      int y1,
      int y2,
      float u1,
      float u2,
      float v1,
      float v2,
      int color);

  @Invoker
  void invokeBlitSprite(
      RenderPipeline pipeline,
      TextureAtlasSprite sprite,
      int textureWidth,
      int textureHeight,
      int u,
      int v,
      int x,
      int y,
      int width,
      int height,
      int color);

  @Invoker
  void invokeBlitNineSlicedSprite(
      RenderPipeline pipeline,
      TextureAtlasSprite sprite,
      GuiSpriteScaling.NineSlice nineSlice,
      int x,
      int y,
      int width,
      int height,
      int color);
}
