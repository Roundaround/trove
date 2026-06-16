package me.roundaround.trove.client.gui.widget;

import me.roundaround.trove.client.gui.layout.SizableLayoutWidget;
import me.roundaround.trove.client.gui.util.Axis;
import me.roundaround.trove.client.gui.util.Coords;
import me.roundaround.trove.client.gui.util.GuiUtil;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class GridWidget extends SizableLayoutWidget {
  private final List<CellWidget<?>> cells = new ArrayList<>();
  private final List<LayoutElement> widgets = new ArrayList<>();
  private final LayoutSettings cellPositioner = LayoutSettings.defaults();
  private final Axis flowAxis;

  private int columnWidth;
  private int rowHeight;
  private int rowSpacing = GuiUtil.PADDING;
  private int columnSpacing = GuiUtil.PADDING;
  private Float relative = null;

  public GridWidget(int width, int height, int columnWidth, int rowHeight) {
    this(0, 0, width, height, columnWidth, rowHeight, Axis.HORIZONTAL);
  }

  public GridWidget(int x, int y, int width, int height, int columnWidth, int rowHeight) {
    this(x, y, width, height, columnWidth, rowHeight, Axis.HORIZONTAL);
  }

  public GridWidget(int width, int height, int columnWidth, int rowHeight, Axis flowAxis) {
    this(0, 0, width, height, columnWidth, rowHeight, flowAxis);
  }

  public GridWidget(int x, int y, int width, int height, int columnWidth, int rowHeight, Axis flowAxis) {
    super(x, y, width, height);

    this.columnWidth = columnWidth;
    this.rowHeight = rowHeight;
    this.flowAxis = flowAxis;
  }

  @Override
  public void visitChildren(Consumer<LayoutElement> consumer) {
    this.widgets.forEach(consumer);
  }

  @Override
  public void removeChildren() {
    this.widgets.clear();
  }

  @Override
  public void arrangeElements() {
    int maxCount = this.getMaxCountForMainAxis();
    int main = 0;
    int other = 0;

    Coords offset = this.getCenteredOffset();

    for (CellWidget<?> cell : this.cells) {
      int column = this.flowAxis == Axis.HORIZONTAL ? main : other;
      int row = this.flowAxis == Axis.HORIZONTAL ? other : main;

      cell.setPosition(
          this.calcPosX(column) + offset.x(),
          this.calcPosY(row) + offset.y(),
          this.columnWidth,
          this.rowHeight
      );

      main++;
      if (main > maxCount - 1) {
        main = 0;
        other++;
      }
    }

    super.arrangeElements();
  }

  private int getMaxCountForMainAxis() {
    return switch (this.flowAxis) {
      case HORIZONTAL -> (this.width + this.columnSpacing) / (this.columnWidth + this.columnSpacing);
      case VERTICAL -> (this.height + this.rowSpacing) / (this.rowHeight + this.rowSpacing);
    };
  }

  private Coords getCenteredOffset() {
    if (this.relative == null) {
      return Coords.zero();
    }

    int maxCount = this.getMaxCountForMainAxis();
    int actualCount = Math.min(maxCount, this.cells.size());

    if (actualCount <= 0) {
      return Coords.zero();
    }

    int cellSize = this.flowAxis == Axis.HORIZONTAL ? this.columnWidth : this.rowHeight;
    int cellSpacing = this.flowAxis == Axis.HORIZONTAL ? this.columnSpacing : this.rowSpacing;
    int used = actualCount * cellSize + (actualCount - 1) * cellSpacing;
    int available = this.flowAxis == Axis.HORIZONTAL ? this.width : this.height;
    int offset = (int) ((available - used) * this.relative);

    return this.flowAxis == Axis.HORIZONTAL ? Coords.of(offset, 0) : Coords.of(0, offset);
  }

  private int calcPosX(int column) {
    return this.getX() + column * (this.columnWidth + this.columnSpacing);
  }

  private int calcPosY(int row) {
    return this.getY() + row * (this.rowHeight + this.rowSpacing);
  }

  public GridWidget rowSpacing(int rowSpacing) {
    this.rowSpacing = rowSpacing;
    return this;
  }

  public GridWidget columnSpacing(int columnSpacing) {
    this.columnSpacing = columnSpacing;
    return this;
  }

  public GridWidget spacing(int spacing) {
    this.rowSpacing = spacing;
    this.columnSpacing = spacing;
    return this;
  }

  public GridWidget alignedStart() {
    return this.aligned(0f);
  }

  public GridWidget centered() {
    return this.aligned(0.5f);
  }

  public GridWidget alignedEnd() {
    return this.aligned(1f);
  }

  public GridWidget aligned(float relative) {
    this.relative = relative;
    return this;
  }

  public void setColumnWidth(int columnWidth) {
    this.columnWidth = columnWidth;
  }

  public void setRowHeight(int rowHeight) {
    this.rowHeight = rowHeight;
  }

  public void setCellDimensions(int columnWidth, int rowHeight) {
    this.columnWidth = columnWidth;
    this.rowHeight = rowHeight;
  }

  public LayoutSettings copyCellPositioner() {
    return this.cellPositioner.copy();
  }

  public LayoutSettings getCellPositioner() {
    return this.cellPositioner;
  }

  public <T extends LayoutElement> CellWidget<T> add(T widget) {
    return this.add(widget, this.copyCellPositioner());
  }

  public <T extends LayoutElement> CellWidget<T> add(T widget, Consumer<LayoutSettings> consumer) {
    return this.add(widget, Util.make(this.copyCellPositioner(), consumer));
  }

  public <T extends LayoutElement> CellWidget<T> add(T widget, LayoutSettings positioner) {
    this.widgets.add(widget);
    CellWidget<T> cell = new CellWidget<>(widget, positioner);
    this.cells.add(cell);
    return cell;
  }

  public void clear() {
    this.widgets.clear();
    this.cells.clear();
  }

  public static class CellWidget<T extends LayoutElement> {
    private final T child;
    private final LayoutSettings.LayoutSettingsImpl positioner;

    public CellWidget(T child, LayoutSettings positioner) {
      this.child = child;
      this.positioner = positioner.getExposed();
    }

    public T getChild() {
      return this.child;
    }

    public void setPosition(int x, int y, int width, int height) {
      int marginLeft = this.positioner.paddingLeft;
      int childLeft = x + width - this.child.getWidth() - this.positioner.paddingRight;
      int offsetX = Mth.lerpInt(this.positioner.xAlignment, marginLeft, childLeft);

      int marginTop = this.positioner.paddingTop;
      int childTop = y + height - this.child.getHeight() - this.positioner.paddingBottom;
      int offsetY = Mth.lerpInt(this.positioner.yAlignment, marginTop, childTop);

      this.child.setPosition(x + offsetX, y + offsetY);
      if (this.child instanceof Layout layout) {
        layout.arrangeElements();
      }
    }
  }
}
