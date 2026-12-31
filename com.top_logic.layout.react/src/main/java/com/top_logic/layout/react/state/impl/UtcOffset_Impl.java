package com.top_logic.layout.react.state.impl;

/**
 * Implementation of {@link com.top_logic.layout.react.state.UtcOffset}.
 */
public class UtcOffset_Impl extends de.haumacher.msgbuf.data.AbstractDataObject implements com.top_logic.layout.react.state.UtcOffset {

	private long _offset = 0L;

	private Long _from = null;

	/**
	 * Creates a {@link UtcOffset_Impl} instance.
	 *
	 * @see com.top_logic.layout.react.state.UtcOffset#create()
	 */
	public UtcOffset_Impl() {
		super();
	}

	@Override
	public final long getOffset() {
		return _offset;
	}

	@Override
	public com.top_logic.layout.react.state.UtcOffset setOffset(long value) {
		internalSetOffset(value);
		return this;
	}

	/** Internal setter for {@link #getOffset()} without chain call utility. */
	protected final void internalSetOffset(long value) {
		_offset = value;
	}

	@Override
	public final Long getFrom() {
		return _from;
	}

	@Override
	public com.top_logic.layout.react.state.UtcOffset setFrom(Long value) {
		internalSetFrom(value);
		return this;
	}

	/** Internal setter for {@link #getFrom()} without chain call utility. */
	protected final void internalSetFrom(Long value) {
		_from = value;
	}

	@Override
	public final boolean hasFrom() {
		return _from != null;
	}

	@Override
	public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		writeContent(out);
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(OFFSET__PROP);
		out.value(getOffset());
		if (hasFrom()) {
			out.name(FROM__PROP);
			out.value(getFrom());
		}
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case OFFSET__PROP: setOffset(in.nextLong()); break;
			case FROM__PROP: setFrom(in.nextLong()); break;
			default: super.readField(in, field);
		}
	}

}
