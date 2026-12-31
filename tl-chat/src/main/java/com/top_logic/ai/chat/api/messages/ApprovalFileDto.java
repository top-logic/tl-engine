package com.top_logic.ai.chat.api.messages;

/**
 * A file of an {@link ApprovalPreviewDto}.
 */
public class ApprovalFileDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.ApprovalFileDto} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.ApprovalFileDto create() {
		return new com.top_logic.ai.chat.api.messages.ApprovalFileDto();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.ApprovalFileDto} type in JSON format. */
	public static final String APPROVAL_FILE_DTO__TYPE = "ApprovalFileDto";

	/** @see #getFile() */
	public static final String FILE__PROP = "file";

	/** @see #getNote() */
	public static final String NOTE__PROP = "note";

	private com.top_logic.ai.chat.api.messages.MessageFileDto _file = null;

	private String _note = "";

	/**
	 * Creates a {@link ApprovalFileDto} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.ApprovalFileDto#create()
	 */
	protected ApprovalFileDto() {
		super();
	}

	/**
	 * The file. Its {@link MessageFileDto#getFileId()} is empty for a file that is not stored in the
	 * conversation.
	 */
	public final com.top_logic.ai.chat.api.messages.MessageFileDto getFile() {
		return _file;
	}

	/**
	 * @see #getFile()
	 */
	public com.top_logic.ai.chat.api.messages.ApprovalFileDto setFile(com.top_logic.ai.chat.api.messages.MessageFileDto value) {
		internalSetFile(value);
		return this;
	}

	/** Internal setter for {@link #getFile()} without chain call utility. */
	protected final void internalSetFile(com.top_logic.ai.chat.api.messages.MessageFileDto value) {
		_file = value;
	}

	/**
	 * Checks, whether {@link #getFile()} has a value.
	 */
	public final boolean hasFile() {
		return _file != null;
	}

	/**
	 * What the reader has to know about the content, in the reader's language; empty for nothing.
	 */
	public final String getNote() {
		return _note;
	}

	/**
	 * @see #getNote()
	 */
	public com.top_logic.ai.chat.api.messages.ApprovalFileDto setNote(String value) {
		internalSetNote(value);
		return this;
	}

	/** Internal setter for {@link #getNote()} without chain call utility. */
	protected final void internalSetNote(String value) {
		_note = value;
	}

	@Override
	public String jsonType() {
		return APPROVAL_FILE_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			FILE__PROP, 
			NOTE__PROP);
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
			case FILE__PROP: return getFile();
			case NOTE__PROP: return getNote();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case FILE__PROP: internalSetFile((com.top_logic.ai.chat.api.messages.MessageFileDto) value); break;
			case NOTE__PROP: internalSetNote((String) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.ApprovalFileDto readApprovalFileDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.ApprovalFileDto result = new com.top_logic.ai.chat.api.messages.ApprovalFileDto();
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
		if (hasFile()) {
			out.name(FILE__PROP);
			getFile().writeTo(out);
		}
		out.name(NOTE__PROP);
		out.value(getNote());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case FILE__PROP: setFile(com.top_logic.ai.chat.api.messages.MessageFileDto.readMessageFileDto(in)); break;
			case NOTE__PROP: setNote(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			default: super.readField(in, field);
		}
	}

}
