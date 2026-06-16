package me.roundaround.trove.client.gui.widget.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import me.roundaround.trove.client.gui.icon.BuiltinIcon;
import me.roundaround.trove.client.gui.layout.linear.LinearLayoutWidget;
import me.roundaround.trove.client.gui.layout.screen.ThreeSectionLayoutWidget;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.widget.IconButtonWidget;
import me.roundaround.trove.client.gui.widget.ParentElementEntryListWidget;
import me.roundaround.trove.client.gui.widget.TooltipWidget;
import me.roundaround.trove.client.gui.widget.drawable.LabelWidget;
import me.roundaround.trove.config.manage.ModConfig;
import me.roundaround.trove.config.option.ConfigOption;
import me.roundaround.trove.config.panic.IllegalStatePanic;
import me.roundaround.trove.config.panic.Panic;
import me.roundaround.trove.observable.Observable;
import me.roundaround.trove.observable.Subscription;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

public class ConfigListWidget extends ParentElementEntryListWidget<ConfigListWidget.Entry> {
  protected final String modId;
  protected final ArrayList<Subscription> subscriptions = new ArrayList<>();

  public ConfigListWidget(
      Minecraft client, ThreeSectionLayoutWidget layout, String modId, List<ModConfig> configs) {
    super(client, layout);

    this.modId = modId;

    List<UnwrappedModConfig> validConfigs = configs.stream()
        .map(UnwrappedModConfig::unwrap)
        .filter(UnwrappedModConfig::hasOptions)
        .toList();

    validConfigs.forEach((config) -> {
      if (validConfigs.size() > 1) {
        this.addConfigEntry(config.label());
      }

      config.optionsByGroup().forEach((group, options) -> {
        if (group != null && !group.isBlank()) {
          this.addGroupEntry(group);
        }
        options.forEach(this::addOptionEntry);
      });
    });
  }

  protected void addConfigEntry(Component label) {
    this.addEntry(
        (index, left, top, width) -> new ConfigEntry(this.client.font, label, index, left, top, width));
  }

  protected void addGroupEntry(String group) {
    this.addEntry((index, left, top, width) -> new GroupEntry(this.client.font,
        Component.translatable(this.modId + "." + group + ".title"), index, left, top, width));
  }

  protected void addOptionEntry(ConfigOption<?> option) {
    if (!option.hasGuiControl()) {
      return;
    }

    this.addEntry((index, left, top, width) -> {
      try {
        OptionEntry<?, ?> optionEntry = new OptionEntry<>(this.client, option, index, left, top, width);
        this.subscriptions.addAll(optionEntry.initSubscriptions());
        return optionEntry;
      } catch (ControlRegistry.NotRegisteredException e) {
        Panic.panic(new IllegalStatePanic(String.format("Failed to create control for config option: %s", option), e));
        return null;
      }
    });
  }

  public List<Subscription> collectSubscriptions() {
    List<Subscription> copy = List.copyOf(this.subscriptions);
    this.subscriptions.clear();
    return copy;
  }

  public void tick() {
    this.forEachEntry(Entry::tick);
  }

  public abstract static class Entry extends ParentElementEntryListWidget.Entry {
    protected Entry(int index, int left, int top, int width, int contentHeight) {
      super(index, left, top, width, contentHeight);
    }

    public void tick() {
    }
  }

  public static class ConfigEntry extends Entry {
    protected static final int HEIGHT = 20 + GuiUtil.PADDING;

    protected final LabelWidget label;

    protected ConfigEntry(
        Font font, Component label, int index, int left, int top, int width) {
      super(index, left, top, width, HEIGHT);

      this.setMarginY(DEFAULT_MARGIN.getVertical() + GuiUtil.PADDING);

      this.label = LabelWidget.builder(font, label)
          .alignTextCenterX()
          .alignTextCenterY()
          .overflowBehavior(LabelWidget.OverflowBehavior.SCROLL)
          .showShadow()
          .hideBackground()
          .build();

      this.addDrawable(this.label);
    }

    @Override
    public void arrangeElements() {
      this.label.batchUpdates(() -> {
        this.label.setPosition(this.getContentLeft(), this.getContentTop());
        this.label.setSize(this.getContentWidth(), this.getContentHeight());
      });

      super.arrangeElements();
    }

    @Override
    protected void renderBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
      renderRowShade(context, this.getContentLeft(), this.getContentTop(), this.getContentRight(),
          this.getContentBottom(), DEFAULT_SHADE_FADE_WIDTH * 3, DEFAULT_SHADE_STRENGTH_STRONG);
    }
  }

  public static class GroupEntry extends Entry {
    protected static final int HEIGHT = 20 + GuiUtil.PADDING / 2;

    protected final LabelWidget label;

    protected GroupEntry(
        Font font, Component label, int index, int left, int top, int width) {
      super(index, left, top, width, HEIGHT);

      this.setMarginY(DEFAULT_MARGIN.getVertical());

      this.label = LabelWidget.builder(font, label)
          .alignTextCenterX()
          .alignTextCenterY()
          .overflowBehavior(LabelWidget.OverflowBehavior.SCROLL)
          .showShadow()
          .hideBackground()
          .build();

      this.addDrawableChild(this.label);
    }

    @Override
    public void arrangeElements() {
      this.label.batchUpdates(() -> {
        this.label.setPosition(this.getContentLeft(), this.getContentTop());
        this.label.setSize(this.getContentWidth(), this.getContentHeight());
      });

      super.arrangeElements();
    }

    @Override
    protected void renderBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
      renderRowShade(context, this.getContentLeft(), this.getContentTop(), this.getContentRight(),
          this.getContentBottom(), DEFAULT_SHADE_FADE_WIDTH, DEFAULT_SHADE_STRENGTH);
    }
  }

  public static class OptionEntry<D, O extends ConfigOption<D>> extends Entry {
    protected static final int HEIGHT = 20;
    protected static final int CONTROL_MIN_WIDTH = 100;

    protected final O option;
    protected final TooltipWidget tooltip;
    protected final LinearLayoutWidget layout;
    protected final LabelWidget label;
    protected final Control<D, O> control;
    protected final IconButtonWidget resetButton;

    protected OptionEntry(Minecraft client, O option, int index, int left, int top, int width)
        throws ControlRegistry.NotRegisteredException {
      super(index, left, top, width, HEIGHT);

      this.option = option;

      this.tooltip = this.addDrawable(
          new TooltipWidget(buildTooltipLines(option, (key) -> Language.getInstance().has(key))));

      this.layout = LinearLayoutWidget.horizontal(
          this.getContentLeft(), this.getContentTop(), this.getContentWidth(), this.getContentHeight())
          .spacing(GuiUtil.PADDING)
          .defaultOffAxisContentAlignCenter();

      this.label = LabelWidget.builder(client.font, option.getLabel())
          .alignTextLeft()
          .alignTextCenterY()
          .overflowBehavior(LabelWidget.OverflowBehavior.WRAP)
          .maxLines(2)
          .showShadow()
          .hideBackground()
          .build();
      this.layout.add(this.label, (parent, self) -> {
        self.setSize(this.getLabelWidth(parent), this.getContentHeight());
      });

      this.control = ControlRegistry.getControlFactory(option)
          .create(client, option, this.getControlWidth(this.layout), this.getContentHeight());
      this.layout.add(this.control, (parent, self) -> {
        self.setDimensions(this.getControlWidth(parent), this.getContentHeight());
      });

      this.resetButton = IconButtonWidget.builder(BuiltinIcon.UNDO_18, this.getOption().getModId())
          .vanillaSize()
          .messageAndTooltip(Component.translatable(this.getOption().getModId() + ".trove.reset.tooltip"))
          .onPress((button) -> this.getOption().setDefault())
          .build();
      this.layout.add(this.resetButton);

      this.addLayout(this.layout, (self) -> {
        self.setPositionAndDimensions(
            this.getContentLeft(), this.getContentTop(), this.getContentWidth(), this.getContentHeight());
      });
      this.layout.visitWidgets(this::addDrawableChild);
    }

    /**
     * Build the ordered list of tooltip lines for an option's row. Pure and
     * key-lookup-free so it can be unit-tested in a plain JVM: the caller injects
     * the key-existence probe (production uses {@code Language.getInstance()::has},
     * since MC 26.2 dropped {@code I18n.exists}).
     *
     * <p>Ordering: label first, the description in the middle, the grey path
     * last. Description precedence:
     * <ol>
     *   <li>An explicit {@link ConfigOption#getDescription()} component is shown
     *       unconditionally.</li>
     *   <li>Otherwise the derived {@code .tooltip} key
     *       ({@link ConfigOption#getDefaultDescriptionKey()}) is shown only if
     *       {@code keyExists} reports it resolves — no raw-key leak.</li>
     *   <li>Otherwise no description line is added (the row keeps the original
     *       label + grey path).</li>
     * </ol>
     */
    static List<Component> buildTooltipLines(ConfigOption<?> option, Predicate<String> keyExists) {
      ArrayList<Component> lines = new ArrayList<>();
      lines.add(option.getLabel());

      Component description = option.getDescription();
      if (description != null) {
        lines.add(description);
      } else {
        String key = option.getDefaultDescriptionKey();
        if (keyExists.test(key)) {
          lines.add(Component.translatable(key));
        }
      }

      lines.add(Component.literal(option.getPath().toString()).withStyle(ChatFormatting.GRAY));
      return lines;
    }

    public O getOption() {
      return this.option;
    }

    public Control<D, O> getControl() {
      return this.control;
    }

    public List<Subscription> initSubscriptions() {
      return List.of(this.control.initSubscriptions(),
          Observable.subscribeAll(this.option.isPendingDefault, this.option.isDisabled,
              (isPendingDefault, isDisabled) -> {
                this.resetButton.active = !isPendingDefault && !isDisabled;
              }));
    }

    private int getLabelWidth(LinearLayoutWidget layout) {
      return layout.getWidth() - 2 * layout.getSpacing() - this.getControlWidth(layout) - IconButtonWidget.SIZE_V;
    }

    private int getControlWidth(LinearLayoutWidget layout) {
      return Math.max(CONTROL_MIN_WIDTH, Math.round(layout.getWidth() * 0.3f));
    }

    @Override
    public void arrangeElements() {
      super.arrangeElements();
      this.tooltip.setDimensionsAndPosition(this.label.getWidth(), this.label.getHeight(), this.label.getX(),
          this.label.getY());
    }

    @Override
    public void tick() {
      this.control.tick();
    }
  }

  private record UnwrappedModConfig(Component label, Map<String, List<ConfigOption<?>>> optionsByGroup) {
    static UnwrappedModConfig unwrap(ModConfig config) {
      return new UnwrappedModConfig(config.getLabel(), config.getByGroupWithGuiControl());
    }

    boolean hasOptions() {
      return !this.optionsByGroup.isEmpty();
    }
  }
}
