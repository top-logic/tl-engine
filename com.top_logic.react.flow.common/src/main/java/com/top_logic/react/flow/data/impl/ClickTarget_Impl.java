package com.top_logic.react.flow.data.impl;

/**
 * Implementation of {@link com.top_logic.react.flow.data.ClickTarget}.
 */
public class ClickTarget_Impl extends com.top_logic.react.flow.data.impl.Decoration_Impl implements com.top_logic.react.flow.data.ClickTarget {

	private final java.util.List<com.top_logic.react.flow.data.MouseButton> _buttons = new de.haumacher.msgbuf.util.ReferenceList<com.top_logic.react.flow.data.MouseButton>() {
		@Override
		protected void beforeAdd(int index, com.top_logic.react.flow.data.MouseButton element) {
			_listener.beforeAdd(ClickTarget_Impl.this, BUTTONS__PROP, index, element);
		}

		@Override
		protected void afterRemove(int index, com.top_logic.react.flow.data.MouseButton element) {
			_listener.afterRemove(ClickTarget_Impl.this, BUTTONS__PROP, index, element);
		}

		@Override
		protected void afterChanged() {
			_listener.afterChanged(ClickTarget_Impl.this, BUTTONS__PROP);
		}
	};

	private boolean _doubleClick = false;

	private boolean _active = true;

	private transient com.top_logic.react.flow.callback.ClickHandler _clickHandler = null;

	private transient java.lang.Object _arguments = null;

	/**
	 * Creates a {@link ClickTarget_Impl} instance.
	 *
	 * @see com.top_logic.react.flow.data.ClickTarget#create()
	 */
	public ClickTarget_Impl() {
		super();
	}

	@Override
	public TypeKind kind() {
		return TypeKind.CLICK_TARGET;
	}

	@Override
	public final java.util.List<com.top_logic.react.flow.data.MouseButton> getButtons() {
		return _buttons;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setButtons(java.util.List<? extends com.top_logic.react.flow.data.MouseButton> value) {
		internalSetButtons(value);
		return this;
	}

	/** Internal setter for {@link #getButtons()} without chain call utility. */
	protected final void internalSetButtons(java.util.List<? extends com.top_logic.react.flow.data.MouseButton> value) {
		if (value == null) throw new IllegalArgumentException("Property 'buttons' cannot be null.");
		_buttons.clear();
		_buttons.addAll(value);
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget addButton(com.top_logic.react.flow.data.MouseButton value) {
		internalAddButton(value);
		return this;
	}

	/** Implementation of {@link #addButton(com.top_logic.react.flow.data.MouseButton)} without chain call utility. */
	protected final void internalAddButton(com.top_logic.react.flow.data.MouseButton value) {
		_buttons.add(value);
	}

	@Override
	public final void removeButton(com.top_logic.react.flow.data.MouseButton value) {
		_buttons.remove(value);
	}

	@Override
	public final boolean isDoubleClick() {
		return _doubleClick;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setDoubleClick(boolean value) {
		internalSetDoubleClick(value);
		return this;
	}

	/** Internal setter for {@link #isDoubleClick()} without chain call utility. */
	protected final void internalSetDoubleClick(boolean value) {
		_listener.beforeSet(this, DOUBLE_CLICK__PROP, value);
		_doubleClick = value;
		_listener.afterChanged(this, DOUBLE_CLICK__PROP);
	}

	@Override
	public final boolean isActive() {
		return _active;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setActive(boolean value) {
		internalSetActive(value);
		return this;
	}

	/** Internal setter for {@link #isActive()} without chain call utility. */
	protected final void internalSetActive(boolean value) {
		_listener.beforeSet(this, ACTIVE__PROP, value);
		_active = value;
		_listener.afterChanged(this, ACTIVE__PROP);
	}

	@Override
	public final com.top_logic.react.flow.callback.ClickHandler getClickHandler() {
		return _clickHandler;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setClickHandler(com.top_logic.react.flow.callback.ClickHandler value) {
		internalSetClickHandler(value);
		return this;
	}

	/** Internal setter for {@link #getClickHandler()} without chain call utility. */
	protected final void internalSetClickHandler(com.top_logic.react.flow.callback.ClickHandler value) {
		_listener.beforeSet(this, CLICK_HANDLER__PROP, value);
		_clickHandler = value;
		_listener.afterChanged(this, CLICK_HANDLER__PROP);
	}

	@Override
	public final boolean hasClickHandler() {
		return _clickHandler != null;
	}

	@Override
	public final java.lang.Object getArguments() {
		return _arguments;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setArguments(java.lang.Object value) {
		internalSetArguments(value);
		return this;
	}

	/** Internal setter for {@link #getArguments()} without chain call utility. */
	protected final void internalSetArguments(java.lang.Object value) {
		_listener.beforeSet(this, ARGUMENTS__PROP, value);
		_arguments = value;
		_listener.afterChanged(this, ARGUMENTS__PROP);
	}

	@Override
	public final boolean hasArguments() {
		return _arguments != null;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setContent(com.top_logic.react.flow.data.Box value) {
		internalSetContent(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setX(double value) {
		internalSetX(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setY(double value) {
		internalSetY(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setWidth(double value) {
		internalSetWidth(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setHeight(double value) {
		internalSetHeight(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setCssClass(String value) {
		internalSetCssClass(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setUserObject(java.lang.Object value) {
		internalSetUserObject(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setClientId(String value) {
		internalSetClientId(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setRenderInfo(java.lang.Object value) {
		internalSetRenderInfo(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.ClickTarget setDropTarget(boolean value) {
		internalSetDropTarget(value);
		return this;
	}

	@Override
	public String jsonType() {
		return CLICK_TARGET__TYPE;
	}

	@SuppressWarnings("hiding")
	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			BUTTONS__PROP, 
			DOUBLE_CLICK__PROP, 
			ACTIVE__PROP, 
			CLICK_HANDLER__PROP, 
			ARGUMENTS__PROP);
		java.util.List<String> tmp = new java.util.ArrayList<>();
		tmp.addAll(com.top_logic.react.flow.data.impl.Decoration_Impl.PROPERTIES);
		tmp.addAll(local);
		PROPERTIES = java.util.Collections.unmodifiableList(tmp);
	}

	@SuppressWarnings("hiding")
	static final java.util.Set<String> TRANSIENT_PROPERTIES;
	static {
		java.util.HashSet<String> tmp = new java.util.HashSet<>();
		tmp.addAll(com.top_logic.react.flow.data.impl.Decoration_Impl.TRANSIENT_PROPERTIES);
		tmp.addAll(java.util.Arrays.asList(
				CLICK_HANDLER__PROP, 
				ARGUMENTS__PROP));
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
			case BUTTONS__PROP: return getButtons();
			case DOUBLE_CLICK__PROP: return isDoubleClick();
			case ACTIVE__PROP: return isActive();
			case CLICK_HANDLER__PROP: return getClickHandler();
			case ARGUMENTS__PROP: return getArguments();
			default: return super.get(field);
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case BUTTONS__PROP: internalSetButtons(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.react.flow.data.MouseButton.class, value)); break;
			case DOUBLE_CLICK__PROP: internalSetDoubleClick((boolean) value); break;
			case ACTIVE__PROP: internalSetActive((boolean) value); break;
			case CLICK_HANDLER__PROP: internalSetClickHandler((com.top_logic.react.flow.callback.ClickHandler) value); break;
			case ARGUMENTS__PROP: internalSetArguments((java.lang.Object) value); break;
			default: super.set(field, value); break;
		}
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(scope, out);
		out.name(BUTTONS__PROP);
		out.beginArray();
		for (com.top_logic.react.flow.data.MouseButton x : getButtons()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(DOUBLE_CLICK__PROP);
		out.value(isDoubleClick());
		out.name(ACTIVE__PROP);
		out.value(isActive());
	}

	@Override
	public void writeFieldValue(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonWriter out, String field) throws java.io.IOException {
		switch (field) {
			case BUTTONS__PROP: {
				out.beginArray();
				for (com.top_logic.react.flow.data.MouseButton x : getButtons()) {
					x.writeTo(out);
				}
				out.endArray();
				break;
			}
			case DOUBLE_CLICK__PROP: {
				out.value(isDoubleClick());
				break;
			}
			case ACTIVE__PROP: {
				out.value(isActive());
				break;
			}
			case CLICK_HANDLER__PROP: {
				if (hasClickHandler()) {
				} else {
					out.nullValue();
				}
				break;
			}
			case ARGUMENTS__PROP: {
				if (hasArguments()) {
				} else {
					out.nullValue();
				}
				break;
			}
			default: super.writeFieldValue(scope, out, field);
		}
	}

	@Override
	public void readField(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case BUTTONS__PROP: {
				java.util.List<com.top_logic.react.flow.data.MouseButton> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.react.flow.data.MouseButton.readMouseButton(in));
				}
				in.endArray();
				setButtons(newValue);
			}
			break;
			case DOUBLE_CLICK__PROP: setDoubleClick(in.nextBoolean()); break;
			case ACTIVE__PROP: setActive(in.nextBoolean()); break;
			default: super.readField(scope, in, field);
		}
	}

	@Override
	public void writeElement(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonWriter out, String field, Object element) throws java.io.IOException {
		switch (field) {
			case BUTTONS__PROP: {
				((com.top_logic.react.flow.data.MouseButton) element).writeTo(out);
				break;
			}
			default: super.writeElement(scope, out, field, element);
		}
	}

	@Override
	public Object readElement(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case BUTTONS__PROP: {
				return com.top_logic.react.flow.data.MouseButton.readMouseButton(in);
			}
			default: return super.readElement(scope, in, field);
		}
	}

	@Override
	public <R,A,E extends Throwable> R visit(com.top_logic.react.flow.data.Decoration.Visitor<R,A,E> v, A arg) throws E {
		return v.visit(this, arg);
	}

}
