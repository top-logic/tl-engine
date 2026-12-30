package com.top_logic.layout.react.state.impl;

/**
 * Implementation of {@link com.top_logic.layout.react.state.FileChooser}.
 */
public class FileChooser_Impl extends de.haumacher.msgbuf.data.AbstractDataObject implements com.top_logic.layout.react.state.FileChooser {

	private String _accept = "";

	private boolean _multiple = false;

	/**
	 * Creates a {@link FileChooser_Impl} instance.
	 *
	 * @see com.top_logic.layout.react.state.FileChooser#create()
	 */
	public FileChooser_Impl() {
		super();
	}

	@Override
	public final String getAccept() {
		return _accept;
	}

	@Override
	public com.top_logic.layout.react.state.FileChooser setAccept(String value) {
		internalSetAccept(value);
		return this;
	}

	/** Internal setter for {@link #getAccept()} without chain call utility. */
	protected final void internalSetAccept(String value) {
		_accept = value;
	}

	@Override
	public final boolean isMultiple() {
		return _multiple;
	}

	@Override
	public com.top_logic.layout.react.state.FileChooser setMultiple(boolean value) {
		internalSetMultiple(value);
		return this;
	}

	/** Internal setter for {@link #isMultiple()} without chain call utility. */
	protected final void internalSetMultiple(boolean value) {
		_multiple = value;
	}

	@Override
	public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		writeContent(out);
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(ACCEPT__PROP);
		out.value(getAccept());
		out.name(MULTIPLE__PROP);
		out.value(isMultiple());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case ACCEPT__PROP: setAccept(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case MULTIPLE__PROP: setMultiple(in.nextBoolean()); break;
			default: super.readField(in, field);
		}
	}

}
