package com.top_logic.ai.chat.api.messages;

/**
 * Reply to the command of {@code ChatControl} that answers a question of an MCP server.
 */
public class ElicitationReply extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.ElicitationReply} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.ElicitationReply create() {
		return new com.top_logic.ai.chat.api.messages.ElicitationReply();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.ElicitationReply} type in JSON format. */
	public static final String ELICITATION_REPLY__TYPE = "ElicitationReply";

	/** @see #getStatus() */
	public static final String STATUS__PROP = "status";

	/** @see #getProblems() */
	public static final String PROBLEMS__PROP = "problems";

	private String _status = "";

	private final java.util.Map<String, String> _problems = new java.util.LinkedHashMap<>();

	/**
	 * Creates a {@link ElicitationReply} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.ElicitationReply#create()
	 */
	protected ElicitationReply() {
		super();
	}

	/**
	 * What became of the answer, one of the status codes of {@code ChatControl}.
	 */
	public final String getStatus() {
		return _status;
	}

	/**
	 * @see #getStatus()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationReply setStatus(String value) {
		internalSetStatus(value);
		return this;
	}

	/** Internal setter for {@link #getStatus()} without chain call utility. */
	protected final void internalSetStatus(String value) {
		_status = value;
	}

	/**
	 * What is wrong with the values, sentences in the user's language by the names of the fields.
	 * The question stays open.
	 */
	public final java.util.Map<String, String> getProblems() {
		return _problems;
	}

	/**
	 * @see #getProblems()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationReply setProblems(java.util.Map<String, String> value) {
		internalSetProblems(value);
		return this;
	}

	/** Internal setter for {@link #getProblems()} without chain call utility. */
	protected final void internalSetProblems(java.util.Map<String, String> value) {
		if (value == null) throw new IllegalArgumentException("Property 'problems' cannot be null.");
		_problems.clear();
		_problems.putAll(value);
	}

	/**
	 * Adds a key value pair to the {@link #getProblems()} map.
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationReply putProblem(String key, String value) {
		internalPutProblem(key, value);
		return this;
	}

	/** Implementation of {@link #putProblem(String, String)} without chain call utility. */
	protected final void  internalPutProblem(String key, String value) {
		if (_problems.containsKey(key)) {
			throw new IllegalArgumentException("Property 'problems' already contains a value for key '" + key + "'.");
		}
		_problems.put(key, value);
	}

	/**
	 * Removes a key from the {@link #getProblems()} map.
	 */
	public final void removeProblem(String key) {
		_problems.remove(key);
	}

	@Override
	public String jsonType() {
		return ELICITATION_REPLY__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			STATUS__PROP, 
			PROBLEMS__PROP);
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
			case PROBLEMS__PROP: return getProblems();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case STATUS__PROP: internalSetStatus((String) value); break;
			case PROBLEMS__PROP: internalSetProblems((java.util.Map<String, String>) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.ElicitationReply readElicitationReply(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.ElicitationReply result = new com.top_logic.ai.chat.api.messages.ElicitationReply();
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
		out.name(PROBLEMS__PROP);
		out.beginObject();
		for (java.util.Map.Entry<String,String> entry : getProblems().entrySet()) {
			out.name(entry.getKey());
			out.value(entry.getValue());
		}
		out.endObject();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case STATUS__PROP: setStatus(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case PROBLEMS__PROP: {
				java.util.Map<String, String> newValue = new java.util.LinkedHashMap<>();
				in.beginObject();
				while (in.hasNext()) {
					newValue.put(in.nextName(), de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endObject();
				setProblems(newValue);
				break;
			}
			default: super.readField(in, field);
		}
	}

}
