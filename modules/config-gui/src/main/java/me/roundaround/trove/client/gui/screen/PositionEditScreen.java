package me.roundaround.trove.client.gui.screen;

import com.mojang.blaze3d.platform.InputConstants;
import me.roundaround.trove.client.gui.icon.BuiltinIcon;
import me.roundaround.trove.client.gui.layout.linear.LinearLayoutWidget;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.widget.IconButtonWidget;
import me.roundaround.trove.client.gui.widget.drawable.CrosshairWidget;
import me.roundaround.trove.config.option.PositionConfigOption;
import me.roundaround.trove.config.value.Position;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public abstract class PositionEditScreen extends ConfigOptionSubScreen<Position, PositionConfigOption> {
  protected static final int CROSSHAIR_SIZE = 9;

  protected final Component helpMoveSingleText;
  protected final Component helpMoveMultiText;
  protected final Component helpMoveDragText;

  protected LinearLayoutWidget bottomRight;
  protected LinearLayoutWidget mover;

  private boolean draggingPosition = false;
  private Position dragStartValue;
  private double dragStartMouseX;
  private double dragStartMouseY;

  protected PositionEditScreen(Component title, ConfigScreen parent, PositionConfigOption configOption) {
    super(title, parent, configOption);

    this.helpMoveSingleText = Component.translatable(this.modId + ".trove.help.position.single");
    this.helpMoveMultiText = Component.translatable(this.modId + ".trove.help.position.multi");
    this.helpMoveDragText = Component.translatable(this.modId + ".trove.help.position.drag");
  }

  @Override
  protected void initElements() {
    this.bottomRight = LinearLayoutWidget.vertical()
        .spacing(GuiUtil.PADDING)
        .defaultOffAxisContentAlignCenter()
        .alignSelfRight()
        .alignSelfBottom();
    this.placeControls(this.bottomRight);

    this.mover = this.createMover();
    this.placeMover(this.mover);

    super.initElements();
  }

  @Override
  public boolean keyPressed(KeyEvent input) {
    Position.Direction direction = switch (input.input()) {
      case InputConstants.KEY_UP -> Position.Direction.UP;
      case InputConstants.KEY_DOWN -> Position.Direction.DOWN;
      case InputConstants.KEY_LEFT -> Position.Direction.LEFT;
      case InputConstants.KEY_RIGHT -> Position.Direction.RIGHT;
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
  public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
    if (super.mouseClicked(click, doubled)) {
      return true;
    }

    if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && this.supportsDragging() && this.isInDraggableRegion(click.x(), click.y())) {
      this.draggingPosition = true;
      this.dragStartValue = this.getValue();
      this.dragStartMouseX = click.x();
      this.dragStartMouseY = click.y();
      return true;
    }

    return false;
  }

  @Override
  public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
    if (this.draggingPosition && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
      int dx = (int) Math.round(click.x() - this.dragStartMouseX);
      int dy = (int) Math.round(click.y() - this.dragStartMouseY);
      Position next = new Position(this.dragStartValue.x() + dx, this.dragStartValue.y() + dy);
      if (!next.equals(this.getValue())) {
        this.setValue(next);
      }
      return true;
    }

    return super.mouseDragged(click, deltaX, deltaY);
  }

  @Override
  public boolean mouseReleased(MouseButtonEvent click) {
    if (this.draggingPosition && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
      this.draggingPosition = false;
      return true;
    }

    return super.mouseReleased(click);
  }

  /**
   * Whether this screen renders the positioned element(s) and therefore supports click-and-drag
   * repositioning. Defaults to {@code false}; subclasses that draw the thing being positioned should
   * override this (together with {@link #isInDraggableRegion(double, double)}) to opt in. Gates both
   * the drag handling and the drag help hint.
   */
  protected boolean supportsDragging() {
    return false;
  }

  /**
   * Whether the given (already scaled) cursor position is over the positioned element(s) and should
   * begin a drag. Only consulted when {@link #supportsDragging()} returns {@code true}. A pixel of
   * cursor movement maps 1:1 to a unit of the {@link Position} value.
   */
  protected boolean isInDraggableRegion(double mouseX, double mouseY) {
    return false;
  }

  @Override
  protected List<Component> getHelpText() {
    ArrayList<Component> full = new ArrayList<>();
    if (this.supportsDragging()) {
      full.add(this.helpMoveDragText);
    }
    full.add(this.helpMoveSingleText);
    full.add(this.helpMoveMultiText);
    full.addAll(super.getHelpText());
    return full;
  }

  protected int getMoveAmount(Position.Direction direction) {
    return this.minecraft.hasShiftDown() ? this.getLargeMoveAmount(direction) : this.getSmallMoveAmount(direction);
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

  /**
   * Positions the container that holds the directional movers and the action row (back/reset).
   * Defaults to the bottom-right corner, matching {@link ConfigOptionSubScreen}'s action-row
   * placement. Subclasses that draw a bottom-anchored preview (e.g. a hotbar) can override this to
   * move the whole control cluster clear of it; the container's own alignment may be re-set here.
   */
  protected void placeControls(LinearLayoutWidget controls) {
    super.placeActionRow(controls);
  }

  @Override
  protected void placeActionRow(LinearLayoutWidget actionRow) {
    this.bottomRight.add(actionRow);
  }
}
