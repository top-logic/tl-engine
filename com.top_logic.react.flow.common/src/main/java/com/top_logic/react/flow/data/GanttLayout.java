package com.top_logic.react.flow.data;

/**
 * A layout placing {@link GanttItem} boxes along a time axis, grouped into rows.
 *
 * <p>
 * Row heights are computed per-row from the maximum item intrinsic height plus padding, with
 * {@link GanttRow#getMinContentHeight()} as a floor. The effective total height of a row is:
 * {@code max(row.minContentHeight, max(item.intrinsicHeight in row)) + 2 * row.rowPadding}.
 * All items in the same row receive the same final content height so that neighbouring boxes
 * can grow together.
 * </p>
 *
 * <p>
 * Inherits {@link Layout#getContents()} — the layout populates it with the
 * {@link GanttItem#getBox()} elements so that standard layout/render dispatch reaches them.
 * </p>
 */
public interface GanttLayout extends com.top_logic.react.flow.data.Layout, com.top_logic.react.flow.operations.layout.GanttLayoutOperations {

	/**
	 * Creates a {@link com.top_logic.react.flow.data.GanttLayout} instance.
	 */
	static com.top_logic.react.flow.data.GanttLayout create() {
		return new com.top_logic.react.flow.data.impl.GanttLayout_Impl();
	}

	/** Identifier for the {@link com.top_logic.react.flow.data.GanttLayout} type in JSON format. */
	String GANTT_LAYOUT__TYPE = "GanttLayout";

	/** @see #getRootRows() */
	String ROOT_ROWS__PROP = "rootRows";

	/** @see #getItems() */
	String ITEMS__PROP = "items";

	/** @see #getEdges() */
	String EDGES__PROP = "edges";

	/** @see #getDecorations() */
	String DECORATIONS__PROP = "decorations";

	/** @see #getRangeMin() */
	String RANGE_MIN__PROP = "rangeMin";

	/** @see #getRangeMax() */
	String RANGE_MAX__PROP = "rangeMax";

	/** @see #getInitialZoom() */
	String INITIAL_ZOOM__PROP = "initialZoom";

	/** @see #getZoom() */
	String ZOOM__PROP = "zoom";

	/** @see #isFitWidth() */
	String FIT_WIDTH__PROP = "fitWidth";

	/** @see #getSnapTo() */
	String SNAP_TO__PROP = "snapTo";

	/** @see #getIndentWidth() */
	String INDENT_WIDTH__PROP = "indentWidth";

	/** @see #getRowLabelMinWidth() */
	String ROW_LABEL_MIN_WIDTH__PROP = "rowLabelMinWidth";

	/** @see #getRowLabelPadding() */
	String ROW_LABEL_PADDING__PROP = "rowLabelPadding";

	/** @see #getColumnWidth() */
	String COLUMN_WIDTH__PROP = "columnWidth";

	/** @see #getScrollX() */
	String SCROLL_X__PROP = "scrollX";

	/** @see #getScrollY() */
	String SCROLL_Y__PROP = "scrollY";

	/** @see #getFrozenRows() */
	String FROZEN_ROWS__PROP = "frozenRows";

	/** @see #getHeaderHeight() */
	String HEADER_HEIGHT__PROP = "headerHeight";

	/** @see #getDataHeight() */
	String DATA_HEIGHT__PROP = "dataHeight";

	/** @see #getPanStartX() */
	String PAN_START_X__PROP = "panStartX";

	/** @see #getPanStartY() */
	String PAN_START_Y__PROP = "panStartY";

	/** @see #getPanStartScrollX() */
	String PAN_START_SCROLL_X__PROP = "panStartScrollX";

	/** @see #getPanStartScrollY() */
	String PAN_START_SCROLL_Y__PROP = "panStartScrollY";

	/** @see #getPanTarget() */
	String PAN_TARGET__PROP = "panTarget";

	/** @see #getWheelHandler() */
	String WHEEL_HANDLER__PROP = "wheelHandler";

	/** @see #getRowLayout() */
	String ROW_LAYOUT__PROP = "rowLayout";

	/**
	 * Root rows of the forest.
	 */
	java.util.List<com.top_logic.react.flow.data.GanttRow> getRootRows();

	/**
	 * @see #getRootRows()
	 */
	com.top_logic.react.flow.data.GanttLayout setRootRows(java.util.List<? extends com.top_logic.react.flow.data.GanttRow> value);

	/**
	 * Adds a value to the {@link #getRootRows()} list.
	 */
	com.top_logic.react.flow.data.GanttLayout addRootRow(com.top_logic.react.flow.data.GanttRow value);

	/**
	 * Removes a value from the {@link #getRootRows()} list.
	 */
	void removeRootRow(com.top_logic.react.flow.data.GanttRow value);

	/**
	 * All items in the chart (referenced by row via {@link GanttItem#getRowId()}).
	 */
	java.util.List<com.top_logic.react.flow.data.GanttItem> getItems();

	/**
	 * @see #getItems()
	 */
	com.top_logic.react.flow.data.GanttLayout setItems(java.util.List<? extends com.top_logic.react.flow.data.GanttItem> value);

	/**
	 * Adds a value to the {@link #getItems()} list.
	 */
	com.top_logic.react.flow.data.GanttLayout addItem(com.top_logic.react.flow.data.GanttItem value);

	/**
	 * Removes a value from the {@link #getItems()} list.
	 */
	void removeItem(com.top_logic.react.flow.data.GanttItem value);

	/**
	 * Dependency edges between items.
	 */
	java.util.List<com.top_logic.react.flow.data.GanttEdge> getEdges();

	/**
	 * @see #getEdges()
	 */
	com.top_logic.react.flow.data.GanttLayout setEdges(java.util.List<? extends com.top_logic.react.flow.data.GanttEdge> value);

	/**
	 * Adds a value to the {@link #getEdges()} list.
	 */
	com.top_logic.react.flow.data.GanttLayout addEdge(com.top_logic.react.flow.data.GanttEdge value);

	/**
	 * Removes a value from the {@link #getEdges()} list.
	 */
	void removeEdge(com.top_logic.react.flow.data.GanttEdge value);

	/**
	 * Decorations overlaid on the chart (lines, ranges).
	 */
	java.util.List<com.top_logic.react.flow.data.GanttDecoration> getDecorations();

	/**
	 * @see #getDecorations()
	 */
	com.top_logic.react.flow.data.GanttLayout setDecorations(java.util.List<? extends com.top_logic.react.flow.data.GanttDecoration> value);

	/**
	 * Adds a value to the {@link #getDecorations()} list.
	 */
	com.top_logic.react.flow.data.GanttLayout addDecoration(com.top_logic.react.flow.data.GanttDecoration value);

	/**
	 * Removes a value from the {@link #getDecorations()} list.
	 */
	void removeDecoration(com.top_logic.react.flow.data.GanttDecoration value);

	/**
	 * Lowest position representable on the time axis, in layout units (pixels at zoom 1.0).
	 * The domain meaning of one unit (a day, a sprint, a millisecond, ...) is determined by
	 * the application that places items on the chart -- the chart itself only sees doubles.
	 */
	double getRangeMin();

	/**
	 * @see #getRangeMin()
	 */
	com.top_logic.react.flow.data.GanttLayout setRangeMin(double value);

	/**
	 * Highest position representable on the time axis, in layout units (pixels at zoom 1.0).
	 */
	double getRangeMax();

	/**
	 * @see #getRangeMax()
	 */
	com.top_logic.react.flow.data.GanttLayout setRangeMax(double value);

	/**
	 * Initial zoom factor: number of pixels per position unit when the chart is first opened.
	 * One position unit at zoom 1.0 corresponds to one pixel on the chart.
	 *
	 * <p>
	 * While {@link #isFitWidth()} is set, this is the zoom of a layout that offers unlimited width
	 * (e.g. an export).
	 * </p>
	 */
	double getInitialZoom();

	/**
	 * @see #getInitialZoom()
	 */
	com.top_logic.react.flow.data.GanttLayout setInitialZoom(double value);

	/**
	 * Current zoom factor. Initialised from {@link #getInitialZoom()} when the chart is built,
	 * computed by the layout while {@link #isFitWidth()} is set, and mutated by the client on
	 * Ctrl-wheel zoom gestures.
	 */
	double getZoom();

	/**
	 * @see #getZoom()
	 */
	com.top_logic.react.flow.data.GanttLayout setZoom(double value);

	/**
	 * Whether the time axis is fitted into the width offered by the layout.
	 *
	 * <p>
	 * While set, each layout computes {@link #getZoom()} so that the range from {@link #getRangeMin()} to
	 * {@link #getRangeMax()} fills the offered width next to the row label column. A layout with
	 * unlimited width uses {@link #getInitialZoom()}. The first Ctrl-wheel zoom gesture clears this
	 * flag, so the zoom chosen by the user sticks across later layouts.
	 * </p>
	 */
	boolean isFitWidth();

	/**
	 * @see #isFitWidth()
	 */
	com.top_logic.react.flow.data.GanttLayout setFitWidth(boolean value);

	/**
	 * Granularity used by the client to snap drag positions, in position units (not pixels).
	 * A value of {@code 1.0} means: snap to the nearest integer position unit.
	 */
	double getSnapTo();

	/**
	 * @see #getSnapTo()
	 */
	com.top_logic.react.flow.data.GanttLayout setSnapTo(double value);

	/**
	 * Horizontal indentation per row hierarchy level, in pixels.
	 */
	double getIndentWidth();

	/**
	 * @see #getIndentWidth()
	 */
	com.top_logic.react.flow.data.GanttLayout setIndentWidth(double value);

	/**
	 * Minimum width of the row label column, in pixels.
	 *
	 * <p>
	 * The effective column width is
	 * {@code max(rowLabelMinWidth, maxLabelIntrinsicWidth + 2 * rowLabelPadding)} so the column
	 * grows automatically to fit the widest label across all rows. A label with several
	 * level-of-detail variants counts with its widest variant, so the column width does not depend
	 * on the {@link #getZoom()}.
	 * </p>
	 */
	double getRowLabelMinWidth();

	/**
	 * @see #getRowLabelMinWidth()
	 */
	com.top_logic.react.flow.data.GanttLayout setRowLabelMinWidth(double value);

	/**
	 * Horizontal inset (left and right each) between the label column border and each label box,
	 * in pixels.
	 *
	 * <p>
	 * The effective content width offered to each label box is
	 * {@code columnWidth - 2 * rowLabelPadding - depth * indentWidth}.
	 * </p>
	 */
	double getRowLabelPadding();

	/**
	 * @see #getRowLabelPadding()
	 */
	com.top_logic.react.flow.data.GanttLayout setRowLabelPadding(double value);

	/**
	 * The effective label column width as computed by the layout algorithm, in pixels.
	 *
	 * <p>
	 * This is the result of {@code max(rowLabelMinWidth, maxLabelIntrinsic + 2 * rowLabelPadding)}
	 * and is stored here so that the drawing pass can use it without recomputation.
	 * </p>
	 */
	double getColumnWidth();

	/**
	 * @see #getColumnWidth()
	 */
	com.top_logic.react.flow.data.GanttLayout setColumnWidth(double value);

	/**
	 * Horizontal scroll offset, in position units (not pixels).
	 *
	 * <p>
	 * The pixel offset applied to the content and header groups is {@code scrollX * zoom}.
	 * Using position units ensures that the viewport stays centered on the same time point
	 * when zoom changes.
	 * </p>
	 */
	double getScrollX();

	/**
	 * @see #getScrollX()
	 */
	com.top_logic.react.flow.data.GanttLayout setScrollX(double value);

	/**
	 * Vertical scroll offset, in pixels.
	 *
	 * <p>
	 * Applied to the content and sidebar groups. Not affected by zoom changes (row heights
	 * do not change when zooming).
	 * </p>
	 */
	double getScrollY();

	/**
	 * @see #getScrollY()
	 */
	com.top_logic.react.flow.data.GanttLayout setScrollY(double value);

	/**
	 * Number of leading top-level rows in {@link #getRootRows()} that form the frozen header.
	 *
	 * <p>
	 * If {@code frozenRows = 3}, the first three root rows (e.g. Year, Month, Markers) stay
	 * visible at the top and do not scroll vertically. Their labels form the frozen corner.
	 * {@code 0} means no frozen header.
	 * </p>
	 */
	int getFrozenRows();

	/**
	 * @see #getFrozenRows()
	 */
	com.top_logic.react.flow.data.GanttLayout setFrozenRows(int value);

	/**
	 * Height of the frozen header area, in pixels. Computed during layout from the
	 * accumulated heights of the first {@link #getFrozenRows()} root rows and their descendants.
	 */
	double getHeaderHeight();

	/**
	 * @see #getHeaderHeight()
	 */
	com.top_logic.react.flow.data.GanttLayout setHeaderHeight(double value);

	/**
	 * Total height of the scrollable data rows, in pixels. Computed during layout.
	 * Used for scroll bounds: {@code maxScrollY = max(0, dataHeight - viewportContentHeight)}.
	 */
	double getDataHeight();

	/**
	 * @see #getDataHeight()
	 */
	com.top_logic.react.flow.data.GanttLayout setDataHeight(double value);

	/**
	 * Pan start X coordinate in SVG space (set on pointer down).
	 */
	double getPanStartX();

	/**
	 * @see #getPanStartX()
	 */
	com.top_logic.react.flow.data.GanttLayout setPanStartX(double value);

	/**
	 * Pan start Y coordinate in SVG space (set on pointer down).
	 */
	double getPanStartY();

	/**
	 * @see #getPanStartY()
	 */
	com.top_logic.react.flow.data.GanttLayout setPanStartY(double value);

	/**
	 * The {@link #getScrollX()} value at the start of a pan gesture.
	 */
	double getPanStartScrollX();

	/**
	 * @see #getPanStartScrollX()
	 */
	com.top_logic.react.flow.data.GanttLayout setPanStartScrollX(double value);

	/**
	 * The {@link #getScrollY()} value at the start of a pan gesture.
	 */
	double getPanStartScrollY();

	/**
	 * @see #getPanStartScrollY()
	 */
	com.top_logic.react.flow.data.GanttLayout setPanStartScrollY(double value);

	/**
	 * The part of the chart dragged by the current pan gesture.
	 */
	com.top_logic.react.flow.data.GanttPanTarget getPanTarget();

	/**
	 * @see #getPanTarget()
	 */
	com.top_logic.react.flow.data.GanttLayout setPanTarget(com.top_logic.react.flow.data.GanttPanTarget value);

	/**
	 * Internal field to store the mouse wheel handler registration (client-side only).
	 */
	com.top_logic.react.flow.svg.event.Registration getWheelHandler();

	/**
	 * @see #getWheelHandler()
	 */
	com.top_logic.react.flow.data.GanttLayout setWheelHandler(com.top_logic.react.flow.svg.event.Registration value);

	/**
	 * Checks, whether {@link #getWheelHandler()} has a value.
	 */
	boolean hasWheelHandler();

	/**
	 * The rows in display order with their geometry, as placed by the last layout pass.
	 *
	 * <p>
	 * Set by each layout pass and cleared when an item is dropped into another row. Drawing and
	 * dragging read the rows from here instead of traversing {@link #getRootRows()} again.
	 * </p>
	 */
	com.top_logic.react.flow.operations.layout.GanttRowLayout getRowLayout();

	/**
	 * @see #getRowLayout()
	 */
	com.top_logic.react.flow.data.GanttLayout setRowLayout(com.top_logic.react.flow.operations.layout.GanttRowLayout value);

	/**
	 * Checks, whether {@link #getRowLayout()} has a value.
	 */
	boolean hasRowLayout();

	@Override
	com.top_logic.react.flow.data.GanttLayout setContents(java.util.List<? extends com.top_logic.react.flow.data.Box> value);

	@Override
	com.top_logic.react.flow.data.GanttLayout addContent(com.top_logic.react.flow.data.Box value);

	@Override
	com.top_logic.react.flow.data.GanttLayout setX(double value);

	@Override
	com.top_logic.react.flow.data.GanttLayout setY(double value);

	@Override
	com.top_logic.react.flow.data.GanttLayout setWidth(double value);

	@Override
	com.top_logic.react.flow.data.GanttLayout setHeight(double value);

	@Override
	com.top_logic.react.flow.data.GanttLayout setCssClass(String value);

	@Override
	com.top_logic.react.flow.data.GanttLayout setUserObject(java.lang.Object value);

	@Override
	com.top_logic.react.flow.data.GanttLayout setClientId(String value);

	@Override
	com.top_logic.react.flow.data.GanttLayout setRenderInfo(java.lang.Object value);

	@Override
	com.top_logic.react.flow.data.GanttLayout setDropTarget(boolean value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.react.flow.data.GanttLayout readGanttLayout(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		if (in.peek() == de.haumacher.msgbuf.json.JsonToken.NUMBER) {
			return (com.top_logic.react.flow.data.GanttLayout) scope.resolveOrFail(in.nextInt());
		}
		in.beginArray();
		String type = in.nextString();
		assert GANTT_LAYOUT__TYPE.equals(type);
		int id = in.nextInt();
		com.top_logic.react.flow.data.impl.GanttLayout_Impl result = new com.top_logic.react.flow.data.impl.GanttLayout_Impl();
		scope.readData(result, id, in);
		in.endArray();
		return result;
	}

	@Override
	default GanttLayout self() {
		return this;
	}

}
