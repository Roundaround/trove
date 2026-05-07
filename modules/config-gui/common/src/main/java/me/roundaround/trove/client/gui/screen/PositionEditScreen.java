package me.roundaround.trove.client.gui.screen;

import me.roundaround.trove.client.gui.icon.BuiltinIcon;
import me.roundaround.trove.client.gui.layout.linear.LinearLayoutWidget;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.widget.IconButtonWidget;
import me.roundaround.trove.client.gui.widget.drawable.CrosshairWidget;
import me.roundaround.trove.config.option.PositionConfigOption;
import me.roundaround.trove.config.value.Position;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public abstract class PositionEditScreen extends ConfigOptionSubScreen<Position, PositionConfigOption> {
  protected static final int CROSSHAIR_SIZE = 9;

  protected final Component helpMoveSingleText;
  protected final Component helpMoveMultiText;

  protected LinearLayoutWidget bottomRight;
  protected LinearLayoutWidget mover;
  protected boolean hasShiftDown = false;

  protected PositionEditScreen(Component title, ConfigScreen parent, PositionConfigOption configOption) {
    super(title, parent, configOption);

    this.helpMoveSingleText = Component.translatable(this.modId + ".trove.help.position.single");
    this.helpMoveMultiText = Component.translatable(this.modId + ".trove.help.position.multi");
  }

  @Override
  protected void initElements() {
    this.bottomRight = LinearLayoutWidget.vertical()
        .spacing(GuiUtil.PADDING)
        .defaultOffAxisContentAlignCenter()
        .alignSelfRight()
        .alignSelfBottom();
    super.placeActionRow(this.bottomRight);

    this.mover = this.createMover();
    this.placeMover(this.mover);

    super.initElements();
  }

  @Override
  public boolean keyPressed(KeyEvent input) {
    this.hasShiftDown = input.hasShiftDown();

    Position.Direction direction = switch (input.input()) {
      case GLFW.GLFW_KEY_UP -> Position.Direction.UP;
      case GLFW.GLFW_KEY_DOWN -> Position.Direction.DOWN;
      case GLFW.GLFW_KEY_LEFT -> Position.Direction.LEFT;
      case GLFW.GLFW_KEY_RIGHT -> Position.Direction.RIGHT;
      default -> null;
    };

    if (direction == null) {
      return super.keyPressed(input);
    }

    GuiUtil.playClickSound();
    this.move(direction);
    return true;
  }

  @Override
  protected List<Component> getHelpLong() {
    ArrayList<Component> full = new ArrayList<>();
    full.add(this.helpMoveSingleText);
    full.add(this.helpMoveMultiText);
    full.addAll(super.getHelpLong());
    return full;
  }

  protected int getMoveAmount(Position.Direction direction) {
    return this.hasShiftDown ? this.getLargeMoveAmount(direction) : this.getSmallMoveAmount(direction);
  }

  protected int getSmallMoveAmount(Position.Direction direction) {
    return 1;
  }

  protected int getLargeMoveAmount(Position.Direction direction) {
    return 8;
  }

  protected void move(Position.Direction direction) {
    this.setValue(this.getValue().moved(direction, this.getMoveAmount(direction)));
  }

  protected void moveUp() {
    this.move(Position.Direction.UP);
  }

  protected void moveDown() {
    this.move(Position.Direction.DOWN);
  }

  protected void moveLeft() {
    this.move(Position.Direction.LEFT);
  }

  protected void moveRight() {
    this.move(Position.Direction.RIGHT);
  }

  protected LinearLayoutWidget createMover() {
    LinearLayoutWidget mover = LinearLayoutWidget.vertical()
        .spacing(GuiUtil.PADDING)
        .defaultOffAxisContentAlignCenter();

    mover.add(IconButtonWidget.builder(BuiltinIcon.UP_13, this.modId)
        .dimensions(IconButtonWidget.SIZE_M)
        .messageAndTooltip(Component.translatable(this.modId + ".trove.up.tooltip"))
        .onPress((button) -> this.moveUp())
        .build());

    LinearLayoutWidget centerRow = LinearLayoutWidget.horizontal()
        .spacing(GuiUtil.PADDING)
        .defaultOffAxisContentAlignCenter();
    centerRow.add(IconButtonWidget.builder(BuiltinIcon.LEFT_13, this.modId)
        .dimensions(IconButtonWidget.SIZE_M)
        .messageAndTooltip(Component.translatable(this.modId + ".trove.left.tooltip"))
        .onPress((button) -> this.moveLeft())
        .build());
    centerRow.add(new CrosshairWidget(1, 1, 3, GuiUtil.CROSSHAIR_COLOR));
    centerRow.add(IconButtonWidget.builder(BuiltinIcon.RIGHT_13, this.modId)
        .dimensions(IconButtonWidget.SIZE_M)
        .messageAndTooltip(Component.translatable(this.modId + ".trove.right.tooltip"))
        .onPress((button) -> this.moveRight())
        .build());
    mover.add(centerRow);

    mover.add(IconButtonWidget.builder(BuiltinIcon.DOWN_13, this.modId)
        .dimensions(IconButtonWidget.SIZE_M)
        .messageAndTooltip(Component.translatable(this.modId + ".trove.down.tooltip"))
        .onPress((button) -> this.moveDown())
        .build());

    return mover;
  }

  protected void placeMover(LinearLayoutWidget mover) {
    this.bottomRight.add(mover);
  }

  @Override
  protected void placeActionRow(LinearLayoutWidget actionRow) {
    this.bottomRight.add(actionRow);
  }
}
