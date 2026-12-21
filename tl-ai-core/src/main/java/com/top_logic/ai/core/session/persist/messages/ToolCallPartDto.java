package com.top_logic.ai.core.session.persist.messages;

/**
 * Tool call part with invocation details and result.
 */
public class ToolCallPartDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.core.session.persist.messages.ToolCallPartDto} instance.
	 */
	public static com.top_logic.ai.core.session.persist.messages.ToolCallPartDto create() {
		return new com.top_logic.ai.core.session.persist.messages.ToolCallPartDto();
	}

	/** Identifier for the {@link com.top_logic.ai.core.session.persist.messages.ToolCallPartDto} type in JSON format. */
	public static final String TOOL_CALL_PART_DTO__TYPE = "ToolCallPartDto";

	/** @see #getToolName() */
	public static final String TOOL_NAME__PROP = "toolName";

	/** @see #getArgsJson() */
	public static final String ARGS_JSON__PROP = "argsJson";

	/** @see #getMode() */
	public static final String MODE__PROP = "mode";

	/** @see #getStatus() */
	public static final String STATUS__PROP = "status";

	/** @see #getResult() */
	public static final String RESULT__PROP = "result";

	/** @see #getToolReferences() */
	public static final String TOOL_REFERENCES__PROP = "toolReferences";

	/** @see #getResultRef() */
	public static final String RESULT_REF__PROP = "resultRef";

	/** @see #getErrorMessage() */
	public static final String ERROR_MESSAGE__PROP = "errorMessage";

	/** @see #getDenyReason() */
	public static final String DENY_REASON__PROP = "denyReason";

	/** @see #getDurationMs() */
	public static final String DURATION_MS__PROP = "durationMs";

	private String _toolName = "";

	private String _argsJson = "";

	private String _mode = "";

	private String _status = "";

	private String _result = "";

	private final java.util.List<String> _toolReferences = new java.util.ArrayList<>();

	private String _resultRef = "";

	private String _errorMessage = "";

	private String _denyReason = "";

	private long _durationMs = 0L;

	/**
	 * Creates a {@link ToolCallPartDto} instance.
	 *
	 * @see com.top_logic.ai.core.session.persist.messages.ToolCallPartDto#create()
	 */
	protected ToolCallPartDto() {
		super();
	}

	/**
	 * Name of the tool that was called.
	 */
	public final String getToolName() {
		return _toolName;
	}

	/**
	 * @see #getToolName()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setToolName(String value) {
		internalSetToolName(value);
		return this;
	}

	/** Internal setter for {@link #getToolName()} without chain call utility. */
	protected final void internalSetToolName(String value) {
		_toolName = value;
	}

	/**
	 * JSON-encoded arguments passed to the tool.
	 */
	public final String getArgsJson() {
		return _argsJson;
	}

	/**
	 * @see #getArgsJson()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setArgsJson(String value) {
		internalSetArgsJson(value);
		return this;
	}

	/** Internal setter for {@link #getArgsJson()} without chain call utility. */
	protected final void internalSetArgsJson(String value) {
		_argsJson = value;
	}

	/**
	 * What kind of state change the tool makes (the {@code ToolMode} name).
	 *
	 * <p>Empty when unknown - a log written before the mode was recorded, or a tool that could
	 * not be resolved.</p>
	 */
	public final String getMode() {
		return _mode;
	}

	/**
	 * @see #getMode()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setMode(String value) {
		internalSetMode(value);
		return this;
	}

	/** Internal setter for {@link #getMode()} without chain call utility. */
	protected final void internalSetMode(String value) {
		_mode = value;
	}

	/**
	 * Execution status of the tool call.
	 */
	public final String getStatus() {
		return _status;
	}

	/**
	 * @see #getStatus()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setStatus(String value) {
		internalSetStatus(value);
		return this;
	}

	/** Internal setter for {@link #getStatus()} without chain call utility. */
	protected final void internalSetStatus(String value) {
		_status = value;
	}

	/**
	 * The result returned by the tool.
	 */
	public final String getResult() {
		return _result;
	}

	/**
	 * @see #getResult()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setResult(String value) {
		internalSetResult(value);
		return this;
	}

	/** Internal setter for {@link #getResult()} without chain call utility. */
	protected final void internalSetResult(String value) {
		_result = value;
	}

	/**
	 * Names of the tools the result makes available to the model.
	 */
	public final java.util.List<String> getToolReferences() {
		return _toolReferences;
	}

	/**
	 * @see #getToolReferences()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setToolReferences(java.util.List<? extends String> value) {
		internalSetToolReferences(value);
		return this;
	}

	/** Internal setter for {@link #getToolReferences()} without chain call utility. */
	protected final void internalSetToolReferences(java.util.List<? extends String> value) {
		_toolReferences.clear();
		_toolReferences.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getToolReferences()} list.
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto addToolReference(String value) {
		internalAddToolReference(value);
		return this;
	}

	/** Implementation of {@link #addToolReference(String)} without chain call utility. */
	protected final void internalAddToolReference(String value) {
		_toolReferences.add(value);
	}

	/**
	 * Removes a value from the {@link #getToolReferences()} list.
	 */
	public final void removeToolReference(String value) {
		_toolReferences.remove(value);
	}

	/**
	 * Reference to an externally stored result.
	 */
	public final String getResultRef() {
		return _resultRef;
	}

	/**
	 * @see #getResultRef()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setResultRef(String value) {
		internalSetResultRef(value);
		return this;
	}

	/** Internal setter for {@link #getResultRef()} without chain call utility. */
	protected final void internalSetResultRef(String value) {
		_resultRef = value;
	}

	/**
	 * Error message if the tool call failed.
	 */
	public final String getErrorMessage() {
		return _errorMessage;
	}

	/**
	 * @see #getErrorMessage()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setErrorMessage(String value) {
		internalSetErrorMessage(value);
		return this;
	}

	/** Internal setter for {@link #getErrorMessage()} without chain call utility. */
	protected final void internalSetErrorMessage(String value) {
		_errorMessage = value;
	}

	/**
	 * Reason the tool call was denied.
	 */
	public final String getDenyReason() {
		return _denyReason;
	}

	/**
	 * @see #getDenyReason()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setDenyReason(String value) {
		internalSetDenyReason(value);
		return this;
	}

	/** Internal setter for {@link #getDenyReason()} without chain call utility. */
	protected final void internalSetDenyReason(String value) {
		_denyReason = value;
	}

	/**
	 * Duration of the tool call in milliseconds.
	 */
	public final long getDurationMs() {
		return _durationMs;
	}

	/**
	 * @see #getDurationMs()
	 */
	public com.top_logic.ai.core.session.persist.messages.ToolCallPartDto setDurationMs(long value) {
		internalSetDurationMs(value);
		return this;
	}

	/** Internal setter for {@link #getDurationMs()} without chain call utility. */
	protected final void internalSetDurationMs(long value) {
		_durationMs = value;
	}

	@Override
	public String jsonType() {
		return TOOL_CALL_PART_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			TOOL_NAME__PROP, 
			ARGS_JSON__PROP, 
			MODE__PROP, 
			STATUS__PROP, 
			RESULT__PROP, 
			TOOL_REFERENCES__PROP, 
			RESULT_REF__PROP, 
			ERROR_MESSAGE__PROP, 
			DENY_REASON__PROP, 
			DURATION_MS__PROP);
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
			case TOOL_NAME__PROP: return getToolName();
			case ARGS_JSON__PROP: return getArgsJson();
			case MODE__PROP: return getMode();
			case STATUS__PROP: return getStatus();
			case RESULT__PROP: return getResult();
			case TOOL_REFERENCES__PROP: return getToolReferences();
			case RESULT_REF__PROP: return getResultRef();
			case ERROR_MESSAGE__PROP: return getErrorMessage();
			case DENY_REASON__PROP: return getDenyReason();
			case DURATION_MS__PROP: return getDurationMs();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case TOOL_NAME__PROP: internalSetToolName((String) value); break;
			case ARGS_JSON__PROP: internalSetArgsJson((String) value); break;
			case MODE__PROP: internalSetMode((String) value); break;
			case STATUS__PROP: internalSetStatus((String) value); break;
			case RESULT__PROP: internalSetResult((String) value); break;
			case TOOL_REFERENCES__PROP: internalSetToolReferences(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
			case RESULT_REF__PROP: internalSetResultRef((String) value); break;
			case ERROR_MESSAGE__PROP: internalSetErrorMessage((String) value); break;
			case DENY_REASON__PROP: internalSetDenyReason((String) value); break;
			case DURATION_MS__PROP: internalSetDurationMs((long) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.core.session.persist.messages.ToolCallPartDto readToolCallPartDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.core.session.persist.messages.ToolCallPartDto result = new com.top_logic.ai.core.session.persist.messages.ToolCallPartDto();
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
		out.name(TOOL_NAME__PROP);
		out.value(getToolName());
		out.name(ARGS_JSON__PROP);
		out.value(getArgsJson());
		out.name(MODE__PROP);
		out.value(getMode());
		out.name(STATUS__PROP);
		out.value(getStatus());
		out.name(RESULT__PROP);
		out.value(getResult());
		out.name(TOOL_REFERENCES__PROP);
		out.beginArray();
		for (String x : getToolReferences()) {
			out.value(x);
		}
		out.endArray();
		out.name(RESULT_REF__PROP);
		out.value(getResultRef());
		out.name(ERROR_MESSAGE__PROP);
		out.value(getErrorMessage());
		out.name(DENY_REASON__PROP);
		out.value(getDenyReason());
		out.name(DURATION_MS__PROP);
		out.value(getDurationMs());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case TOOL_NAME__PROP: setToolName(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case ARGS_JSON__PROP: setArgsJson(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case MODE__PROP: setMode(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case STATUS__PROP: setStatus(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case RESULT__PROP: setResult(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TOOL_REFERENCES__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setToolReferences(newValue);
			}
			break;
			case RESULT_REF__PROP: setResultRef(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case ERROR_MESSAGE__PROP: setErrorMessage(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case DENY_REASON__PROP: setDenyReason(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case DURATION_MS__PROP: setDurationMs(in.nextLong()); break;
			default: super.readField(in, field);
		}
	}

}
