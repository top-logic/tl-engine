package com.top_logic.ai.mcp.server.upload;

/**
 * What a client is told about a file it uploaded.
 */
public class UploadedFile extends de.haumacher.msgbuf.data.AbstractDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.mcp.server.upload.UploadedFile} instance.
	 */
	public static com.top_logic.ai.mcp.server.upload.UploadedFile create() {
		return new com.top_logic.ai.mcp.server.upload.UploadedFile();
	}

	/** Identifier for the {@link com.top_logic.ai.mcp.server.upload.UploadedFile} type in JSON format. */
	public static final String UPLOADED_FILE__TYPE = "UploadedFile";

	/** @see #getId() */
	private static final String ID__PROP = "id";

	/** @see #getName() */
	private static final String NAME__PROP = "name";

	/** @see #getSize() */
	private static final String SIZE__PROP = "size";

	private String _id = "";

	private String _name = "";

	private long _size = 0L;

	/**
	 * Creates a {@link UploadedFile} instance.
	 *
	 * @see com.top_logic.ai.mcp.server.upload.UploadedFile#create()
	 */
	protected UploadedFile() {
		super();
	}

	/**
	 * The identifier of the object carrying the file, in the form <code>TypeName:id</code> the tools take.
	 */
	public final String getId() {
		return _id;
	}

	/**
	 * @see #getId()
	 */
	public com.top_logic.ai.mcp.server.upload.UploadedFile setId(String value) {
		internalSetId(value);
		return this;
	}

	/** Internal setter for {@link #getId()} without chain call utility. */
	protected final void internalSetId(String value) {
		_id = value;
	}

	/**
	 * The name of the file.
	 */
	public final String getName() {
		return _name;
	}

	/**
	 * @see #getName()
	 */
	public com.top_logic.ai.mcp.server.upload.UploadedFile setName(String value) {
		internalSetName(value);
		return this;
	}

	/** Internal setter for {@link #getName()} without chain call utility. */
	protected final void internalSetName(String value) {
		_name = value;
	}

	/**
	 * The size of the file in bytes.
	 */
	public final long getSize() {
		return _size;
	}

	/**
	 * @see #getSize()
	 */
	public com.top_logic.ai.mcp.server.upload.UploadedFile setSize(long value) {
		internalSetSize(value);
		return this;
	}

	/** Internal setter for {@link #getSize()} without chain call utility. */
	protected final void internalSetSize(long value) {
		_size = value;
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.mcp.server.upload.UploadedFile readUploadedFile(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.mcp.server.upload.UploadedFile result = new com.top_logic.ai.mcp.server.upload.UploadedFile();
		result.readContent(in);
		return result;
	}

	@Override
	public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		writeContent(out);
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(ID__PROP);
		out.value(getId());
		out.name(NAME__PROP);
		out.value(getName());
		out.name(SIZE__PROP);
		out.value(getSize());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case ID__PROP: setId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case NAME__PROP: setName(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case SIZE__PROP: setSize(in.nextLong()); break;
			default: super.readField(in, field);
		}
	}

}
