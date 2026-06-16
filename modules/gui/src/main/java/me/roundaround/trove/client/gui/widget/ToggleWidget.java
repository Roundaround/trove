package me.roundaround.trove.client.gui.widget;

import me.roundaround.trove.client.gui.layout.linear.LinearLayoutWidget;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.widget.drawable.DrawableWidget;
import me.roundaround.trove.client.gui.widget.drawable.LabelWidget;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;
import java.util.function.Function;

public class ToggleWidget extends AbstractButton implements Layout {
  public static final int DEFAULT_CONTROL_WIDTH = 16;
  public static final int DEFAULT_CONTROL_HEIGHT = 12;
  public static final int DEFAULT_BAR_WIDTH = 10;

  private static final Identifier TEXTURE = Identifier.withDefaultNamespace("widget/slider");
  private static final Identifier HANDLE_TEXTURE = Identifier.withDefaultNamespace("widget/slider_handle");
  private static final Identifier HANDLE_HIGHLIGHTED_TEXTURE = Identifier.withDefaultNamespace(
      "widget/slider_handle_highlighted");

  private final Consumer<ToggleWidget> pressAction;
  private final Font font;
  private final Consumer<Boolean> valueChanged;
  private final ValueToTextMapper labelTextMapper;
  private final ValueToTextMapper valueTextMapper;
  private final LinearLayoutWidget layout;
  private final LabelWidget displayLabel;
  private final LabelWidget valueLabel;

  private boolean value;
  private int controlWidth;
  private int controlHeight;
  private int barWidth;
  private ValueToTextMapper tooltipTextMapper;

  protected ToggleWidget(
      int x,
      int y,
      int width,
      int height,
      Consumer<ToggleWidget> pressAction,
      Font font,
      ValueToTextMapper labelTextMapper,
      int controlWidth,
      int controlHeight,
      int barWidth,
      Consumer<Boolean> valueChanged,
      ValueToTextMapper valueTextMapper,
      ValueToTextMapper tooltipTextMapper,
      boolean initialValue,
      Consumer<LabelWidget.Builder> labelBuilderHook
  ) {
    super(x, y, width, height, labelTextMapper.apply(initialValue));

    this.pressAction = pressAction;
    this.font = font;
    this.labelTextMapper = labelTextMapper;

    this.controlWidth = controlWidth;
    this.controlHeight = controlHeight;
    this.barWidth = barWidth;

    this.valueChanged = valueChanged;
    this.valueTextMapper = valueTextMapper;
    this.tooltipTextMapper = tooltipTextMapper;

    this.value = initialValue;

    this.layout = LinearLayoutWidget.horizontal().spacing(GuiUtil.PADDING / 2).defaultOffAxisContentAlignCenter();
    this.displayLabel = this.layout.add(LabelWidget.builder(this.font, this.labelTextMapper.apply(this.value))
        .configure(labelBuilderHook)
        .overflowBehavior(LabelWidget.OverflowBehavior.SCROLL)
        .alignTextRight()
        .build());

    this.layout.add(new DrawableWidget() {
      @Override
      public int getWidth() {
        return ToggleWidget.this.controlWidth;
      }

      @Override
      public int getHeight() {
        return ToggleWidget.this.controlHeight;
      }

      @Override
      protected void extractWidgetRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        boolean value = ToggleWidget.this.value;
        int barWidth = ToggleWidget.this.barWidth;

        int offset = value ? this.getWidth() - barWidth : 0;

        context.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            TEXTURE,
            this.getX(),
            this.getY(),
            this.getWidth(),
            this.getHeight()
        );
        context.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            ToggleWidget.this.getHandleTexture(),
            this.getX() + offset,
            this.getY(),
            barWidth,
            this.getHeight()
        );
      }
    });

    if (this.valueTextMapper != null) {
      this.valueLabel = this.layout.add(LabelWidget.builder(this.font, this.valueTextMapper.apply(this.value))
          .configure(labelBuilderHook)
          .width(this.getValueWidth())
          .alignTextCenterX()
          .build());
    } else {
      this.valueLabel = null;
    }

    this.updateTexts();
  }

  @Override
  public void onPress(InputWithModifiers input) {
    if (this.pressAction != null) {
      this.pressAction.accept(this);
      return;
    }
    this.defaultOnPress();
  }

  protected void defaultOnPress() {
    boolean value = this.toggle();
    if (this.valueChanged != null) {
      this.valueChanged.accept(value);
    }
  }

  @Override
  protected void updateWidgetNarration(NarrationElementOutput builder) {
  }

  @Override
  protected void extractContents(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    this.isHovered = this.layout.getBounds().contains(mouseX, mouseY);
    this.layout.visitChildren((widget) -> {
      if (widget instanceof Renderable drawable) {
        drawable.extractRenderState(context, mouseX, mouseY, delta);
      }
    });
  }

  @Override
  public boolean isMouseOver(double mouseX, double mouseY) {
    return this.active && this.visible && this.layout.getBounds().contains(mouseX, mouseY);
  }

  @Override
  public void visitChildren(Consumer<LayoutElement> consumer) {
  }

  @Override
  public void removeChildren() {
    // The internal layout is driven by this widget, not exposed as a layout child; nothing to remove.
  }

  @Override
  public void arrangeElements() {
    if (this.valueTextMapper != null && this.valueLabel != null) {
      this.valueLabel.setWidth(this.getValueWidth());
    }

    if (this.width != 0) {
      int labelWidth = this.getWidth() - this.controlWidth - this.layout.getSpacing();
      if (this.valueLabel != null) {
        labelWidth -= this.valueLabel.getWidth() + this.layout.getSpacing();
      }
      this.displayLabel.setWidth(labelWidth);
    }

    this.layout.setPositionAndDimensions(this.getX(), this.getY(), this.getWidth(), this.getHeight());
    this.layout.arrangeElements();
  }

  @Override
  public int getWidth() {
    return this.width != 0 ? this.width : this.layout.getWidth();
  }

  @Override
  public int getHeight() {
    return this.height != 0 ? this.height : this.layout.getHeight();
  }

  public void matchTooltipWithLabel() {
    this.setTooltip(this.labelTextMapper);
  }

  public void setTooltip(ValueToTextMapper tooltipTextMapper) {
    this.tooltipTextMapper = tooltipTextMapper;
    this.updateTooltipText();
  }

  public boolean toggle() {
    this.setValue(!this.value);
    return this.value;
  }

  public void setValue(boolean value) {
    this.value = value;
    this.updateTexts();
  }

  public boolean getValue() {
    return this.value;
  }

  public void setPositionAndDimensions(int x, int y, int width, int height) {
    this.setRectangle(width, height, x, y);
  }

  public void setControlWidth(int controlWidth) {
    this.controlWidth = controlWidth;
  }

  public void setControlHeight(int controlHeight) {
    this.controlHeight = controlHeight;
  }

  public void setControlDimensions(int controlWidth, int controlHeight) {
    this.controlWidth = controlWidth;
    this.controlHeight = controlHeight;
  }

  public void setBarWidth(int barWidth) {
    this.barWidth = barWidth;
  }

  public void setControlSizes(int controlWidth, int controlHeight, int barWidth) {
    this.controlWidth = controlWidth;
    this.controlHeight = controlHeight;
    this.barWidth = barWidth;
  }

  protected void updateTexts() {
    this.updateLabelText();
    this.updateValueText();
    this.updateTooltipText();
  }

  protected void updateLabelText() {
    Component text = this.labelTextMapper.apply(this.value);
    this.setMessage(text);
    this.displayLabel.setText(text);
  }

  protected void updateValueText() {
    if (this.valueLabel == null || this.valueTextMapper == null) {
      return;
    }
    this.valueLabel.setText(this.valueTextMapper.apply(this.value));
  }

  protected void updateTooltipText() {
    if (this.tooltipTextMapper != null) {
      this.setTooltip(Tooltip.create(this.tooltipTextMapper.apply(this.value)));
    } else {
      this.setTooltip((Tooltip) null);
    }
  }

  protected int getValueWidth() {
    return Math.max(
        this.font.width(this.valueTextMapper.apply(true)),
        this.font.width(this.valueTextMapper.apply(false))
    ) + LabelWidget.PADDING.getHorizontal();
  }

  protected Identifier getHandleTexture() {
    if (this.isFocused() || this.isHovered) {
      return HANDLE_HIGHLIGHTED_TEXTURE;
    }
    return HANDLE_TEXTURE;
  }

  public static Builder onOffBuilder(Font font, ValueToTextMapper labelTextMapper) {
    return new Builder(font, labelTextMapper).showValue(ValueToTextMapper.onOff());
  }

  public static Builder yesNoBuilder(Font font, ValueToTextMapper labelTextMapper) {
    return new Builder(font, labelTextMapper).showValue(ValueToTextMapper.yesNo());
  }

  public static Builder enabledDisabledBuilder(Font font, ValueToTextMapper labelTextMapper, String modId) {
    return new Builder(font, labelTextMapper).showValue(ValueToTextMapper.enabledDisabled(modId));
  }

  public interface ValueToTextMapper extends Function<Boolean, Component> {
    static ValueToTextMapper onOff() {
      return (value) -> value ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
    }

    static ValueToTextMapper yesNo() {
      return (value) -> value ? CommonComponents.GUI_YES : CommonComponents.GUI_NO;
    }

    static ValueToTextMapper enabledDisabled(String modId) {
      return (value) -> value ?
          Component.translatable(modId + ".trove.toggle.enabled") :
          Component.translatable(modId + ".trove.toggle.disabled");
    }
  }

  public static class Builder {
    private final Font font;
    private final ValueToTextMapper labelTextMapper;

    private int x = 0;
    private int y = 0;
    private int width = 0;
    private int height = 0;
    private int controlWidth = DEFAULT_CONTROL_WIDTH;
    private int controlHeight = DEFAULT_CONTROL_HEIGHT;
    private int barWidth = DEFAULT_BAR_WIDTH;
    private Consumer<ToggleWidget> pressAction = null;
    private Consumer<Boolean> valueChanged = null;
    private ValueToTextMapper valueTextMapper = null;
    private ValueToTextMapper tooltipTextMapper = null;
    private boolean initialValue = false;
    private Consumer<LabelWidget.Builder> labelBackground = null;
    private Consumer<LabelWidget.Builder> labelShadow = null;
    private Consumer<LabelWidget.Builder> labelColor = null;
    private Consumer<LabelWidget.Builder> labelBgColor = null;

    private Builder(Font font, ValueToTextMapper labelTextMapper) {
      this.font = font;
      this.labelTextMapper = labelTextMapper;
    }

    public Builder setX(int x) {
      this.x = x;
      return this;
    }

    public Builder setY(int y) {
      this.y = y;
      return this;
    }

    public Builder setPosition(int x, int y) {
      this.x = x;
      this.y = y;
      return this;
    }

    public Builder setWidth(int width) {
      this.width = width;
      return this;
    }

    public Builder setHeight(int height) {
      this.height = height;
      return this;
    }

    public Builder setDimensions(int width, int height) {
      this.width = width;
      this.height = height;
      return this;
    }

    public Builder setPositionAndDimensions(int x, int y, int width, int height) {
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
      return this;
    }

    public Builder setControlWidth(int controlWidth) {
      this.controlWidth = controlWidth;
      return this;
    }

    public Builder setControlHeight(int controlHeight) {
      this.controlHeight = controlHeight;
      return this;
    }

    public Builder setControlDimensions(int controlWidth, int controlHeight) {
      this.controlWidth = controlWidth;
      this.controlHeight = controlHeight;
      return this;
    }

    public Builder setBarWidth(int barWidth) {
      this.barWidth = barWidth;
      return this;
    }

    public Builder setControlSizes(int controlWidth, int controlHeight, int barWidth) {
      this.controlWidth = controlWidth;
      this.controlHeight = controlHeight;
      this.barWidth = barWidth;
      return this;
    }

    public Builder onPress(Consumer<ToggleWidget> pressAction) {
      this.pressAction = pressAction;
      return this;
    }

    public Builder onChange(Consumer<Boolean> valueChanged) {
      this.valueChanged = valueChanged;
      return this;
    }

    public Builder showValue(ValueToTextMapper valueTextMapper) {
      this.valueTextMapper = valueTextMapper;
      return this;
    }

    public Builder initially(boolean initialValue) {
      this.initialValue = initialValue;
      return this;
    }

    public Builder setTooltip(Component tooltip) {
      this.tooltipTextMapper = (value) -> tooltip;
      return this;
    }

    public Builder setTooltip(ValueToTextMapper tooltipTextMapper) {
      this.tooltipTextMapper = tooltipTextMapper;
      return this;
    }

    public Builder matchTooltipToLabel() {
      this.tooltipTextMapper = this.labelTextMapper;
      return this;
    }

    public Builder labelBackground(boolean labelBackground) {
      this.labelBackground = (builder) -> builder.background(labelBackground);
      return this;
    }

    public Builder labelShadow(boolean labelShadow) {
      this.labelShadow = (builder) -> builder.shadow(labelShadow);
      return this;
    }

    public Builder labelColor(int labelColor) {
      this.labelColor = (builder) -> builder.color(labelColor);
      return this;
    }

    public Builder labelBgColor(int labelBgColor) {
      this.labelBgColor = (builder) -> builder.bgColor(labelBgColor);
      return this;
    }

    private Consumer<LabelWidget.Builder> consolidateLabelBuilderHook() {
      return (builder) -> {
        if (this.labelBackground != null) {
          this.labelBackground.accept(builder);
        }
        if (this.labelShadow != null) {
          this.labelShadow.accept(builder);
        }
        if (this.labelColor != null) {
          this.labelColor.accept(builder);
        }
        if (this.labelBgColor != null) {
          this.labelBgColor.accept(builder);
        }
      };
    }

    public ToggleWidget build() {
      return new ToggleWidget(
          this.x,
          this.y,
          this.width,
          this.height,
          this.pressAction,
          this.font,
          this.labelTextMapper,
          this.controlWidth,
          this.controlHeight,
          this.barWidth,
          this.valueChanged,
          this.valueTextMapper,
          this.tooltipTextMapper,
          this.initialValue,
          this.consolidateLabelBuilderHook()
      );
    }
  }
}
