package com.top_logic.ai.core.session.persist.messages;

/**
 * A stored file that belongs to a message; see {@code Part.FilePart}. Its content is not part of the transcript.
 */
public class FilePartDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.core.session.persist.messages.FilePartDto} instance.
	 */
	public static com.top_logic.ai.core.session.persist.messages.FilePartDto create() {
		return new com.top_logic.ai.core.session.persist.messages.FilePartDto();
	}

	/** Identifier for the {@link com.top_logic.ai.core.session.persist.messages.FilePartDto} type in JSON format. */
	public static final String FILE_PART_DTO__TYPE = "FilePartDto";

	/** @see #getFileId() */
	public static final String FILE_ID__PROP = "fileId";

	/** @see #getName() */
	public static final String NAME__PROP = "name";

	/** @see #getMediaType() */
	public static final String MEDIA_TYPE__PROP = "mediaType";

	/** @see #getSize() */
	public static final String SIZE__PROP = "size";

	private String _fileId = "";

	private String _name = "";

	private String _mediaType = "";

	private long _size = 0L;

	/**
	 * Creates a {@link FilePartDto} instance.
	 *
	 * @see com.top_logic.ai.core.session.persist.messages.FilePartDto#create()
	 */
	protected FilePartDto() {
		super();
	}

	/**
	 * The identifier of the stored file, as the tools accept it.
	 */
	public final String getFileId() {
		return _fileId;
	}

	/**
	 * @see #getFileId()
	 */
	public com.top_logic.ai.core.session.persist.messages.FilePartDto setFileId(String value) {
		internalSetFileId(value);
		return this;
	}

	/** Internal setter for {@link #getFileId()} without chain call utility. */
	protected final void internalSetFileId(String value) {
		_fileId = value;
	}

	/**
	 * The file name; empty when it is not known.
	 */
	public final String getName() {
		return _name;
	}

	/**
	 * @see #getName()
	 */
	public com.top_logic.ai.core.session.persist.messages.FilePartDto setName(String value) {
		internalSetName(value);
		return this;
	}

	/** Internal setter for {@link #getName()} without chain call utility. */
	protected final void internalSetName(String value) {
		_name = value;
	}

	/**
	 * The MIME type of the file.
	 */
	public final String getMediaType() {
		return _mediaType;
	}

	/**
	 * @see #getMediaType()
	 */
	public com.top_logic.ai.core.session.persist.messages.FilePartDto setMediaType(String value) {
		internalSetMediaType(value);
		return this;
	}

	/** Internal setter for {@link #getMediaType()} without chain call utility. */
	protected final void internalSetMediaType(String value) {
		_mediaType = value;
	}

	/**
	 * The number of bytes of the file.
	 */
	public final long getSize() {
		return _size;
	}

	/**
	 * @see #getSize()
	 */
	public com.top_logic.ai.core.session.persist.messages.FilePartDto setSize(long value) {
		internalSetSize(value);
		return this;
	}

	/** Internal setter for {@link #getSize()} without chain call utility. */
	protected final void internalSetSize(long value) {
		_size = value;
	}

	@Override
	public String jsonType() {
		return FILE_PART_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			FILE_ID__PROP, 
			NAME__PROP, 
			MEDIA_TYPE__PROP, 
			SIZE__PROP);
		PROPERTIES = java.util.Collections.unmodifiableList(local);
	}

	static final java.util.Set<String> TRANSIENT_PROPERTIES;
	static {
		java.util.HashSet<String> tmp = new java.util.HashSet<>();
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
			case FILE_ID__PROP: return getFileId();
			case NAME__PROP: return getName();
			case MEDIA_TYPE__PROP: return getMediaType();
			case SIZE__PROP: return getSize();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case FILE_ID__PROP: internalSetFileId((String) value); break;
			case NAME__PROP: internalSetName((String) value); break;
			case MEDIA_TYPE__PROP: internalSetMediaType((String) value); break;
			case SIZE__PROP: internalSetSize((long) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.core.session.persist.messages.FilePartDto readFilePartDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.core.session.persist.messages.FilePartDto result = new com.top_logic.ai.core.session.persist.messages.FilePartDto();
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
		out.name(FILE_ID__PROP);
		out.value(getFileId());
		out.name(NAME__PROP);
		out.value(getName());
		out.name(MEDIA_TYPE__PROP);
		out.value(getMediaType());
		out.name(SIZE__PROP);
		out.value(getSize());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case FILE_ID__PROP: setFileId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case NAME__PROP: setName(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case MEDIA_TYPE__PROP: setMediaType(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case SIZE__PROP: setSize(in.nextLong()); break;
			default: super.readField(in, field);
		}
	}

}
