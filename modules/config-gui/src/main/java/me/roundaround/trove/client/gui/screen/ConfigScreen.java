package me.roundaround.trove.client.gui.screen;

import java.util.ArrayList;
import java.util.List;

import me.roundaround.trove.client.gui.layout.screen.ThreeSectionLayoutWidget;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.widget.config.ConfigListWidget;
import me.roundaround.trove.client.gui.widget.config.Control;
import me.roundaround.trove.client.gui.widget.drawable.LabelWidget;
import me.roundaround.trove.config.manage.ModConfig;
import me.roundaround.trove.observable.Subscription;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

public class ConfigScreen extends Screen {
  protected final ThreeSectionLayoutWidget layout = new ThreeSectionLayoutWidget(this);

  protected final Screen parent;
  protected final String modId;
  protected final double prevScrollAmount;
  protected final ArrayList<ModConfig> configs = new ArrayList<>();
  protected final ArrayList<Subscription> subscriptions = new ArrayList<>();

  protected ConfigListWidget configListWidget;
  protected Button doneButton;
  protected CloseAction closeAction = CloseAction.NOOP;
  protected Component readOnlyNotice = null;

  public ConfigScreen(Screen parent, String modId, ModConfig... configs) {
    this(Component.translatable(modId + ".config.title"), parent, modId, configs);
  }

  public ConfigScreen(Screen parent, String modId, Iterable<ModConfig> configs) {
    this(Component.translatable(modId + ".config.title"), parent, modId, configs);
  }

  public ConfigScreen(Component title, Screen parent, String modId, ModConfig... configs) {
    this(title, parent, modId, List.of(configs));
  }

  public ConfigScreen(Component title, Screen parent, String modId, Iterable<ModConfig> configs) {
    this(title, parent, modId, configs, 0);
  }

  protected ConfigScreen(Component title, Screen parent, String modId, Iterable<ModConfig> configs, double scrollAmount) {
    super(title);
    this.parent = parent;
    this.modId = modId;
    this.prevScrollAmount = scrollAmount;

    for (ModConfig config : configs) {
      if (config.isReady()) {
        this.configs.add(config);
      }
    }
  }

  public String getModId() {
    return this.modId;
  }

  public ConfigScreen copy() {
    ConfigScreen copy = new ConfigScreen(
        this.getTitle(), this.parent, this.modId, this.configs, this.configListWidget.getScrollAmount());
    copy.readOnlyNotice = this.readOnlyNotice;
    return copy;
  }

  /**
   * Puts this screen into read-only mode: every control renders in its
   * disabled state, the footer collapses to a single Done button, no store
   * writes happen on close, and {@code notice} is shown under the title.
   * Call before the screen is displayed.
   */
  public ConfigScreen readOnly(Component notice) {
    this.readOnlyNotice = notice;
    return this;
  }

  /** Read-only mode with the default "cannot be changed" notice. */
  public ConfigScreen readOnly() {
    return this.readOnly(Component.translatable(this.modId + ".trove.config.read_only"));
  }

  public boolean isReadOnly() {
    return this.readOnlyNotice != null;
  }

  @Override
  protected void init() {
    this.initHeader();
    this.initBody();
    this.initFooter();
    if (this.isReadOnly()) {
      this.applyReadOnly();
    } else {
      this.wireSaveButtonValidity();
    }

    this.layout.visitWidgets(this::addRenderableWidget);
    this.repositionElements();
  }

  protected void initHeader() {
    this.layout.addHeader(this.font, this.title);
    if (this.isReadOnly()) {
      this.layout.addHeader(LabelWidget.builder(this.font, this.readOnlyNotice)
          .alignTextCenterX()
          .alignTextCenterY()
          .color(GuiUtil.genColorInt(0.7f, 0.7f, 0.7f))
          .hideBackground()
          .showShadow()
          .build());
    }
  }

  protected void initBody() {
    this.configListWidget = this.layout.addBody(
        new ConfigListWidget(this.minecraft, this.layout, this.modId, this.configs), (parent, self) -> {
          self.setRectangle(parent.getWidth(), parent.getHeight(), parent.getX(), parent.getY());
        });
    this.configListWidget.setScrollAmount(this.prevScrollAmount);
    this.subscriptions.addAll(this.configListWidget.collectSubscriptions());
  }

  protected void initFooter() {
    if (this.isReadOnly()) {
      this.layout.addFooter(Button.builder(CommonComponents.GUI_DONE, (button) -> this.onClose()).build());
      return;
    }
    this.layout.addFooter(Button.builder(CommonComponents.GUI_CANCEL, (button) -> this.cancel()).build());
    this.doneButton = Button.builder(CommonComponents.GUI_DONE, (button) -> this.done()).build();
    this.layout.addFooter(this.doneButton);
  }

  /** Force every option control into its disabled presentation. */
  protected void applyReadOnly() {
    this.configListWidget.forEachEntry((entry) -> {
      if (entry instanceof ConfigListWidget.OptionEntry<?, ?> optionEntry) {
        optionEntry.getControl().setForcedDisabled(true);
      }
    });
  }

  /**
   * Wire the save button's {@code active} flag to the aggregate validity of
   * every contained {@link Control}. A change in any control's validity fires
   * the subscription and recomputes the {@code allMatch(Control::isValid)}
   * aggregate. When the list is empty (no option controls on screen)
   * the save button is left enabled, matching the previous behavior.
   */
  protected void wireSaveButtonValidity() {
    List<Control<?, ?>> controls = new ArrayList<>();
    this.configListWidget.forEachEntry((entry) -> {
      if (entry instanceof ConfigListWidget.OptionEntry<?, ?> optionEntry) {
        controls.add(optionEntry.getControl());
      }
    });
    if (controls.isEmpty()) {
      return;
    }
    Runnable refresh = () -> this.doneButton.active = controls.stream().allMatch(Control::isValid);
    for (Control<?, ?> control : controls) {
      this.subscriptions.add(control.validObservable().subscribe(refresh::run));
    }
  }

  @Override
  protected void repositionElements() {
    this.layout.arrangeElements();
  }

  @Override
  public void onClose() {
    GuiUtil.setScreen(this.parent);
  }

  @Override
  public void removed() {
    this.subscriptions.forEach(Subscription::close);
    this.subscriptions.clear();

    this.configs.forEach((config) -> {
      this.closeAction.run(config);
    });
  }

  @Override
  public void tick() {
    this.configListWidget.tick();
  }

  protected void cancel() {
    this.closeAction = ModConfig::readFromStore;
    this.onClose();
  }

  protected void done() {
    this.closeAction = ModConfig::writeToStore;
    this.onClose();
  }

  @FunctionalInterface
  protected interface CloseAction {
    CloseAction NOOP = (config) -> {
    };

    void run(ModConfig config);
  }
}
