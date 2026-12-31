package com.top_logic.react.flow.data;

/**
 * A box that reacts on interactive mouse click events invoking a callback.
 */
public interface ClickTarget extends com.top_logic.react.flow.data.Decoration, com.top_logic.react.flow.operations.ClickTargetOperations {

	/**
	 * Creates a {@link com.top_logic.react.flow.data.ClickTarget} instance.
	 */
	static com.top_logic.react.flow.data.ClickTarget create() {
		return new com.top_logic.react.flow.data.impl.ClickTarget_Impl();
	}

	/** Identifier for the {@link com.top_logic.react.flow.data.ClickTarget} type in JSON format. */
	String CLICK_TARGET__TYPE = "ClickTarget";

	/** @see #getButtons() */
	String BUTTONS__PROP = "buttons";

	/** @see #isDoubleClick() */
	String DOUBLE_CLICK__PROP = "doubleClick";

	/** @see #isActive() */
	String ACTIVE__PROP = "active";

	/** @see #getClickHandler() */
	String CLICK_HANDLER__PROP = "clickHandler";

	/** @see #getArguments() */
	String ARGUMENTS__PROP = "arguments";

	/**
	 * The mouse buttons to react on. Without any, the element reacts on the {@link MouseButton#LEFT left} one.
	 */
	java.util.List<com.top_logic.react.flow.data.MouseButton> getButtons();

	/**
	 * @see #getButtons()
	 */
	com.top_logic.react.flow.data.ClickTarget setButtons(java.util.List<? extends com.top_logic.react.flow.data.MouseButton> value);

	/**
	 * Adds a value to the {@link #getButtons()} list.
	 */
	com.top_logic.react.flow.data.ClickTarget addButton(com.top_logic.react.flow.data.MouseButton value);

	/**
	 * Removes a value from the {@link #getButtons()} list.
	 */
	void removeButton(com.top_logic.react.flow.data.MouseButton value);

	/**
	 * Whether to only react when a double click occurs.
	 */
	boolean isDoubleClick();

	/**
	 * @see #isDoubleClick()
	 */
	com.top_logic.react.flow.data.ClickTarget setDoubleClick(boolean value);

	/**
	 * Whether the element reacts on a click.
	 *
	 * <p>
	 * Derived state the server keeps in sync with the {@link #getClickHandler()}, see
	 * {@link com.top_logic.react.flow.operations.ClickTargetOperations#isActiveByDefinition()}. An
	 * element that is not active behaves as its content does without a click target: a click reaches
	 * the elements around it.
	 * </p>
	 */
	boolean isActive();

	/**
	 * @see #isActive()
	 */
	com.top_logic.react.flow.data.ClickTarget setActive(boolean value);

	/**
	 * Server-side-only field to store the callback to invoke when the element is clicked.
	 */
	com.top_logic.react.flow.callback.ClickHandler getClickHandler();

	/**
	 * @see #getClickHandler()
	 */
	com.top_logic.react.flow.data.ClickTarget setClickHandler(com.top_logic.react.flow.callback.ClickHandler value);

	/**
	 * Checks, whether {@link #getClickHandler()} has a value.
	 */
	boolean hasClickHandler();

	/**
	 * Server-side-only field to store the further values the {@link #getClickHandler()} uses: a map from
	 * the names of its parameters to their values, {@code null} for none.
	 */
	java.lang.Object getArguments();

	/**
	 * @see #getArguments()
	 */
	com.top_logic.react.flow.data.ClickTarget setArguments(java.lang.Object value);

	/**
	 * Checks, whether {@link #getArguments()} has a value.
	 */
	boolean hasArguments();

	@Override
	com.top_logic.react.flow.data.ClickTarget setContent(com.top_logic.react.flow.data.Box value);

	@Override
	com.top_logic.react.flow.data.ClickTarget setX(double value);

	@Override
	com.top_logic.react.flow.data.ClickTarget setY(double value);

	@Override
	com.top_logic.react.flow.data.ClickTarget setWidth(double value);

	@Override
	com.top_logic.react.flow.data.ClickTarget setHeight(double value);

	@Override
	com.top_logic.react.flow.data.ClickTarget setCssClass(String value);

	@Override
	com.top_logic.react.flow.data.ClickTarget setUserObject(java.lang.Object value);

	@Override
	com.top_logic.react.flow.data.ClickTarget setClientId(String value);

	@Override
	com.top_logic.react.flow.data.ClickTarget setRenderInfo(java.lang.Object value);

	@Override
	com.top_logic.react.flow.data.ClickTarget setDropTarget(boolean value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.react.flow.data.ClickTarget readClickTarget(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		if (in.peek() == de.haumacher.msgbuf.json.JsonToken.NUMBER) {
			return (com.top_logic.react.flow.data.ClickTarget) scope.resolveOrFail(in.nextInt());
		}
		in.beginArray();
		String type = in.nextString();
		assert CLICK_TARGET__TYPE.equals(type);
		int id = in.nextInt();
		com.top_logic.react.flow.data.impl.ClickTarget_Impl result = new com.top_logic.react.flow.data.impl.ClickTarget_Impl();
		scope.readData(result, id, in);
		in.endArray();
		return result;
	}

	@Override
	default ClickTarget self() {
		return this;
	}

}
