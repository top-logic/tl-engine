package com.top_logic.ai.chat.api.messages;

/**
 * What a card needs that asks the person to sign in at an MCP server. Never a token.
 */
public class SignInDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.SignInDto} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.SignInDto create() {
		return new com.top_logic.ai.chat.api.messages.SignInDto();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.SignInDto} type in JSON format. */
	public static final String SIGN_IN_DTO__TYPE = "SignInDto";

	/** @see #getServer() */
	public static final String SERVER__PROP = "server";

	/** @see #getLabel() */
	public static final String LABEL__PROP = "label";

	/** @see #getMethod() */
	public static final String METHOD__PROP = "method";

	/** @see #getHint() */
	public static final String HINT__PROP = "hint";

	/** @see #getAgent() */
	public static final String AGENT__PROP = "agent";

	private String _server = "";

	private String _label = "";

	private String _method = "";

	private String _hint = "";

	private String _agent = "";

	/**
	 * Creates a {@link SignInDto} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.SignInDto#create()
	 */
	protected SignInDto() {
		super();
	}

	/**
	 * The name of the MCP server as configured. Only shown: the answer refers to the server of the
	 * waiting request, never to a name the browser sends.
	 */
	public final String getServer() {
		return _server;
	}

	/**
	 * @see #getServer()
	 */
	public com.top_logic.ai.chat.api.messages.SignInDto setServer(String value) {
		internalSetServer(value);
		return this;
	}

	/** Internal setter for {@link #getServer()} without chain call utility. */
	protected final void internalSetServer(String value) {
		_server = value;
	}

	/**
	 * What the person calls the service, in the language of the reader.
	 */
	public final String getLabel() {
		return _label;
	}

	/**
	 * @see #getLabel()
	 */
	public com.top_logic.ai.chat.api.messages.SignInDto setLabel(String value) {
		internalSetLabel(value);
		return this;
	}

	/** Internal setter for {@link #getLabel()} without chain call utility. */
	protected final void internalSetLabel(String value) {
		_label = value;
	}

	/**
	 * How the person signs in: "token" for a token the person enters, "oauth" for the page of the
	 * service in a window of its own.
	 */
	public final String getMethod() {
		return _method;
	}

	/**
	 * @see #getMethod()
	 */
	public com.top_logic.ai.chat.api.messages.SignInDto setMethod(String value) {
		internalSetMethod(value);
		return this;
	}

	/** Internal setter for {@link #getMethod()} without chain call utility. */
	protected final void internalSetMethod(String value) {
		_method = value;
	}

	/**
	 * Where the person creates a token, in the language of the reader; empty for none.
	 */
	public final String getHint() {
		return _hint;
	}

	/**
	 * @see #getHint()
	 */
	public com.top_logic.ai.chat.api.messages.SignInDto setHint(String value) {
		internalSetHint(value);
		return this;
	}

	/** Internal setter for {@link #getHint()} without chain call utility. */
	protected final void internalSetHint(String value) {
		_hint = value;
	}

	/**
	 * What the person calls the agent that needs the sign-in, in the language of the reader.
	 */
	public final String getAgent() {
		return _agent;
	}

	/**
	 * @see #getAgent()
	 */
	public com.top_logic.ai.chat.api.messages.SignInDto setAgent(String value) {
		internalSetAgent(value);
		return this;
	}

	/** Internal setter for {@link #getAgent()} without chain call utility. */
	protected final void internalSetAgent(String value) {
		_agent = value;
	}

	@Override
	public String jsonType() {
		return SIGN_IN_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			SERVER__PROP, 
			LABEL__PROP, 
			METHOD__PROP, 
			HINT__PROP, 
			AGENT__PROP);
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
			case METHOD__PROP: return getMethod();
			case HINT__PROP: return getHint();
			case AGENT__PROP: return getAgent();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case SERVER__PROP: internalSetServer((String) value); break;
			case LABEL__PROP: internalSetLabel((String) value); break;
			case METHOD__PROP: internalSetMethod((String) value); break;
			case HINT__PROP: internalSetHint((String) value); break;
			case AGENT__PROP: internalSetAgent((String) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.SignInDto readSignInDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.SignInDto result = new com.top_logic.ai.chat.api.messages.SignInDto();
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
		out.name(METHOD__PROP);
		out.value(getMethod());
		out.name(HINT__PROP);
		out.value(getHint());
		out.name(AGENT__PROP);
		out.value(getAgent());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case SERVER__PROP: setServer(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case LABEL__PROP: setLabel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case METHOD__PROP: setMethod(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case HINT__PROP: setHint(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case AGENT__PROP: setAgent(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			default: super.readField(in, field);
		}
	}

}
