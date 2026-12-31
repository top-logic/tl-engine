package com.top_logic.ai.chat.api.messages;

/**
 * What a card needs that shows a question of an MCP server to the person. All texts but
 * {@link #getLabel()} come from the server and are untrusted.
 */
public class ElicitationDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.ElicitationDto} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.ElicitationDto create() {
		return new com.top_logic.ai.chat.api.messages.ElicitationDto();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.ElicitationDto} type in JSON format. */
	public static final String ELICITATION_DTO__TYPE = "ElicitationDto";

	/** @see #getServer() */
	public static final String SERVER__PROP = "server";

	/** @see #getLabel() */
	public static final String LABEL__PROP = "label";

	/** @see #getUrl() */
	public static final String URL__PROP = "url";

	/** @see #getFields() */
	public static final String FIELDS__PROP = "fields";

	private String _server = "";

	private String _label = "";

	private String _url = "";

	private final java.util.List<com.top_logic.ai.chat.api.messages.ElicitationFieldDto> _fields = new java.util.ArrayList<>();

	/**
	 * Creates a {@link ElicitationDto} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.ElicitationDto#create()
	 */
	protected ElicitationDto() {
		super();
	}

	/**
	 * The name of the asking MCP server as configured.
	 */
	public final String getServer() {
		return _server;
	}

	/**
	 * @see #getServer()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationDto setServer(String value) {
		internalSetServer(value);
		return this;
	}

	/** Internal setter for {@link #getServer()} without chain call utility. */
	protected final void internalSetServer(String value) {
		_server = value;
	}

	/**
	 * What the person calls the asking service, in the language of the reader.
	 */
	public final String getLabel() {
		return _label;
	}

	/**
	 * @see #getLabel()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationDto setLabel(String value) {
		internalSetLabel(value);
		return this;
	}

	/** Internal setter for {@link #getLabel()} without chain call utility. */
	protected final void internalSetLabel(String value) {
		_label = value;
	}

	/**
	 * The address of the page the person shall visit; empty for a question with a form. The browser
	 * opens it only when the person asks for it.
	 */
	public final String getUrl() {
		return _url;
	}

	/**
	 * @see #getUrl()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationDto setUrl(String value) {
		internalSetUrl(value);
		return this;
	}

	/** Internal setter for {@link #getUrl()} without chain call utility. */
	protected final void internalSetUrl(String value) {
		_url = value;
	}

	/**
	 * What the person enters. Empty for a page to visit, and for a question that only asks for
	 * consent.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.ElicitationFieldDto> getFields() {
		return _fields;
	}

	/**
	 * @see #getFields()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationDto setFields(java.util.List<? extends com.top_logic.ai.chat.api.messages.ElicitationFieldDto> value) {
		internalSetFields(value);
		return this;
	}

	/** Internal setter for {@link #getFields()} without chain call utility. */
	protected final void internalSetFields(java.util.List<? extends com.top_logic.ai.chat.api.messages.ElicitationFieldDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'fields' cannot be null.");
		_fields.clear();
		_fields.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getFields()} list.
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationDto addField(com.top_logic.ai.chat.api.messages.ElicitationFieldDto value) {
		internalAddField(value);
		return this;
	}

	/** Implementation of {@link #addField(com.top_logic.ai.chat.api.messages.ElicitationFieldDto)} without chain call utility. */
	protected final void internalAddField(com.top_logic.ai.chat.api.messages.ElicitationFieldDto value) {
		_fields.add(value);
	}

	/**
	 * Removes a value from the {@link #getFields()} list.
	 */
	public final void removeField(com.top_logic.ai.chat.api.messages.ElicitationFieldDto value) {
		_fields.remove(value);
	}

	@Override
	public String jsonType() {
		return ELICITATION_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			SERVER__PROP, 
			LABEL__PROP, 
			URL__PROP, 
			FIELDS__PROP);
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
			case SERVER__PROP: return getServer();
			case LABEL__PROP: return getLabel();
			case URL__PROP: return getUrl();
			case FIELDS__PROP: return getFields();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case SERVER__PROP: internalSetServer((String) value); break;
			case LABEL__PROP: internalSetLabel((String) value); break;
			case URL__PROP: internalSetUrl((String) value); break;
			case FIELDS__PROP: internalSetFields(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.ElicitationFieldDto.class, value)); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.ElicitationDto readElicitationDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.ElicitationDto result = new com.top_logic.ai.chat.api.messages.ElicitationDto();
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
		out.name(SERVER__PROP);
		out.value(getServer());
		out.name(LABEL__PROP);
		out.value(getLabel());
		out.name(URL__PROP);
		out.value(getUrl());
		out.name(FIELDS__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.ElicitationFieldDto x : getFields()) {
			x.writeTo(out);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case SERVER__PROP: setServer(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case LABEL__PROP: setLabel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case URL__PROP: setUrl(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case FIELDS__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.ElicitationFieldDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.ElicitationFieldDto.readElicitationFieldDto(in));
				}
				in.endArray();
				setFields(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
