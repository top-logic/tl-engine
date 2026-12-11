package com.top_logic.ai.chat.api.messages;

/**
 * Reply to the command of {@code ChatControl} that starts a sign-in at the page of a service
 * (OAuth) for a sign-in request of a run.
 */
public class SignInStartReply extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.SignInStartReply} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.SignInStartReply create() {
		return new com.top_logic.ai.chat.api.messages.SignInStartReply();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.SignInStartReply} type in JSON format. */
	public static final String SIGN_IN_START_REPLY__TYPE = "SignInStartReply";

	/** @see #getStatus() */
	public static final String STATUS__PROP = "status";

	/** @see #getUrl() */
	public static final String URL__PROP = "url";

	/** @see #getReason() */
	public static final String REASON__PROP = "reason";

	private String _status = "";

	private String _url = null;

	private String _reason = null;

	/**
	 * Creates a {@link SignInStartReply} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.SignInStartReply#create()
	 */
	protected SignInStartReply() {
		super();
	}

	/**
	 * What became of the request, one of the status codes of {@code ChatControl}.
	 */
	public final String getStatus() {
		return _status;
	}

	/**
	 * @see #getStatus()
	 */
	public com.top_logic.ai.chat.api.messages.SignInStartReply setStatus(String value) {
		internalSetStatus(value);
		return this;
	}

	/** Internal setter for {@link #getStatus()} without chain call utility. */
	protected final void internalSetStatus(String value) {
		_status = value;
	}

	/**
	 * The address of the page of the service, which the browser opens in a window of its own; absent
	 * unless the sign-in started. It holds the state of the login, which only the browser of the
	 * person gets.
	 */
	public final String getUrl() {
		return _url;
	}

	/**
	 * @see #getUrl()
	 */
	public com.top_logic.ai.chat.api.messages.SignInStartReply setUrl(String value) {
		internalSetUrl(value);
		return this;
	}

	/** Internal setter for {@link #getUrl()} without chain call utility. */
	protected final void internalSetUrl(String value) {
		_url = value;
	}

	/**
	 * Checks, whether {@link #getUrl()} has a value.
	 */
	public final boolean hasUrl() {
		return _url != null;
	}

	/**
	 * Why the sign-in did not start, a sentence in the user's language; absent unless it failed.
	 */
	public final String getReason() {
		return _reason;
	}

	/**
	 * @see #getReason()
	 */
	public com.top_logic.ai.chat.api.messages.SignInStartReply setReason(String value) {
		internalSetReason(value);
		return this;
	}

	/** Internal setter for {@link #getReason()} without chain call utility. */
	protected final void internalSetReason(String value) {
		_reason = value;
	}

	/**
	 * Checks, whether {@link #getReason()} has a value.
	 */
	public final boolean hasReason() {
		return _reason != null;
	}

	@Override
	public String jsonType() {
		return SIGN_IN_START_REPLY__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			STATUS__PROP, 
			URL__PROP, 
			REASON__PROP);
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
			case STATUS__PROP: return getStatus();
			case URL__PROP: return getUrl();
			case REASON__PROP: return getReason();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case STATUS__PROP: internalSetStatus((String) value); break;
			case URL__PROP: internalSetUrl((String) value); break;
			case REASON__PROP: internalSetReason((String) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.SignInStartReply readSignInStartReply(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.SignInStartReply result = new com.top_logic.ai.chat.api.messages.SignInStartReply();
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
		out.name(STATUS__PROP);
		out.value(getStatus());
		if (hasUrl()) {
			out.name(URL__PROP);
			out.value(getUrl());
		}
		if (hasReason()) {
			out.name(REASON__PROP);
			out.value(getReason());
		}
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case STATUS__PROP: setStatus(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case URL__PROP: setUrl(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case REASON__PROP: setReason(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			default: super.readField(in, field);
		}
	}

}
