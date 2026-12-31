package com.top_logic.ai.chat.api.messages;

/**
 * What a card needs that asks the person to sign in at a service. Never a token.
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

	/** @see #getService() */
	public static final String SERVICE__PROP = "service";

	/** @see #getLabel() */
	public static final String LABEL__PROP = "label";

	/** @see #getMethod() */
	public static final String METHOD__PROP = "method";

	/** @see #getHint() */
	public static final String HINT__PROP = "hint";

	/** @see #getAgent() */
	public static final String AGENT__PROP = "agent";

	/** @see #isMultipleAccounts() */
	public static final String MULTIPLE_ACCOUNTS__PROP = "multipleAccounts";

	/** @see #isSharedAccounts() */
	public static final String SHARED_ACCOUNTS__PROP = "sharedAccounts";

	/** @see #getAccount() */
	public static final String ACCOUNT__PROP = "account";

	private String _service = "";

	private String _label = "";

	private String _method = "";

	private String _hint = "";

	private String _agent = "";

	private boolean _multipleAccounts = false;

	private boolean _sharedAccounts = false;

	private String _account = "";

	/**
	 * Creates a {@link SignInDto} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.SignInDto#create()
	 */
	protected SignInDto() {
		super();
	}

	/**
	 * The name of the service as configured. Only shown: the answer refers to the service of the
	 * waiting request, never to a name the browser sends.
	 */
	public final String getService() {
		return _service;
	}

	/**
	 * @see #getService()
	 */
	public com.top_logic.ai.chat.api.messages.SignInDto setService(String value) {
		internalSetService(value);
		return this;
	}

	/** Internal setter for {@link #getService()} without chain call utility. */
	protected final void internalSetService(String value) {
		_service = value;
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
	 * How the person signs in: "token" for a token the person enters, "password" for the
	 * password of the account, "oauth" for the page of the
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

	/**
	 * Whether the person can have several accounts at the service, and therefore enters the account.
	 */
	public final boolean isMultipleAccounts() {
		return _multipleAccounts;
	}

	/**
	 * @see #isMultipleAccounts()
	 */
	public com.top_logic.ai.chat.api.messages.SignInDto setMultipleAccounts(boolean value) {
		internalSetMultipleAccounts(value);
		return this;
	}

	/** Internal setter for {@link #isMultipleAccounts()} without chain call utility. */
	protected final void internalSetMultipleAccounts(boolean value) {
		_multipleAccounts = value;
	}

	/**
	 * Whether the person may use an account other than the one they sign in with, and can therefore
	 * name it.
	 */
	public final boolean isSharedAccounts() {
		return _sharedAccounts;
	}

	/**
	 * @see #isSharedAccounts()
	 */
	public com.top_logic.ai.chat.api.messages.SignInDto setSharedAccounts(boolean value) {
		internalSetSharedAccounts(value);
		return this;
	}

	/** Internal setter for {@link #isSharedAccounts()} without chain call utility. */
	protected final void internalSetSharedAccounts(boolean value) {
		_sharedAccounts = value;
	}

	/**
	 * The account the agent needs, proposed to the person; empty when any account will do.
	 */
	public final String getAccount() {
		return _account;
	}

	/**
	 * @see #getAccount()
	 */
	public com.top_logic.ai.chat.api.messages.SignInDto setAccount(String value) {
		internalSetAccount(value);
		return this;
	}

	/** Internal setter for {@link #getAccount()} without chain call utility. */
	protected final void internalSetAccount(String value) {
		_account = value;
	}

	@Override
	public String jsonType() {
		return SIGN_IN_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			SERVICE__PROP, 
			LABEL__PROP, 
			METHOD__PROP, 
			HINT__PROP, 
			AGENT__PROP, 
			MULTIPLE_ACCOUNTS__PROP, 
			SHARED_ACCOUNTS__PROP, 
			ACCOUNT__PROP);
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
			case SERVICE__PROP: return getService();
			case LABEL__PROP: return getLabel();
			case METHOD__PROP: return getMethod();
			case HINT__PROP: return getHint();
			case AGENT__PROP: return getAgent();
			case MULTIPLE_ACCOUNTS__PROP: return isMultipleAccounts();
			case SHARED_ACCOUNTS__PROP: return isSharedAccounts();
			case ACCOUNT__PROP: return getAccount();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case SERVICE__PROP: internalSetService((String) value); break;
			case LABEL__PROP: internalSetLabel((String) value); break;
			case METHOD__PROP: internalSetMethod((String) value); break;
			case HINT__PROP: internalSetHint((String) value); break;
			case AGENT__PROP: internalSetAgent((String) value); break;
			case MULTIPLE_ACCOUNTS__PROP: internalSetMultipleAccounts((boolean) value); break;
			case SHARED_ACCOUNTS__PROP: internalSetSharedAccounts((boolean) value); break;
			case ACCOUNT__PROP: internalSetAccount((String) value); break;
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
		out.name(SERVICE__PROP);
		out.value(getService());
		out.name(LABEL__PROP);
		out.value(getLabel());
		out.name(METHOD__PROP);
		out.value(getMethod());
		out.name(HINT__PROP);
		out.value(getHint());
		out.name(AGENT__PROP);
		out.value(getAgent());
		out.name(MULTIPLE_ACCOUNTS__PROP);
		out.value(isMultipleAccounts());
		out.name(SHARED_ACCOUNTS__PROP);
		out.value(isSharedAccounts());
		out.name(ACCOUNT__PROP);
		out.value(getAccount());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case SERVICE__PROP: setService(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case LABEL__PROP: setLabel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case METHOD__PROP: setMethod(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case HINT__PROP: setHint(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case AGENT__PROP: setAgent(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case MULTIPLE_ACCOUNTS__PROP: setMultipleAccounts(in.nextBoolean()); break;
			case SHARED_ACCOUNTS__PROP: setSharedAccounts(in.nextBoolean()); break;
			case ACCOUNT__PROP: setAccount(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			default: super.readField(in, field);
		}
	}

}
