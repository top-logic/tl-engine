package com.top_logic.graphic.flow.data.impl;

/**
 * Implementation of {@link com.top_logic.graphic.flow.data.TreeLayout}.
 */
public class TreeLayout_Impl extends com.top_logic.graphic.flow.data.impl.FloatingLayout_Impl implements com.top_logic.graphic.flow.data.TreeLayout {

	private boolean _compact = false;

	private double _parentAlign = 0.0d;

	private double _parentOffset = 0.0d;

	private com.top_logic.graphic.flow.data.DiagramDirection _direction = com.top_logic.graphic.flow.data.DiagramDirection.LTR;

	private double _gapX = 40;

	private double _sibblingGapY = 20;

	private double _subtreeGapY = 20;

	private int _childSplitThreshold = 0;

	private int _subGridCols = 0;

	private int _subGridStartCol = 0;

	private boolean _rowWise = false;

	private double _bridgeGapY = 20;

	private com.top_logic.graphic.flow.data.ColumnAlign _columnAlign = com.top_logic.graphic.flow.data.ColumnAlign.START;

	private String _strokeStyle = "black";

	private double _thickness = 1.0;

	private final java.util.List<com.top_logic.graphic.flow.data.TreeConnection> _connections = new de.haumacher.msgbuf.util.ReferenceList<com.top_logic.graphic.flow.data.TreeConnection>() {
		@Override
		protected void beforeAdd(int index, com.top_logic.graphic.flow.data.TreeConnection element) {
			com.top_logic.graphic.flow.data.impl.TreeConnection_Impl added = (com.top_logic.graphic.flow.data.impl.TreeConnection_Impl) element;
			com.top_logic.graphic.flow.data.TreeLayout oldContainer = added.getOwner();
			if (oldContainer != null && oldContainer != TreeLayout_Impl.this) {
				throw new IllegalStateException("Object may not be part of two different containers.");
			}
			_listener.beforeAdd(TreeLayout_Impl.this, CONNECTIONS__PROP, index, element);
			added.internalSetOwner(TreeLayout_Impl.this);
		}

		@Override
		protected void afterRemove(int index, com.top_logic.graphic.flow.data.TreeConnection element) {
			com.top_logic.graphic.flow.data.impl.TreeConnection_Impl removed = (com.top_logic.graphic.flow.data.impl.TreeConnection_Impl) element;
			removed.internalSetOwner(null);
			_listener.afterRemove(TreeLayout_Impl.this, CONNECTIONS__PROP, index, element);
		}

		@Override
		protected void afterChanged() {
			_listener.afterChanged(TreeLayout_Impl.this, CONNECTIONS__PROP);
		}
	};

	/**
	 * Creates a {@link TreeLayout_Impl} instance.
	 *
	 * @see com.top_logic.graphic.flow.data.TreeLayout#create()
	 */
	public TreeLayout_Impl() {
		super();
	}

	@Override
	public TypeKind kind() {
		return TypeKind.TREE_LAYOUT;
	}

	@Override
	public final boolean isCompact() {
		return _compact;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setCompact(boolean value) {
		internalSetCompact(value);
		return this;
	}

	/** Internal setter for {@link #isCompact()} without chain call utility. */
	protected final void internalSetCompact(boolean value) {
		_listener.beforeSet(this, COMPACT__PROP, value);
		_compact = value;
		_listener.afterChanged(this, COMPACT__PROP);
	}

	@Override
	public final double getParentAlign() {
		return _parentAlign;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setParentAlign(double value) {
		internalSetParentAlign(value);
		return this;
	}

	/** Internal setter for {@link #getParentAlign()} without chain call utility. */
	protected final void internalSetParentAlign(double value) {
		_listener.beforeSet(this, PARENT_ALIGN__PROP, value);
		_parentAlign = value;
		_listener.afterChanged(this, PARENT_ALIGN__PROP);
	}

	@Override
	public final double getParentOffset() {
		return _parentOffset;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setParentOffset(double value) {
		internalSetParentOffset(value);
		return this;
	}

	/** Internal setter for {@link #getParentOffset()} without chain call utility. */
	protected final void internalSetParentOffset(double value) {
		_listener.beforeSet(this, PARENT_OFFSET__PROP, value);
		_parentOffset = value;
		_listener.afterChanged(this, PARENT_OFFSET__PROP);
	}

	@Override
	public final com.top_logic.graphic.flow.data.DiagramDirection getDirection() {
		return _direction;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setDirection(com.top_logic.graphic.flow.data.DiagramDirection value) {
		internalSetDirection(value);
		return this;
	}

	/** Internal setter for {@link #getDirection()} without chain call utility. */
	protected final void internalSetDirection(com.top_logic.graphic.flow.data.DiagramDirection value) {
		if (value == null) throw new IllegalArgumentException("Property 'direction' cannot be null.");
		_listener.beforeSet(this, DIRECTION__PROP, value);
		_direction = value;
		_listener.afterChanged(this, DIRECTION__PROP);
	}

	@Override
	public final double getGapX() {
		return _gapX;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setGapX(double value) {
		internalSetGapX(value);
		return this;
	}

	/** Internal setter for {@link #getGapX()} without chain call utility. */
	protected final void internalSetGapX(double value) {
		_listener.beforeSet(this, GAP_X__PROP, value);
		_gapX = value;
		_listener.afterChanged(this, GAP_X__PROP);
	}

	@Override
	public final double getSibblingGapY() {
		return _sibblingGapY;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setSibblingGapY(double value) {
		internalSetSibblingGapY(value);
		return this;
	}

	/** Internal setter for {@link #getSibblingGapY()} without chain call utility. */
	protected final void internalSetSibblingGapY(double value) {
		_listener.beforeSet(this, SIBBLING_GAP_Y__PROP, value);
		_sibblingGapY = value;
		_listener.afterChanged(this, SIBBLING_GAP_Y__PROP);
	}

	@Override
	public final double getSubtreeGapY() {
		return _subtreeGapY;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setSubtreeGapY(double value) {
		internalSetSubtreeGapY(value);
		return this;
	}

	/** Internal setter for {@link #getSubtreeGapY()} without chain call utility. */
	protected final void internalSetSubtreeGapY(double value) {
		_listener.beforeSet(this, SUBTREE_GAP_Y__PROP, value);
		_subtreeGapY = value;
		_listener.afterChanged(this, SUBTREE_GAP_Y__PROP);
	}

	@Override
	public final int getChildSplitThreshold() {
		return _childSplitThreshold;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setChildSplitThreshold(int value) {
		internalSetChildSplitThreshold(value);
		return this;
	}

	/** Internal setter for {@link #getChildSplitThreshold()} without chain call utility. */
	protected final void internalSetChildSplitThreshold(int value) {
		_listener.beforeSet(this, CHILD_SPLIT_THRESHOLD__PROP, value);
		_childSplitThreshold = value;
		_listener.afterChanged(this, CHILD_SPLIT_THRESHOLD__PROP);
	}

	@Override
	public final int getSubGridCols() {
		return _subGridCols;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setSubGridCols(int value) {
		internalSetSubGridCols(value);
		return this;
	}

	/** Internal setter for {@link #getSubGridCols()} without chain call utility. */
	protected final void internalSetSubGridCols(int value) {
		_listener.beforeSet(this, SUB_GRID_COLS__PROP, value);
		_subGridCols = value;
		_listener.afterChanged(this, SUB_GRID_COLS__PROP);
	}

	@Override
	public final int getSubGridStartCol() {
		return _subGridStartCol;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setSubGridStartCol(int value) {
		internalSetSubGridStartCol(value);
		return this;
	}

	/** Internal setter for {@link #getSubGridStartCol()} without chain call utility. */
	protected final void internalSetSubGridStartCol(int value) {
		_listener.beforeSet(this, SUB_GRID_START_COL__PROP, value);
		_subGridStartCol = value;
		_listener.afterChanged(this, SUB_GRID_START_COL__PROP);
	}

	@Override
	public final boolean isRowWise() {
		return _rowWise;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setRowWise(boolean value) {
		internalSetRowWise(value);
		return this;
	}

	/** Internal setter for {@link #isRowWise()} without chain call utility. */
	protected final void internalSetRowWise(boolean value) {
		_listener.beforeSet(this, ROW_WISE__PROP, value);
		_rowWise = value;
		_listener.afterChanged(this, ROW_WISE__PROP);
	}

	@Override
	public final double getBridgeGapY() {
		return _bridgeGapY;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setBridgeGapY(double value) {
		internalSetBridgeGapY(value);
		return this;
	}

	/** Internal setter for {@link #getBridgeGapY()} without chain call utility. */
	protected final void internalSetBridgeGapY(double value) {
		_listener.beforeSet(this, BRIDGE_GAP_Y__PROP, value);
		_bridgeGapY = value;
		_listener.afterChanged(this, BRIDGE_GAP_Y__PROP);
	}

	@Override
	public final com.top_logic.graphic.flow.data.ColumnAlign getColumnAlign() {
		return _columnAlign;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setColumnAlign(com.top_logic.graphic.flow.data.ColumnAlign value) {
		internalSetColumnAlign(value);
		return this;
	}

	/** Internal setter for {@link #getColumnAlign()} without chain call utility. */
	protected final void internalSetColumnAlign(com.top_logic.graphic.flow.data.ColumnAlign value) {
		if (value == null) throw new IllegalArgumentException("Property 'columnAlign' cannot be null.");
		_listener.beforeSet(this, COLUMN_ALIGN__PROP, value);
		_columnAlign = value;
		_listener.afterChanged(this, COLUMN_ALIGN__PROP);
	}

	@Override
	public final String getStrokeStyle() {
		return _strokeStyle;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setStrokeStyle(String value) {
		internalSetStrokeStyle(value);
		return this;
	}

	/** Internal setter for {@link #getStrokeStyle()} without chain call utility. */
	protected final void internalSetStrokeStyle(String value) {
		_listener.beforeSet(this, STROKE_STYLE__PROP, value);
		_strokeStyle = value;
		_listener.afterChanged(this, STROKE_STYLE__PROP);
	}

	@Override
	public final double getThickness() {
		return _thickness;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setThickness(double value) {
		internalSetThickness(value);
		return this;
	}

	/** Internal setter for {@link #getThickness()} without chain call utility. */
	protected final void internalSetThickness(double value) {
		_listener.beforeSet(this, THICKNESS__PROP, value);
		_thickness = value;
		_listener.afterChanged(this, THICKNESS__PROP);
	}

	@Override
	public final java.util.List<com.top_logic.graphic.flow.data.TreeConnection> getConnections() {
		return _connections;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setConnections(java.util.List<? extends com.top_logic.graphic.flow.data.TreeConnection> value) {
		internalSetConnections(value);
		return this;
	}

	/** Internal setter for {@link #getConnections()} without chain call utility. */
	protected final void internalSetConnections(java.util.List<? extends com.top_logic.graphic.flow.data.TreeConnection> value) {
		if (value == null) throw new IllegalArgumentException("Property 'connections' cannot be null.");
		_connections.clear();
		_connections.addAll(value);
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout addConnection(com.top_logic.graphic.flow.data.TreeConnection value) {
		internalAddConnection(value);
		return this;
	}

	/** Implementation of {@link #addConnection(com.top_logic.graphic.flow.data.TreeConnection)} without chain call utility. */
	protected final void internalAddConnection(com.top_logic.graphic.flow.data.TreeConnection value) {
		_connections.add(value);
	}

	@Override
	public final void removeConnection(com.top_logic.graphic.flow.data.TreeConnection value) {
		_connections.remove(value);
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setNodes(java.util.List<? extends com.top_logic.graphic.flow.data.Box> value) {
		internalSetNodes(value);
		return this;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout addNode(com.top_logic.graphic.flow.data.Box value) {
		internalAddNode(value);
		return this;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setX(double value) {
		internalSetX(value);
		return this;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setY(double value) {
		internalSetY(value);
		return this;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setWidth(double value) {
		internalSetWidth(value);
		return this;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setHeight(double value) {
		internalSetHeight(value);
		return this;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setCssClass(String value) {
		internalSetCssClass(value);
		return this;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setUserObject(java.lang.Object value) {
		internalSetUserObject(value);
		return this;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setClientId(String value) {
		internalSetClientId(value);
		return this;
	}

	@Override
	public com.top_logic.graphic.flow.data.TreeLayout setRenderInfo(java.lang.Object value) {
		internalSetRenderInfo(value);
		return this;
	}

	@Override
	public String jsonType() {
		return TREE_LAYOUT__TYPE;
	}

	@SuppressWarnings("hiding")
	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			COMPACT__PROP, 
			PARENT_ALIGN__PROP, 
			PARENT_OFFSET__PROP, 
			DIRECTION__PROP, 
			GAP_X__PROP, 
			SIBBLING_GAP_Y__PROP, 
			SUBTREE_GAP_Y__PROP, 
			CHILD_SPLIT_THRESHOLD__PROP, 
			SUB_GRID_COLS__PROP, 
			SUB_GRID_START_COL__PROP, 
			ROW_WISE__PROP, 
			BRIDGE_GAP_Y__PROP, 
			COLUMN_ALIGN__PROP, 
			STROKE_STYLE__PROP, 
			THICKNESS__PROP, 
			CONNECTIONS__PROP);
		java.util.List<String> tmp = new java.util.ArrayList<>();
		tmp.addAll(com.top_logic.graphic.flow.data.impl.FloatingLayout_Impl.PROPERTIES);
		tmp.addAll(local);
		PROPERTIES = java.util.Collections.unmodifiableList(tmp);
	}

	@SuppressWarnings("hiding")
	static final java.util.Set<String> TRANSIENT_PROPERTIES;
	static {
		java.util.HashSet<String> tmp = new java.util.HashSet<>();
		tmp.addAll(com.top_logic.graphic.flow.data.impl.FloatingLayout_Impl.TRANSIENT_PROPERTIES);
		tmp.addAll(java.util.Arrays.asList(
				));
		TRANSIENT_PROPERTIES = java.util.Collections.unmodifiableSet(tmp);
	}

	@Override
	public java.util.List<String> properties() {
		return PROPERTIES;
	}

	@Override
	public java.util.Set<String> transientProperties() {
		return TRANSIENT_PROPERTIES;
	}

	@Override
	public Object get(String field) {
		switch (field) {
			case COMPACT__PROP: return isCompact();
			case PARENT_ALIGN__PROP: return getParentAlign();
			case PARENT_OFFSET__PROP: return getParentOffset();
			case DIRECTION__PROP: return getDirection();
			case GAP_X__PROP: return getGapX();
			case SIBBLING_GAP_Y__PROP: return getSibblingGapY();
			case SUBTREE_GAP_Y__PROP: return getSubtreeGapY();
			case CHILD_SPLIT_THRESHOLD__PROP: return getChildSplitThreshold();
			case SUB_GRID_COLS__PROP: return getSubGridCols();
			case SUB_GRID_START_COL__PROP: return getSubGridStartCol();
			case ROW_WISE__PROP: return isRowWise();
			case BRIDGE_GAP_Y__PROP: return getBridgeGapY();
			case COLUMN_ALIGN__PROP: return getColumnAlign();
			case STROKE_STYLE__PROP: return getStrokeStyle();
			case THICKNESS__PROP: return getThickness();
			case CONNECTIONS__PROP: return getConnections();
			default: return super.get(field);
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case COMPACT__PROP: internalSetCompact((boolean) value); break;
			case PARENT_ALIGN__PROP: internalSetParentAlign((double) value); break;
			case PARENT_OFFSET__PROP: internalSetParentOffset((double) value); break;
			case DIRECTION__PROP: internalSetDirection((com.top_logic.graphic.flow.data.DiagramDirection) value); break;
			case GAP_X__PROP: internalSetGapX((double) value); break;
			case SIBBLING_GAP_Y__PROP: internalSetSibblingGapY((double) value); break;
			case SUBTREE_GAP_Y__PROP: internalSetSubtreeGapY((double) value); break;
			case CHILD_SPLIT_THRESHOLD__PROP: internalSetChildSplitThreshold((int) value); break;
			case SUB_GRID_COLS__PROP: internalSetSubGridCols((int) value); break;
			case SUB_GRID_START_COL__PROP: internalSetSubGridStartCol((int) value); break;
			case ROW_WISE__PROP: internalSetRowWise((boolean) value); break;
			case BRIDGE_GAP_Y__PROP: internalSetBridgeGapY((double) value); break;
			case COLUMN_ALIGN__PROP: internalSetColumnAlign((com.top_logic.graphic.flow.data.ColumnAlign) value); break;
			case STROKE_STYLE__PROP: internalSetStrokeStyle((String) value); break;
			case THICKNESS__PROP: internalSetThickness((double) value); break;
			case CONNECTIONS__PROP: internalSetConnections(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.graphic.flow.data.TreeConnection.class, value)); break;
			default: super.set(field, value); break;
		}
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(scope, out);
		out.name(COMPACT__PROP);
		out.value(isCompact());
		out.name(PARENT_ALIGN__PROP);
		out.value(getParentAlign());
		out.name(PARENT_OFFSET__PROP);
		out.value(getParentOffset());
		out.name(DIRECTION__PROP);
		getDirection().writeTo(out);
		out.name(GAP_X__PROP);
		out.value(getGapX());
		out.name(SIBBLING_GAP_Y__PROP);
		out.value(getSibblingGapY());
		out.name(SUBTREE_GAP_Y__PROP);
		out.value(getSubtreeGapY());
		out.name(CHILD_SPLIT_THRESHOLD__PROP);
		out.value(getChildSplitThreshold());
		out.name(SUB_GRID_COLS__PROP);
		out.value(getSubGridCols());
		out.name(SUB_GRID_START_COL__PROP);
		out.value(getSubGridStartCol());
		out.name(ROW_WISE__PROP);
		out.value(isRowWise());
		out.name(BRIDGE_GAP_Y__PROP);
		out.value(getBridgeGapY());
		out.name(COLUMN_ALIGN__PROP);
		getColumnAlign().writeTo(out);
		out.name(STROKE_STYLE__PROP);
		out.value(getStrokeStyle());
		out.name(THICKNESS__PROP);
		out.value(getThickness());
		out.name(CONNECTIONS__PROP);
		out.beginArray();
		for (com.top_logic.graphic.flow.data.TreeConnection x : getConnections()) {
			x.writeTo(scope, out);
		}
		out.endArray();
	}

	@Override
	public void writeFieldValue(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonWriter out, String field) throws java.io.IOException {
		switch (field) {
			case COMPACT__PROP: {
				out.value(isCompact());
				break;
			}
			case PARENT_ALIGN__PROP: {
				out.value(getParentAlign());
				break;
			}
			case PARENT_OFFSET__PROP: {
				out.value(getParentOffset());
				break;
			}
			case DIRECTION__PROP: {
				getDirection().writeTo(out);
				break;
			}
			case GAP_X__PROP: {
				out.value(getGapX());
				break;
			}
			case SIBBLING_GAP_Y__PROP: {
				out.value(getSibblingGapY());
				break;
			}
			case SUBTREE_GAP_Y__PROP: {
				out.value(getSubtreeGapY());
				break;
			}
			case CHILD_SPLIT_THRESHOLD__PROP: {
				out.value(getChildSplitThreshold());
				break;
			}
			case SUB_GRID_COLS__PROP: {
				out.value(getSubGridCols());
				break;
			}
			case SUB_GRID_START_COL__PROP: {
				out.value(getSubGridStartCol());
				break;
			}
			case ROW_WISE__PROP: {
				out.value(isRowWise());
				break;
			}
			case BRIDGE_GAP_Y__PROP: {
				out.value(getBridgeGapY());
				break;
			}
			case COLUMN_ALIGN__PROP: {
				getColumnAlign().writeTo(out);
				break;
			}
			case STROKE_STYLE__PROP: {
				out.value(getStrokeStyle());
				break;
			}
			case THICKNESS__PROP: {
				out.value(getThickness());
				break;
			}
			case CONNECTIONS__PROP: {
				out.beginArray();
				for (com.top_logic.graphic.flow.data.TreeConnection x : getConnections()) {
					x.writeTo(scope, out);
				}
				out.endArray();
				break;
			}
			default: super.writeFieldValue(scope, out, field);
		}
	}

	@Override
	public void readField(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case COMPACT__PROP: setCompact(in.nextBoolean()); break;
			case PARENT_ALIGN__PROP: setParentAlign(in.nextDouble()); break;
			case PARENT_OFFSET__PROP: setParentOffset(in.nextDouble()); break;
			case DIRECTION__PROP: setDirection(com.top_logic.graphic.flow.data.DiagramDirection.readDiagramDirection(in)); break;
			case GAP_X__PROP: setGapX(in.nextDouble()); break;
			case SIBBLING_GAP_Y__PROP: setSibblingGapY(in.nextDouble()); break;
			case SUBTREE_GAP_Y__PROP: setSubtreeGapY(in.nextDouble()); break;
			case CHILD_SPLIT_THRESHOLD__PROP: setChildSplitThreshold(in.nextInt()); break;
			case SUB_GRID_COLS__PROP: setSubGridCols(in.nextInt()); break;
			case SUB_GRID_START_COL__PROP: setSubGridStartCol(in.nextInt()); break;
			case ROW_WISE__PROP: setRowWise(in.nextBoolean()); break;
			case BRIDGE_GAP_Y__PROP: setBridgeGapY(in.nextDouble()); break;
			case COLUMN_ALIGN__PROP: setColumnAlign(com.top_logic.graphic.flow.data.ColumnAlign.readColumnAlign(in)); break;
			case STROKE_STYLE__PROP: setStrokeStyle(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case THICKNESS__PROP: setThickness(in.nextDouble()); break;
			case CONNECTIONS__PROP: {
				java.util.List<com.top_logic.graphic.flow.data.TreeConnection> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.graphic.flow.data.TreeConnection.readTreeConnection(scope, in));
				}
				in.endArray();
				setConnections(newValue);
			}
			break;
			default: super.readField(scope, in, field);
		}
	}

	@Override
	public void writeElement(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonWriter out, String field, Object element) throws java.io.IOException {
		switch (field) {
			case CONNECTIONS__PROP: {
				((com.top_logic.graphic.flow.data.TreeConnection) element).writeTo(scope, out);
				break;
			}
			default: super.writeElement(scope, out, field, element);
		}
	}

	@Override
	public Object readElement(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case CONNECTIONS__PROP: {
				return com.top_logic.graphic.flow.data.TreeConnection.readTreeConnection(scope, in);
			}
			default: return super.readElement(scope, in, field);
		}
	}

	@Override
	public <R,A,E extends Throwable> R visit(com.top_logic.graphic.flow.data.Box.Visitor<R,A,E> v, A arg) throws E {
		return v.visit(this, arg);
	}

}
