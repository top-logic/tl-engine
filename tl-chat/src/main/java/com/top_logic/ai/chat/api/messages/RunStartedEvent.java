package com.top_logic.ai.chat.api.messages;

/**
 * SSE event for run started.
 */
public class RunStartedEvent extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.RunStartedEvent} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.RunStartedEvent create() {
		return new com.top_logic.ai.chat.api.messages.RunStartedEvent();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.RunStartedEvent} type in JSON format. */
	public static final String RUN_STARTED_EVENT__TYPE = "RunStartedEvent";

	/** @see #getRunId() */
	public static final String RUN_ID__PROP = "runId";

	/** @see #getModel() */
	public static final String MODEL__PROP = "model";

	/** @see #getUsedTokens() */
	public static final String USED_TOKENS__PROP = "usedTokens";

	/** @see #getContextWindow() */
	public static final String CONTEXT_WINDOW__PROP = "contextWindow";

	/** @see #getUserText() */
	public static final String USER_TEXT__PROP = "userText";

	/** @see #getTurnNumber() */
	public static final String TURN_NUMBER__PROP = "turnNumber";

	/** @see #isEdited() */
	public static final String EDITED__PROP = "edited";

	/** @see #isFromUser() */
	public static final String FROM_USER__PROP = "fromUser";

	/** @see #getTurnId() */
	public static final String TURN_ID__PROP = "turnId";

	/** @see #getFiles() */
	public static final String FILES__PROP = "files";

	private String _runId = "";

	private String _model = "";

	private int _usedTokens = 0;

	private int _contextWindow = 0;

	private String _userText = "";

	private int _turnNumber = 0;

	private boolean _edited = false;

	private boolean _fromUser = false;

	private String _turnId = "";

	private final java.util.List<com.top_logic.ai.chat.api.messages.MessageFileDto> _files = new java.util.ArrayList<>();

	/**
	 * Creates a {@link RunStartedEvent} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.RunStartedEvent#create()
	 */
	protected RunStartedEvent() {
		super();
	}

	/**
	 * The run ID.
	 */
	public final String getRunId() {
		return _runId;
	}

	/**
	 * @see #getRunId()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setRunId(String value) {
		internalSetRunId(value);
		return this;
	}

	/** Internal setter for {@link #getRunId()} without chain call utility. */
	protected final void internalSetRunId(String value) {
		_runId = value;
	}

	/**
	 * The model being used.
	 */
	public final String getModel() {
		return _model;
	}

	/**
	 * @see #getModel()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setModel(String value) {
		internalSetModel(value);
		return this;
	}

	/** Internal setter for {@link #getModel()} without chain call utility. */
	protected final void internalSetModel(String value) {
		_model = value;
	}

	/**
	 * Estimated tokens already in the conversation.
	 */
	public final int getUsedTokens() {
		return _usedTokens;
	}

	/**
	 * @see #getUsedTokens()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setUsedTokens(int value) {
		internalSetUsedTokens(value);
		return this;
	}

	/** Internal setter for {@link #getUsedTokens()} without chain call utility. */
	protected final void internalSetUsedTokens(int value) {
		_usedTokens = value;
	}

	/**
	 * Model context window in tokens.
	 */
	public final int getContextWindow() {
		return _contextWindow;
	}

	/**
	 * @see #getContextWindow()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setContextWindow(int value) {
		internalSetContextWindow(value);
		return this;
	}

	/** Internal setter for {@link #getContextWindow()} without chain call utility. */
	protected final void internalSetContextWindow(int value) {
		_contextWindow = value;
	}

	/**
	 * What the user said in the message the run answers; empty for a message with attachments only, and
	 * for a run no message of the user started (a lead woken by its subagents).
	 *
	 * <p>
	 * A window that shows the conversation and has neither sent the message nor got its
	 * {@link MessageSentEvent} shows it before the answer.
	 * </p>
	 */
	public final String getUserText() {
		return _userText;
	}

	/**
	 * @see #getUserText()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setUserText(String value) {
		internalSetUserText(value);
		return this;
	}

	/** Internal setter for {@link #getUserText()} without chain call utility. */
	protected final void internalSetUserText(String value) {
		_userText = value;
	}

	/**
	 * The number of the turn the run answers, counted from one; zero where it is not known.
	 *
	 * <p>
	 * The turns from this one on that a window still shows were removed: their message was sent in
	 * another wording, or is answered again.
	 * </p>
	 */
	public final int getTurnNumber() {
		return _turnNumber;
	}

	/**
	 * @see #getTurnNumber()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setTurnNumber(int value) {
		internalSetTurnNumber(value);
		return this;
	}

	/** Internal setter for {@link #getTurnNumber()} without chain call utility. */
	protected final void internalSetTurnNumber(int value) {
		_turnNumber = value;
	}

	/**
	 * Whether {@link #getUserText()} replaced an earlier wording of the message.
	 */
	public final boolean isEdited() {
		return _edited;
	}

	/**
	 * @see #isEdited()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setEdited(boolean value) {
		internalSetEdited(value);
		return this;
	}

	/** Internal setter for {@link #isEdited()} without chain call utility. */
	protected final void internalSetEdited(boolean value) {
		_edited = value;
	}

	/**
	 * Whether a message of the user started the turn, also one with attachments only, whose
	 * {@link #getUserText()} is empty.
	 */
	public final boolean isFromUser() {
		return _fromUser;
	}

	/**
	 * @see #isFromUser()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setFromUser(boolean value) {
		internalSetFromUser(value);
		return this;
	}

	/** Internal setter for {@link #isFromUser()} without chain call utility. */
	protected final void internalSetFromUser(boolean value) {
		_fromUser = value;
	}

	/**
	 * ID of the turn the run writes, as in {@link ChatSessionDetailResponse#getTurnsJson()}; empty if the
	 * run writes none.
	 *
	 * <p>
	 * The turn is recorded before the run starts, so a window that opens the conversation in between
	 * has the {@link #getUserText()} from the transcript already, and recognizes it by this ID.
	 * </p>
	 */
	public final String getTurnId() {
		return _turnId;
	}

	/**
	 * @see #getTurnId()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setTurnId(String value) {
		internalSetTurnId(value);
		return this;
	}

	/** Internal setter for {@link #getTurnId()} without chain call utility. */
	protected final void internalSetTurnId(String value) {
		_turnId = value;
	}

	/**
	 * The files of the message the run answers.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.MessageFileDto> getFiles() {
		return _files;
	}

	/**
	 * @see #getFiles()
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent setFiles(java.util.List<? extends com.top_logic.ai.chat.api.messages.MessageFileDto> value) {
		internalSetFiles(value);
		return this;
	}

	/** Internal setter for {@link #getFiles()} without chain call utility. */
	protected final void internalSetFiles(java.util.List<? extends com.top_logic.ai.chat.api.messages.MessageFileDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'files' cannot be null.");
		_files.clear();
		_files.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getFiles()} list.
	 */
	public com.top_logic.ai.chat.api.messages.RunStartedEvent addFile(com.top_logic.ai.chat.api.messages.MessageFileDto value) {
		internalAddFile(value);
		return this;
	}

	/** Implementation of {@link #addFile(com.top_logic.ai.chat.api.messages.MessageFileDto)} without chain call utility. */
	protected final void internalAddFile(com.top_logic.ai.chat.api.messages.MessageFileDto value) {
		_files.add(value);
	}

	/**
	 * Removes a value from the {@link #getFiles()} list.
	 */
	public final void removeFile(com.top_logic.ai.chat.api.messages.MessageFileDto value) {
		_files.remove(value);
	}

	@Override
	public String jsonType() {
		return RUN_STARTED_EVENT__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			RUN_ID__PROP, 
			MODEL__PROP, 
			USED_TOKENS__PROP, 
			CONTEXT_WINDOW__PROP, 
			USER_TEXT__PROP, 
			TURN_NUMBER__PROP, 
			EDITED__PROP, 
			FROM_USER__PROP, 
			TURN_ID__PROP, 
			FILES__PROP);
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
			case RUN_ID__PROP: return getRunId();
			case MODEL__PROP: return getModel();
			case USED_TOKENS__PROP: return getUsedTokens();
			case CONTEXT_WINDOW__PROP: return getContextWindow();
			case USER_TEXT__PROP: return getUserText();
			case TURN_NUMBER__PROP: return getTurnNumber();
			case EDITED__PROP: return isEdited();
			case FROM_USER__PROP: return isFromUser();
			case TURN_ID__PROP: return getTurnId();
			case FILES__PROP: return getFiles();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case RUN_ID__PROP: internalSetRunId((String) value); break;
			case MODEL__PROP: internalSetModel((String) value); break;
			case USED_TOKENS__PROP: internalSetUsedTokens((int) value); break;
			case CONTEXT_WINDOW__PROP: internalSetContextWindow((int) value); break;
			case USER_TEXT__PROP: internalSetUserText((String) value); break;
			case TURN_NUMBER__PROP: internalSetTurnNumber((int) value); break;
			case EDITED__PROP: internalSetEdited((boolean) value); break;
			case FROM_USER__PROP: internalSetFromUser((boolean) value); break;
			case TURN_ID__PROP: internalSetTurnId((String) value); break;
			case FILES__PROP: internalSetFiles(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.MessageFileDto.class, value)); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.RunStartedEvent readRunStartedEvent(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.RunStartedEvent result = new com.top_logic.ai.chat.api.messages.RunStartedEvent();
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
		out.name(RUN_ID__PROP);
		out.value(getRunId());
		out.name(MODEL__PROP);
		out.value(getModel());
		out.name(USED_TOKENS__PROP);
		out.value(getUsedTokens());
		out.name(CONTEXT_WINDOW__PROP);
		out.value(getContextWindow());
		out.name(USER_TEXT__PROP);
		out.value(getUserText());
		out.name(TURN_NUMBER__PROP);
		out.value(getTurnNumber());
		out.name(EDITED__PROP);
		out.value(isEdited());
		out.name(FROM_USER__PROP);
		out.value(isFromUser());
		out.name(TURN_ID__PROP);
		out.value(getTurnId());
		out.name(FILES__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.MessageFileDto x : getFiles()) {
			x.writeTo(out);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case RUN_ID__PROP: setRunId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case MODEL__PROP: setModel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case USED_TOKENS__PROP: setUsedTokens(in.nextInt()); break;
			case CONTEXT_WINDOW__PROP: setContextWindow(in.nextInt()); break;
			case USER_TEXT__PROP: setUserText(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TURN_NUMBER__PROP: setTurnNumber(in.nextInt()); break;
			case EDITED__PROP: setEdited(in.nextBoolean()); break;
			case FROM_USER__PROP: setFromUser(in.nextBoolean()); break;
			case TURN_ID__PROP: setTurnId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case FILES__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.MessageFileDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.MessageFileDto.readMessageFileDto(in));
				}
				in.endArray();
				setFiles(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
