package com.top_logic.ai.chat.api.messages;

/**
 * What a call will send, for the card that asks to approve it. A UI shows all texts as plain text
 * and makes invisible characters visible.
 */
public class ApprovalPreviewDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.ApprovalPreviewDto} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.ApprovalPreviewDto create() {
		return new com.top_logic.ai.chat.api.messages.ApprovalPreviewDto();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.ApprovalPreviewDto} type in JSON format. */
	public static final String APPROVAL_PREVIEW_DTO__TYPE = "ApprovalPreviewDto";

	/** @see #getTitle() */
	public static final String TITLE__PROP = "title";

	/** @see #getFields() */
	public static final String FIELDS__PROP = "fields";

	/** @see #getFiles() */
	public static final String FILES__PROP = "files";

	/** @see #isStaysInside() */
	public static final String STAYS_INSIDE__PROP = "staysInside";

	private String _title = "";

	private final java.util.List<com.top_logic.ai.chat.api.messages.ApprovalFieldDto> _fields = new java.util.ArrayList<>();

	private final java.util.List<com.top_logic.ai.chat.api.messages.ApprovalFileDto> _files = new java.util.ArrayList<>();

	private boolean _staysInside = false;

	/**
	 * Creates a {@link ApprovalPreviewDto} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.ApprovalPreviewDto#create()
	 */
	protected ApprovalPreviewDto() {
		super();
	}

	/**
	 * What the call does, in the language of the reader, which a UI shows in place of the name of the
	 * tool; empty for a tool without such a name.
	 */
	public final String getTitle() {
		return _title;
	}

	/**
	 * @see #getTitle()
	 */
	public com.top_logic.ai.chat.api.messages.ApprovalPreviewDto setTitle(String value) {
		internalSetTitle(value);
		return this;
	}

	/** Internal setter for {@link #getTitle()} without chain call utility. */
	protected final void internalSetTitle(String value) {
		_title = value;
	}

	/**
	 * The texts, in the order to show them.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.ApprovalFieldDto> getFields() {
		return _fields;
	}

	/**
	 * @see #getFields()
	 */
	public com.top_logic.ai.chat.api.messages.ApprovalPreviewDto setFields(java.util.List<? extends com.top_logic.ai.chat.api.messages.ApprovalFieldDto> value) {
		internalSetFields(value);
		return this;
	}

	/** Internal setter for {@link #getFields()} without chain call utility. */
	protected final void internalSetFields(java.util.List<? extends com.top_logic.ai.chat.api.messages.ApprovalFieldDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'fields' cannot be null.");
		_fields.clear();
		_fields.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getFields()} list.
	 */
	public com.top_logic.ai.chat.api.messages.ApprovalPreviewDto addField(com.top_logic.ai.chat.api.messages.ApprovalFieldDto value) {
		internalAddField(value);
		return this;
	}

	/** Implementation of {@link #addField(com.top_logic.ai.chat.api.messages.ApprovalFieldDto)} without chain call utility. */
	protected final void internalAddField(com.top_logic.ai.chat.api.messages.ApprovalFieldDto value) {
		_fields.add(value);
	}

	/**
	 * Removes a value from the {@link #getFields()} list.
	 */
	public final void removeField(com.top_logic.ai.chat.api.messages.ApprovalFieldDto value) {
		_fields.remove(value);
	}

	/**
	 * The files the call sends along.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.ApprovalFileDto> getFiles() {
		return _files;
	}

	/**
	 * @see #getFiles()
	 */
	public com.top_logic.ai.chat.api.messages.ApprovalPreviewDto setFiles(java.util.List<? extends com.top_logic.ai.chat.api.messages.ApprovalFileDto> value) {
		internalSetFiles(value);
		return this;
	}

	/** Internal setter for {@link #getFiles()} without chain call utility. */
	protected final void internalSetFiles(java.util.List<? extends com.top_logic.ai.chat.api.messages.ApprovalFileDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'files' cannot be null.");
		_files.clear();
		_files.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getFiles()} list.
	 */
	public com.top_logic.ai.chat.api.messages.ApprovalPreviewDto addFile(com.top_logic.ai.chat.api.messages.ApprovalFileDto value) {
		internalAddFile(value);
		return this;
	}

	/** Implementation of {@link #addFile(com.top_logic.ai.chat.api.messages.ApprovalFileDto)} without chain call utility. */
	protected final void internalAddFile(com.top_logic.ai.chat.api.messages.ApprovalFileDto value) {
		_files.add(value);
	}

	/**
	 * Removes a value from the {@link #getFiles()} list.
	 */
	public final void removeFile(com.top_logic.ai.chat.api.messages.ApprovalFileDto value) {
		_files.remove(value);
	}

	/**
	 * Whether what the call sends stays in this application, although its tool is one that sends data out.
	 */
	public final boolean isStaysInside() {
		return _staysInside;
	}

	/**
	 * @see #isStaysInside()
	 */
	public com.top_logic.ai.chat.api.messages.ApprovalPreviewDto setStaysInside(boolean value) {
		internalSetStaysInside(value);
		return this;
	}

	/** Internal setter for {@link #isStaysInside()} without chain call utility. */
	protected final void internalSetStaysInside(boolean value) {
		_staysInside = value;
	}

	@Override
	public String jsonType() {
		return APPROVAL_PREVIEW_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			TITLE__PROP, 
			FIELDS__PROP, 
			FILES__PROP, 
			STAYS_INSIDE__PROP);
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
			case TITLE__PROP: return getTitle();
			case FIELDS__PROP: return getFields();
			case FILES__PROP: return getFiles();
			case STAYS_INSIDE__PROP: return isStaysInside();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case TITLE__PROP: internalSetTitle((String) value); break;
			case FIELDS__PROP: internalSetFields(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.ApprovalFieldDto.class, value)); break;
			case FILES__PROP: internalSetFiles(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.ApprovalFileDto.class, value)); break;
			case STAYS_INSIDE__PROP: internalSetStaysInside((boolean) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.ApprovalPreviewDto readApprovalPreviewDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.ApprovalPreviewDto result = new com.top_logic.ai.chat.api.messages.ApprovalPreviewDto();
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
		out.name(TITLE__PROP);
		out.value(getTitle());
		out.name(FIELDS__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.ApprovalFieldDto x : getFields()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(FILES__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.ApprovalFileDto x : getFiles()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(STAYS_INSIDE__PROP);
		out.value(isStaysInside());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case TITLE__PROP: setTitle(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case FIELDS__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.ApprovalFieldDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.ApprovalFieldDto.readApprovalFieldDto(in));
				}
				in.endArray();
				setFields(newValue);
			}
			break;
			case FILES__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.ApprovalFileDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.ApprovalFileDto.readApprovalFileDto(in));
				}
				in.endArray();
				setFiles(newValue);
			}
			break;
			case STAYS_INSIDE__PROP: setStaysInside(in.nextBoolean()); break;
			default: super.readField(in, field);
		}
	}

}
