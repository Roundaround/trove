package me.roundaround.trove.client.gui.widget;

import me.roundaround.trove.client.gui.util.IntRect;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.CommonColors;

import java.util.Objects;

public class ImageButtonWidget extends Button {
  protected Identifier texture;
  protected int imageWidth;
  protected int imageHeight;
  protected IntRect imageBounds = IntRect.zero();
  protected boolean inBatchUpdate = false;

  public ImageButtonWidget(
      Component message,
      Button.OnPress pressAction,
      Identifier texture,
      int imageWidth,
      int imageHeight
  ) {
    this(message, pressAction, texture, imageWidth, imageHeight, true);
  }

  public ImageButtonWidget(
      Component message,
      Button.OnPress pressAction,
      Identifier texture,
      int imageWidth,
      int imageHeight,
      boolean immediatelyCalculateBounds
  ) {
    super(0, 0, 0, 0, message, pressAction, DEFAULT_NARRATION);
    if (!Objects.equals(message, Component.empty())) {
      this.setTooltip(Tooltip.create(message));
    }
    this.texture = texture;
    this.imageWidth = imageWidth <= 0 ? 32 : imageWidth;
    this.imageHeight = imageHeight <= 0 ? 32 : imageHeight;
    if (immediatelyCalculateBounds) {
      this.calculateBounds();
    }
  }

  public void batchUpdates(Runnable runnable) {
    this.inBatchUpdate = true;
    try {
      runnable.run();
    } finally {
      this.inBatchUpdate = false;
      this.calculateBounds();
    }
  }

  @Override
  public void setX(int x) {
    super.setX(x);
    this.calculateBounds();
  }

  @Override
  public void setY(int y) {
    super.setY(y);
    this.calculateBounds();
  }

  @Override
  public void setWidth(int width) {
    super.setWidth(width);
    this.calculateBounds();
  }

  @Override
  public void setHeight(int height) {
    super.setHeight(height);
    this.calculateBounds();
  }

  @Override
  public void setSize(int width, int height) {
    super.setSize(width, height);
    this.calculateBounds();
  }

  public void setTexture(Identifier texture, int imageWidth, int imageHeight) {
    this.texture = texture;
    this.imageWidth = imageWidth <= 0 ? 32 : imageWidth;
    this.imageHeight = imageHeight <= 0 ? 32 : imageHeight;
    this.calculateBounds();
  }

  public void calculateBounds() {
    if (this.inBatchUpdate || !this.visible) {
      return;
    }

    int width = this.getWidth() - 2;
    int height = this.getHeight() - 2;
    int x = this.getX() + 1;
    int y = this.getY() + 1;

    float scale = Math.min((float) this.getWidth() / this.imageWidth, (float) this.getHeight() / this.imageHeight);
    int scaledWidth = Math.round(scale * this.imageWidth);
    int scaledHeight = Math.round(scale * this.imageHeight);

    this.imageBounds = IntRect.byDimensions(
        x + (width - scaledWidth) / 2,
        y + (height - scaledHeight) / 2,
        scaledWidth,
        scaledHeight
    );
  }

  @Override
  public boolean isMouseOver(double mouseX, double mouseY) {
    return this.visible && this.imageBounds.contains(mouseX, mouseY);
  }

  @Override
  public void extractContents(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    this.isHovered = this.isHovered && this.imageBounds.contains(mouseX, mouseY);

    context.fill(
        this.imageBounds.left() - 1,
        this.imageBounds.top() - 1,
        this.imageBounds.right() + 1,
        this.imageBounds.bottom() + 1,
        this.active && (this.isHovered || this.isFocused()) ? CommonColors.WHITE : CommonColors.BLACK
    );
    context.blit(
        RenderPipelines.GUI_TEXTURED,
        this.texture,
        this.imageBounds.left(),
        this.imageBounds.top(),
        0,
        0,
        this.imageBounds.getWidth(),
        this.imageBounds.getHeight(),
        this.imageWidth,
        this.imageHeight,
        this.imageWidth,
        this.imageHeight
    );
  }
}
