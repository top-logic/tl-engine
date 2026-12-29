package com.top_logic.ai.core.session.persist.messages;

/**
 * One piece of message content.
 */
public class PersistedContent extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.core.session.persist.messages.PersistedContent} instance.
	 */
	public static com.top_logic.ai.core.session.persist.messages.PersistedContent create() {
		return new com.top_logic.ai.core.session.persist.messages.PersistedContent();
	}

	/** Identifier for the {@link com.top_logic.ai.core.session.persist.messages.PersistedContent} type in JSON format. */
	public static final String PERSISTED_CONTENT__TYPE = "PersistedContent";

	/** @see #getType() */
	public static final String TYPE__PROP = "type";

	/** @see #getText() */
	public static final String TEXT__PROP = "text";

	/** @see #getContinuityToken() */
	public static final String CONTINUITY_TOKEN__PROP = "continuityToken";

	/** @see #getProvider() */
	public static final String PROVIDER__PROP = "provider";

	/** @see #getPrefixFingerprint() */
	public static final String PREFIX_FINGERPRINT__PROP = "prefixFingerprint";

	/** @see #isRedacted() */
	public static final String REDACTED__PROP = "redacted";

	/** @see #getToolCallId() */
	public static final String TOOL_CALL_ID__PROP = "toolCallId";

	/** @see #getToolName() */
	public static final String TOOL_NAME__PROP = "toolName";

	/** @see #getArguments() */
	public static final String ARGUMENTS__PROP = "arguments";

	/** @see #getUrl() */
	public static final String URL__PROP = "url";

	/** @see #getData() */
	public static final String DATA__PROP = "data";

	/** @see #getMediaType() */
	public static final String MEDIA_TYPE__PROP = "mediaType";

	/** @see #getName() */
	public static final String NAME__PROP = "name";

	/** @see #getFileId() */
	public static final String FILE_ID__PROP = "fileId";

	/** @see #getSize() */
	public static final String SIZE__PROP = "size";

	private String _type = "";

	private String _text = "";

	private String _continuityToken = "";

	private String _provider = "";

	private String _prefixFingerprint = "";

	private boolean _redacted = false;

	private String _toolCallId = "";

	private String _toolName = "";

	private String _arguments = "";

	private String _url = "";

	private String _data = "";

	private String _mediaType = "";

	private String _name = "";

	private String _fileId = "";

	private long _size = 0L;

	/**
	 * Creates a {@link PersistedContent} instance.
	 *
	 * @see com.top_logic.ai.core.session.persist.messages.PersistedContent#create()
	 */
	protected PersistedContent() {
		super();
	}

	/**
	 * Discriminator for the content type.
	 */
	public final String getType() {
		return _type;
	}

	/**
	 * @see #getType()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setType(String value) {
		internalSetType(value);
		return this;
	}

	/** Internal setter for {@link #getType()} without chain call utility. */
	protected final void internalSetType(String value) {
		_type = value;
	}

	/**
	 * The text, for text and thinking content.
	 */
	public final String getText() {
		return _text;
	}

	/**
	 * @see #getText()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setText(String value) {
		internalSetText(value);
		return this;
	}

	/** Internal setter for {@link #getText()} without chain call utility. */
	protected final void internalSetText(String value) {
		_text = value;
	}

	/**
	 * Opaque provider token for multi-turn continuity, for thinking content.
	 */
	public final String getContinuityToken() {
		return _continuityToken;
	}

	/**
	 * @see #getContinuityToken()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setContinuityToken(String value) {
		internalSetContinuityToken(value);
		return this;
	}

	/** Internal setter for {@link #getContinuityToken()} without chain call utility. */
	protected final void internalSetContinuityToken(String value) {
		_continuityToken = value;
	}

	/**
	 * Catalog ID of the provider that produced the block, e.g. "anthropic".
	 *
	 * <p>
	 * A continuity token only means something to the provider that minted it, so the origin has to
	 * survive persistence: without it a reloaded conversation cannot tell whether a thinking block
	 * may be replayed to the model now in force. Absent in transcripts written before this field.
	 * </p>
	 */
	public final String getProvider() {
		return _provider;
	}

	/**
	 * @see #getProvider()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setProvider(String value) {
		internalSetProvider(value);
		return this;
	}

	/** Internal setter for {@link #getProvider()} without chain call utility. */
	protected final void internalSetProvider(String value) {
		_provider = value;
	}

	/**
	 * Fingerprint of the request the block answers: its system prompt, tools and messages.
	 *
	 * <p>
	 * Some providers bind the continuity token to everything that precedes the block, so it is given
	 * back only behind the same prefix. Empty when it was not recorded.
	 * </p>
	 */
	public final String getPrefixFingerprint() {
		return _prefixFingerprint;
	}

	/**
	 * @see #getPrefixFingerprint()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setPrefixFingerprint(String value) {
		internalSetPrefixFingerprint(value);
		return this;
	}

	/** Internal setter for {@link #getPrefixFingerprint()} without chain call utility. */
	protected final void internalSetPrefixFingerprint(String value) {
		_prefixFingerprint = value;
	}

	/**
	 * Whether the provider keeps the reasoning of the block to itself: the text is empty, and
	 * {@link #getContinuityToken()} is its whole content. There is nothing to show for such a block.
	 */
	public final boolean isRedacted() {
		return _redacted;
	}

	/**
	 * @see #isRedacted()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setRedacted(boolean value) {
		internalSetRedacted(value);
		return this;
	}

	/** Internal setter for {@link #isRedacted()} without chain call utility. */
	protected final void internalSetRedacted(boolean value) {
		_redacted = value;
	}

	/**
	 * ID of the tool call, for tool call content.
	 */
	public final String getToolCallId() {
		return _toolCallId;
	}

	/**
	 * @see #getToolCallId()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setToolCallId(String value) {
		internalSetToolCallId(value);
		return this;
	}

	/** Internal setter for {@link #getToolCallId()} without chain call utility. */
	protected final void internalSetToolCallId(String value) {
		_toolCallId = value;
	}

	/**
	 * Name of the called tool, for tool call content; of the referenced tool, for tool reference content.
	 */
	public final String getToolName() {
		return _toolName;
	}

	/**
	 * @see #getToolName()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setToolName(String value) {
		internalSetToolName(value);
		return this;
	}

	/** Internal setter for {@link #getToolName()} without chain call utility. */
	protected final void internalSetToolName(String value) {
		_toolName = value;
	}

	/**
	 * JSON-encoded arguments, for tool call content.
	 */
	public final String getArguments() {
		return _arguments;
	}

	/**
	 * @see #getArguments()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setArguments(String value) {
		internalSetArguments(value);
		return this;
	}

	/** Internal setter for {@link #getArguments()} without chain call utility. */
	protected final void internalSetArguments(String value) {
		_arguments = value;
	}

	/**
	 * The image URL, for image content.
	 */
	public final String getUrl() {
		return _url;
	}

	/**
	 * @see #getUrl()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setUrl(String value) {
		internalSetUrl(value);
		return this;
	}

	/** Internal setter for {@link #getUrl()} without chain call utility. */
	protected final void internalSetUrl(String value) {
		_url = value;
	}

	/**
	 * The base64-encoded document, for PDF content.
	 */
	public final String getData() {
		return _data;
	}

	/**
	 * @see #getData()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setData(String value) {
		internalSetData(value);
		return this;
	}

	/** Internal setter for {@link #getData()} without chain call utility. */
	protected final void internalSetData(String value) {
		_data = value;
	}

	/**
	 * The media type, for image, PDF and file content.
	 */
	public final String getMediaType() {
		return _mediaType;
	}

	/**
	 * @see #getMediaType()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setMediaType(String value) {
		internalSetMediaType(value);
		return this;
	}

	/** Internal setter for {@link #getMediaType()} without chain call utility. */
	protected final void internalSetMediaType(String value) {
		_mediaType = value;
	}

	/**
	 * The file name, for image, PDF and file content. Empty when it is not known.
	 */
	public final String getName() {
		return _name;
	}

	/**
	 * @see #getName()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setName(String value) {
		internalSetName(value);
		return this;
	}

	/** Internal setter for {@link #getName()} without chain call utility. */
	protected final void internalSetName(String value) {
		_name = value;
	}

	/**
	 * The identifier of the stored file, for file content.
	 */
	public final String getFileId() {
		return _fileId;
	}

	/**
	 * @see #getFileId()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setFileId(String value) {
		internalSetFileId(value);
		return this;
	}

	/** Internal setter for {@link #getFileId()} without chain call utility. */
	protected final void internalSetFileId(String value) {
		_fileId = value;
	}

	/**
	 * The number of bytes of the file, for file content; negative when it is not known.
	 */
	public final long getSize() {
		return _size;
	}

	/**
	 * @see #getSize()
	 */
	public com.top_logic.ai.core.session.persist.messages.PersistedContent setSize(long value) {
		internalSetSize(value);
		return this;
	}

	/** Internal setter for {@link #getSize()} without chain call utility. */
	protected final void internalSetSize(long value) {
		_size = value;
	}

	@Override
	public String jsonType() {
		return PERSISTED_CONTENT__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			TYPE__PROP, 
			TEXT__PROP, 
			CONTINUITY_TOKEN__PROP, 
			PROVIDER__PROP, 
			PREFIX_FINGERPRINT__PROP, 
			REDACTED__PROP, 
			TOOL_CALL_ID__PROP, 
			TOOL_NAME__PROP, 
			ARGUMENTS__PROP, 
			URL__PROP, 
			DATA__PROP, 
			MEDIA_TYPE__PROP, 
			NAME__PROP, 
			FILE_ID__PROP, 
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
			case TYPE__PROP: return getType();
			case TEXT__PROP: return getText();
			case CONTINUITY_TOKEN__PROP: return getContinuityToken();
			case PROVIDER__PROP: return getProvider();
			case PREFIX_FINGERPRINT__PROP: return getPrefixFingerprint();
			case REDACTED__PROP: return isRedacted();
			case TOOL_CALL_ID__PROP: return getToolCallId();
			case TOOL_NAME__PROP: return getToolName();
			case ARGUMENTS__PROP: return getArguments();
			case URL__PROP: return getUrl();
			case DATA__PROP: return getData();
			case MEDIA_TYPE__PROP: return getMediaType();
			case NAME__PROP: return getName();
			case FILE_ID__PROP: return getFileId();
			case SIZE__PROP: return getSize();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case TYPE__PROP: internalSetType((String) value); break;
			case TEXT__PROP: internalSetText((String) value); break;
			case CONTINUITY_TOKEN__PROP: internalSetContinuityToken((String) value); break;
			case PROVIDER__PROP: internalSetProvider((String) value); break;
			case PREFIX_FINGERPRINT__PROP: internalSetPrefixFingerprint((String) value); break;
			case REDACTED__PROP: internalSetRedacted((boolean) value); break;
			case TOOL_CALL_ID__PROP: internalSetToolCallId((String) value); break;
			case TOOL_NAME__PROP: internalSetToolName((String) value); break;
			case ARGUMENTS__PROP: internalSetArguments((String) value); break;
			case URL__PROP: internalSetUrl((String) value); break;
			case DATA__PROP: internalSetData((String) value); break;
			case MEDIA_TYPE__PROP: internalSetMediaType((String) value); break;
			case NAME__PROP: internalSetName((String) value); break;
			case FILE_ID__PROP: internalSetFileId((String) value); break;
			case SIZE__PROP: internalSetSize((long) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.core.session.persist.messages.PersistedContent readPersistedContent(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.core.session.persist.messages.PersistedContent result = new com.top_logic.ai.core.session.persist.messages.PersistedContent();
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
		out.name(TYPE__PROP);
		out.value(getType());
		out.name(TEXT__PROP);
		out.value(getText());
		out.name(CONTINUITY_TOKEN__PROP);
		out.value(getContinuityToken());
		out.name(PROVIDER__PROP);
		out.value(getProvider());
		out.name(PREFIX_FINGERPRINT__PROP);
		out.value(getPrefixFingerprint());
		out.name(REDACTED__PROP);
		out.value(isRedacted());
		out.name(TOOL_CALL_ID__PROP);
		out.value(getToolCallId());
		out.name(TOOL_NAME__PROP);
		out.value(getToolName());
		out.name(ARGUMENTS__PROP);
		out.value(getArguments());
		out.name(URL__PROP);
		out.value(getUrl());
		out.name(DATA__PROP);
		out.value(getData());
		out.name(MEDIA_TYPE__PROP);
		out.value(getMediaType());
		out.name(NAME__PROP);
		out.value(getName());
		out.name(FILE_ID__PROP);
		out.value(getFileId());
		out.name(SIZE__PROP);
		out.value(getSize());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case TYPE__PROP: setType(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TEXT__PROP: setText(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case CONTINUITY_TOKEN__PROP: setContinuityToken(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case PROVIDER__PROP: setProvider(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case PREFIX_FINGERPRINT__PROP: setPrefixFingerprint(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case REDACTED__PROP: setRedacted(in.nextBoolean()); break;
			case TOOL_CALL_ID__PROP: setToolCallId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TOOL_NAME__PROP: setToolName(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case ARGUMENTS__PROP: setArguments(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case URL__PROP: setUrl(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case DATA__PROP: setData(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case MEDIA_TYPE__PROP: setMediaType(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case NAME__PROP: setName(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case FILE_ID__PROP: setFileId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case SIZE__PROP: setSize(in.nextLong()); break;
			default: super.readField(in, field);
		}
	}

}
