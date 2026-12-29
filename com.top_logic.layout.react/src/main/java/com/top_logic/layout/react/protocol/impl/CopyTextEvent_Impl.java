package com.top_logic.layout.react.protocol.impl;

/**
 * Implementation of {@link com.top_logic.layout.react.protocol.CopyTextEvent}.
 */
public class CopyTextEvent_Impl extends com.top_logic.layout.react.protocol.impl.SSEEvent_Impl implements com.top_logic.layout.react.protocol.CopyTextEvent {

	private String _key = "";

	private String _text = "";

	private boolean _confirm = true;

	/**
	 * Creates a {@link CopyTextEvent_Impl} instance.
	 *
	 * @see com.top_logic.layout.react.protocol.CopyTextEvent#create()
	 */
	public CopyTextEvent_Impl() {
		super();
	}

	@Override
	public TypeKind kind() {
		return TypeKind.COPY_TEXT_EVENT;
	}

	@Override
	public final String getKey() {
		return _key;
	}

	@Override
	public com.top_logic.layout.react.protocol.CopyTextEvent setKey(String value) {
		internalSetKey(value);
		return this;
	}

	/** Internal setter for {@link #getKey()} without chain call utility. */
	protected final void internalSetKey(String value) {
		_key = value;
	}

	@Override
	public final String getText() {
		return _text;
	}

	@Override
	public com.top_logic.layout.react.protocol.CopyTextEvent setText(String value) {
		internalSetText(value);
		return this;
	}

	/** Internal setter for {@link #getText()} without chain call utility. */
	protected final void internalSetText(String value) {
		_text = value;
	}

	@Override
	public final boolean isConfirm() {
		return _confirm;
	}

	@Override
	public com.top_logic.layout.react.protocol.CopyTextEvent setConfirm(boolean value) {
		internalSetConfirm(value);
		return this;
	}

	/** Internal setter for {@link #isConfirm()} without chain call utility. */
	protected final void internalSetConfirm(boolean value) {
		_confirm = value;
	}

	@Override
	public String jsonType() {
		return COPY_TEXT_EVENT__TYPE;
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(KEY__PROP);
		out.value(getKey());
		out.name(TEXT__PROP);
		out.value(getText());
		out.name(CONFIRM__PROP);
		out.value(isConfirm());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case KEY__PROP: setKey(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TEXT__PROP: setText(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case CONFIRM__PROP: setConfirm(in.nextBoolean()); break;
			default: super.readField(in, field);
		}
	}

	@Override
	public <R,A,E extends Throwable> R visit(com.top_logic.layout.react.protocol.SSEEvent.Visitor<R,A,E> v, A arg) throws E {
		return v.visit(this, arg);
	}

}
