package com.top_logic.react.flow.data.impl;

/**
 * Implementation of {@link com.top_logic.react.flow.data.DropRegion}.
 */
public class DropRegion_Impl extends com.top_logic.react.flow.data.impl.Decoration_Impl implements com.top_logic.react.flow.data.DropRegion {

	private boolean _withArguments = false;

	private transient java.lang.Object _arguments = null;

	/**
	 * Creates a {@link DropRegion_Impl} instance.
	 *
	 * @see com.top_logic.react.flow.data.DropRegion#create()
	 */
	public DropRegion_Impl() {
		super();
	}

	@Override
	public TypeKind kind() {
		return TypeKind.DROP_REGION;
	}

	@Override
	public final boolean isWithArguments() {
		return _withArguments;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setWithArguments(boolean value) {
		internalSetWithArguments(value);
		return this;
	}

	/** Internal setter for {@link #isWithArguments()} without chain call utility. */
	protected final void internalSetWithArguments(boolean value) {
		_listener.beforeSet(this, WITH_ARGUMENTS__PROP, value);
		_withArguments = value;
		_listener.afterChanged(this, WITH_ARGUMENTS__PROP);
	}

	@Override
	public final java.lang.Object getArguments() {
		return _arguments;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setArguments(java.lang.Object value) {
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
	public com.top_logic.react.flow.data.DropRegion setContent(com.top_logic.react.flow.data.Box value) {
		internalSetContent(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setX(double value) {
		internalSetX(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setY(double value) {
		internalSetY(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setWidth(double value) {
		internalSetWidth(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setHeight(double value) {
		internalSetHeight(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setCssClass(String value) {
		internalSetCssClass(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setUserObject(java.lang.Object value) {
		internalSetUserObject(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setClientId(String value) {
		internalSetClientId(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setRenderInfo(java.lang.Object value) {
		internalSetRenderInfo(value);
		return this;
	}

	@Override
	public com.top_logic.react.flow.data.DropRegion setDropTarget(boolean value) {
		internalSetDropTarget(value);
		return this;
	}

	@Override
	public String jsonType() {
		return DROP_REGION__TYPE;
	}

	@SuppressWarnings("hiding")
	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			WITH_ARGUMENTS__PROP, 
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
			case WITH_ARGUMENTS__PROP: return isWithArguments();
			case ARGUMENTS__PROP: return getArguments();
			default: return super.get(field);
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case WITH_ARGUMENTS__PROP: internalSetWithArguments((boolean) value); break;
			case ARGUMENTS__PROP: internalSetArguments((java.lang.Object) value); break;
			default: super.set(field, value); break;
		}
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(scope, out);
		out.name(WITH_ARGUMENTS__PROP);
		out.value(isWithArguments());
	}

	@Override
	public void writeFieldValue(de.haumacher.msgbuf.graph.Scope scope, de.haumacher.msgbuf.json.JsonWriter out, String field) throws java.io.IOException {
		switch (field) {
			case WITH_ARGUMENTS__PROP: {
				out.value(isWithArguments());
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
			case WITH_ARGUMENTS__PROP: setWithArguments(in.nextBoolean()); break;
			default: super.readField(scope, in, field);
		}
	}

	@Override
	public <R,A,E extends Throwable> R visit(com.top_logic.react.flow.data.Decoration.Visitor<R,A,E> v, A arg) throws E {
		return v.visit(this, arg);
	}

}
