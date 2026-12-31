package com.top_logic.react.flow.data;

/**
 * A decoration placed on an edge.
 */
public interface EdgeDecoration extends com.top_logic.react.flow.data.Widget, com.top_logic.react.flow.operations.tree.EdgeDecorationOperations {

	/**
	 * Creates a {@link com.top_logic.react.flow.data.EdgeDecoration} instance.
	 */
	static com.top_logic.react.flow.data.EdgeDecoration create() {
		return new com.top_logic.react.flow.data.impl.EdgeDecoration_Impl();
	}

	/** Identifier for the {@link com.top_logic.react.flow.data.EdgeDecoration} type in JSON format. */
	String EDGE_DECORATION__TYPE = "EdgeDecoration";

	/** @see #getOwner() */
	String OWNER__PROP = "owner";

	/** @see #getLinePosition() */
	String LINE_POSITION__PROP = "linePosition";

	/** @see #getOffsetPosition() */
	String OFFSET_POSITION__PROP = "offsetPosition";

	/** @see #getContent() */
	String CONTENT__PROP = "content";

	/**
	 * The {@link TreeConnection} or {@link GraphEdge} the decoration is placed on.
	 */
	com.top_logic.react.flow.data.Widget getOwner();

	/**
	 * Checks, whether {@link #getOwner()} has a value.
	 */
	boolean hasOwner();

	/**
	 * A ratio of the length of the edge that determines the position where the content is placed on the edge. 
	 * A value of <code>0.0</code> places the content at the start position of the edge. 
	 * A value of <code>1.0</code> places the content at the end position of the edge.
	 */
	double getLinePosition();

	/**
	 * @see #getLinePosition()
	 */
	com.top_logic.react.flow.data.EdgeDecoration setLinePosition(double value);

	/**
	 * The position of the content box that is matched with the line position.
	 */
	com.top_logic.react.flow.data.OffsetPosition getOffsetPosition();

	/**
	 * @see #getOffsetPosition()
	 */
	com.top_logic.react.flow.data.EdgeDecoration setOffsetPosition(com.top_logic.react.flow.data.OffsetPosition value);

	/**
	 * The content to render relative to the edge.
	 */
	com.top_logic.react.flow.data.Box getContent();

	/**
	 * @see #getContent()
	 */
	com.top_logic.react.flow.data.EdgeDecoration setContent(com.top_logic.react.flow.data.Box value);

	/**
	 * Checks, whether {@link #getContent()} has a value.
	 */
	boolean hasContent();

	@Override
	com.top_logic.react.flow.data.EdgeDecoration setCssClass(String value);

	@Override
	com.top_logic.react.flow.data.EdgeDecoration setUserObject(java.lang.Object value);

	@Override
	com.top_logic.react.flow.data.EdgeDecoration setClientId(String value);

	@Override
	com.top_logic.react.flow.data.EdgeDecoration setRenderInfo(java.lang.Object value);

	@Override
	com.top_logic.react.flow.data.EdgeDecoration setDropTarget(boolean value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.react.flow.data.EdgeDecoration readEdgeDecoration(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		if (in.peek() == de.haumacher.msgbuf.json.JsonToken.NUMBER) {
			return (com.top_logic.react.flow.data.EdgeDecoration) scope.resolveOrFail(in.nextInt());
		}
		in.beginArray();
		String type = in.nextString();
		assert EDGE_DECORATION__TYPE.equals(type);
		int id = in.nextInt();
		com.top_logic.react.flow.data.impl.EdgeDecoration_Impl result = new com.top_logic.react.flow.data.impl.EdgeDecoration_Impl();
		scope.readData(result, id, in);
		in.endArray();
		return result;
	}

	@Override
	default EdgeDecoration self() {
		return this;
	}

}
