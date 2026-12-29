package com.top_logic.ai.chat.api.messages;

/**
 * One chat as a window shows it when it opens the chat, as a chat control serves it to the
 * browser; the transcript of a background subagent comes in the same shape.
 */
public class ChatSessionDetailResponse extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse create() {
		return new com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse} type in JSON format. */
	public static final String CHAT_SESSION_DETAIL_RESPONSE__TYPE = "ChatSessionDetailResponse";

	/** @see #getId() */
	public static final String ID__PROP = "id";

	/** @see #getTitle() */
	public static final String TITLE__PROP = "title";

	/** @see #getTurnsJson() */
	public static final String TURNS_JSON__PROP = "turnsJson";

	/** @see #getLastPromptUsage() */
	public static final String LAST_PROMPT_USAGE__PROP = "lastPromptUsage";

	/** @see #getContextWindow() */
	public static final String CONTEXT_WINDOW__PROP = "contextWindow";

	/** @see #getPromptModel() */
	public static final String PROMPT_MODEL__PROP = "promptModel";

	/** @see #getLastAgent() */
	public static final String LAST_AGENT__PROP = "lastAgent";

	/** @see #getLastModel() */
	public static final String LAST_MODEL__PROP = "lastModel";

	/** @see #getFeedback() */
	public static final String FEEDBACK__PROP = "feedback";

	/** @see #isAsksAnother() */
	public static final String ASKS_ANOTHER__PROP = "asksAnother";

	/** @see #getLastEffort() */
	public static final String LAST_EFFORT__PROP = "lastEffort";

	/** @see #getApprovalMode() */
	public static final String APPROVAL_MODE__PROP = "approvalMode";

	/** @see #getLastComposition() */
	public static final String LAST_COMPOSITION__PROP = "lastComposition";

	/** @see #getInFlight() */
	public static final String IN_FLIGHT__PROP = "inFlight";

	/** @see #getFeatures() */
	public static final String FEATURES__PROP = "features";

	/** @see #getRuns() */
	public static final String RUNS__PROP = "runs";

	/** @see #getMissingFiles() */
	public static final String MISSING_FILES__PROP = "missingFiles";

	private String _id = "";

	private String _title = "";

	private String _turnsJson = "";

	private com.top_logic.ai.chat.api.messages.TokenUsageDto _lastPromptUsage = null;

	private int _contextWindow = 0;

	private String _promptModel = "";

	private String _lastAgent = "";

	private String _lastModel = "";

	private final java.util.List<com.top_logic.ai.chat.api.messages.MessageFeedbackDto> _feedback = new java.util.ArrayList<>();

	private boolean _asksAnother = false;

	private String _lastEffort = "";

	private String _approvalMode = "";

	private com.top_logic.ai.chat.api.messages.ContextCompositionEvent _lastComposition = null;

	private com.top_logic.ai.chat.api.messages.InFlightRunDto _inFlight = null;

	private com.top_logic.ai.chat.api.messages.ConversationFeaturesDto _features = null;

	private final java.util.List<com.top_logic.ai.chat.api.messages.RecordedRunDto> _runs = new java.util.ArrayList<>();

	private final java.util.List<String> _missingFiles = new java.util.ArrayList<>();

	/**
	 * Creates a {@link ChatSessionDetailResponse} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse#create()
	 */
	protected ChatSessionDetailResponse() {
		super();
	}

	/**
	 * Session ID.
	 */
	public final String getId() {
		return _id;
	}

	/**
	 * @see #getId()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setId(String value) {
		internalSetId(value);
		return this;
	}

	/** Internal setter for {@link #getId()} without chain call utility. */
	protected final void internalSetId(String value) {
		_id = value;
	}

	/**
	 * Session title.
	 */
	public final String getTitle() {
		return _title;
	}

	/**
	 * @see #getTitle()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setTitle(String value) {
		internalSetTitle(value);
		return this;
	}

	/** Internal setter for {@link #getTitle()} without chain call utility. */
	protected final void internalSetTitle(String value) {
		_title = value;
	}

	/**
	 * Turn-based entries (V2 format) as a JSON array of <code>PersistedTurn</code> objects
	 * (see <code>com.top_logic.ai.core.session.persist</code>). When present, takes
	 * precedence over entries.
	 */
	public final String getTurnsJson() {
		return _turnsJson;
	}

	/**
	 * @see #getTurnsJson()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setTurnsJson(String value) {
		internalSetTurnsJson(value);
		return this;
	}

	/** Internal setter for {@link #getTurnsJson()} without chain call utility. */
	protected final void internalSetTurnsJson(String value) {
		_turnsJson = value;
	}

	/**
	 * Token usage of the last agent-loop iteration of the session's last turn.
	 *
	 * <p>
	 * Its prompt size (input + cache read + cache write) is the exact context the model saw when
	 * the session was last active, so re-opening a session restores the context ring to a measured
	 * number rather than an estimate. Absent for a session whose transcript predates the field, and
	 * for a session that has not run a turn yet.
	 * </p>
	 */
	public final com.top_logic.ai.chat.api.messages.TokenUsageDto getLastPromptUsage() {
		return _lastPromptUsage;
	}

	/**
	 * @see #getLastPromptUsage()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setLastPromptUsage(com.top_logic.ai.chat.api.messages.TokenUsageDto value) {
		internalSetLastPromptUsage(value);
		return this;
	}

	/** Internal setter for {@link #getLastPromptUsage()} without chain call utility. */
	protected final void internalSetLastPromptUsage(com.top_logic.ai.chat.api.messages.TokenUsageDto value) {
		_lastPromptUsage = value;
	}

	/**
	 * Checks, whether {@link #getLastPromptUsage()} has a value.
	 */
	public final boolean hasLastPromptUsage() {
		return _lastPromptUsage != null;
	}

	/**
	 * Context window in tokens of the {@link #getPromptModel()}, or zero when that model is not
	 * configured. For a conversation answered by a backend, the window the backend reports, zero
	 * while it reports none.
	 */
	public final int getContextWindow() {
		return _contextWindow;
	}

	/**
	 * @see #getContextWindow()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setContextWindow(int value) {
		internalSetContextWindow(value);
		return this;
	}

	/** Internal setter for {@link #getContextWindow()} without chain call utility. */
	protected final void internalSetContextWindow(int value) {
		_contextWindow = value;
	}

	/**
	 * Model of the turn {@link #getLastPromptUsage()} was measured in; empty without a measured turn.
	 *
	 * <p>
	 * Together with {@link #getLastPromptUsage()} and {@link #getContextWindow()} the figures of one request.
	 * A later run that ended before it reached a model does not change them, but it does change
	 * {@link #getLastModel()}.
	 * </p>
	 */
	public final String getPromptModel() {
		return _promptModel;
	}

	/**
	 * @see #getPromptModel()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setPromptModel(String value) {
		internalSetPromptModel(value);
		return this;
	}

	/** Internal setter for {@link #getPromptModel()} without chain call utility. */
	protected final void internalSetPromptModel(String value) {
		_promptModel = value;
	}

	/**
	 * Agent of the last run of the session, which the composer selects when the session is opened;
	 * empty when the session has not run one.
	 *
	 * <p>
	 * The identifier of the agent, given whether or not the agent still exists and the account may
	 * run it. The run of a subagent does not count. Empty for a conversation answered by a backend,
	 * which runs no agent of this application.
	 * </p>
	 */
	public final String getLastAgent() {
		return _lastAgent;
	}

	/**
	 * @see #getLastAgent()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setLastAgent(String value) {
		internalSetLastAgent(value);
		return this;
	}

	/** Internal setter for {@link #getLastAgent()} without chain call utility. */
	protected final void internalSetLastAgent(String value) {
		_lastAgent = value;
	}

	/**
	 * Model chosen for the last run of the session, which the composer selects when the session is
	 * opened; empty when the session has not run one.
	 *
	 * <p>
	 * Given whether or not the model is still configured and the account may choose it, and also for
	 * a run that failed before it consumed anything. A model the run switched to because the chosen
	 * one was not available does not count. Empty for a conversation answered by a backend, which
	 * runs no model of this application.
	 * </p>
	 */
	public final String getLastModel() {
		return _lastModel;
	}

	/**
	 * @see #getLastModel()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setLastModel(String value) {
		internalSetLastModel(value);
		return this;
	}

	/** Internal setter for {@link #getLastModel()} without chain call utility. */
	protected final void internalSetLastModel(String value) {
		_lastModel = value;
	}

	/**
	 * Answer ratings recorded in this session, so a reopened chat shows them again.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.MessageFeedbackDto> getFeedback() {
		return _feedback;
	}

	/**
	 * @see #getFeedback()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setFeedback(java.util.List<? extends com.top_logic.ai.chat.api.messages.MessageFeedbackDto> value) {
		internalSetFeedback(value);
		return this;
	}

	/** Internal setter for {@link #getFeedback()} without chain call utility. */
	protected final void internalSetFeedback(java.util.List<? extends com.top_logic.ai.chat.api.messages.MessageFeedbackDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'feedback' cannot be null.");
		_feedback.clear();
		_feedback.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getFeedback()} list.
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse addFeedback(com.top_logic.ai.chat.api.messages.MessageFeedbackDto value) {
		internalAddFeedback(value);
		return this;
	}

	/** Implementation of {@link #addFeedback(com.top_logic.ai.chat.api.messages.MessageFeedbackDto)} without chain call utility. */
	protected final void internalAddFeedback(com.top_logic.ai.chat.api.messages.MessageFeedbackDto value) {
		_feedback.add(value);
	}

	/**
	 * Removes a value from the {@link #getFeedback()} list.
	 */
	public final void removeFeedback(com.top_logic.ai.chat.api.messages.MessageFeedbackDto value) {
		_feedback.remove(value);
	}

	/**
	 * Whether the run in flight asks another account than the reading one, so that the approvals its
	 * transcript shows as waiting are not the reader's to decide.
	 */
	public final boolean isAsksAnother() {
		return _asksAnother;
	}

	/**
	 * @see #isAsksAnother()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setAsksAnother(boolean value) {
		internalSetAsksAnother(value);
		return this;
	}

	/** Internal setter for {@link #isAsksAnother()} without chain call utility. */
	protected final void internalSetAsksAnother(boolean value) {
		_asksAnother = value;
	}

	/**
	 * Effort level last used in this session, which the composer selects when the session is opened;
	 * empty when none was chosen, and for a conversation answered by a backend.
	 */
	public final String getLastEffort() {
		return _lastEffort;
	}

	/**
	 * @see #getLastEffort()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setLastEffort(String value) {
		internalSetLastEffort(value);
		return this;
	}

	/** Internal setter for {@link #getLastEffort()} without chain call utility. */
	protected final void internalSetLastEffort(String value) {
		_lastEffort = value;
	}

	/**
	 * Whether this chat approves tools by itself: <code>AUTO_APPROVE</code> or <code>MANUAL</code>,
	 * as the server now holds it for the window that loaded the chat. The chat's switch shows
	 * this, so it never claims a mode the runs of this chat do not have (#658).
	 */
	public final String getApprovalMode() {
		return _approvalMode;
	}

	/**
	 * @see #getApprovalMode()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setApprovalMode(String value) {
		internalSetApprovalMode(value);
		return this;
	}

	/** Internal setter for {@link #getApprovalMode()} without chain call utility. */
	protected final void internalSetApprovalMode(String value) {
		_approvalMode = value;
	}

	/**
	 * What the prompt of the session's last request was made of, so a re-opened chat shows the same
	 * breakdown a live one does. Absent for a session whose transcript predates the field.
	 */
	public final com.top_logic.ai.chat.api.messages.ContextCompositionEvent getLastComposition() {
		return _lastComposition;
	}

	/**
	 * @see #getLastComposition()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setLastComposition(com.top_logic.ai.chat.api.messages.ContextCompositionEvent value) {
		internalSetLastComposition(value);
		return this;
	}

	/** Internal setter for {@link #getLastComposition()} without chain call utility. */
	protected final void internalSetLastComposition(com.top_logic.ai.chat.api.messages.ContextCompositionEvent value) {
		_lastComposition = value;
	}

	/**
	 * Checks, whether {@link #getLastComposition()} has a value.
	 */
	public final boolean hasLastComposition() {
		return _lastComposition != null;
	}

	/**
	 * The run this conversation is in the middle of, as of this snapshot. Absent when no run was
	 * in flight.
	 */
	public final com.top_logic.ai.chat.api.messages.InFlightRunDto getInFlight() {
		return _inFlight;
	}

	/**
	 * @see #getInFlight()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setInFlight(com.top_logic.ai.chat.api.messages.InFlightRunDto value) {
		internalSetInFlight(value);
		return this;
	}

	/** Internal setter for {@link #getInFlight()} without chain call utility. */
	protected final void internalSetInFlight(com.top_logic.ai.chat.api.messages.InFlightRunDto value) {
		_inFlight = value;
	}

	/**
	 * Checks, whether {@link #getInFlight()} has a value.
	 */
	public final boolean hasInFlight() {
		return _inFlight != null;
	}

	/**
	 * Which functions beyond sending this conversation supports.
	 */
	public final com.top_logic.ai.chat.api.messages.ConversationFeaturesDto getFeatures() {
		return _features;
	}

	/**
	 * @see #getFeatures()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setFeatures(com.top_logic.ai.chat.api.messages.ConversationFeaturesDto value) {
		internalSetFeatures(value);
		return this;
	}

	/** Internal setter for {@link #getFeatures()} without chain call utility. */
	protected final void internalSetFeatures(com.top_logic.ai.chat.api.messages.ConversationFeaturesDto value) {
		_features = value;
	}

	/**
	 * Checks, whether {@link #getFeatures()} has a value.
	 */
	public final boolean hasFeatures() {
		return _features != null;
	}

	/**
	 * The recorded runs of the conversation, by the turn of <code>turnsJson</code> each run ended
	 * with.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.RecordedRunDto> getRuns() {
		return _runs;
	}

	/**
	 * @see #getRuns()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setRuns(java.util.List<? extends com.top_logic.ai.chat.api.messages.RecordedRunDto> value) {
		internalSetRuns(value);
		return this;
	}

	/** Internal setter for {@link #getRuns()} without chain call utility. */
	protected final void internalSetRuns(java.util.List<? extends com.top_logic.ai.chat.api.messages.RecordedRunDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'runs' cannot be null.");
		_runs.clear();
		_runs.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getRuns()} list.
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse addRun(com.top_logic.ai.chat.api.messages.RecordedRunDto value) {
		internalAddRun(value);
		return this;
	}

	/** Implementation of {@link #addRun(com.top_logic.ai.chat.api.messages.RecordedRunDto)} without chain call utility. */
	protected final void internalAddRun(com.top_logic.ai.chat.api.messages.RecordedRunDto value) {
		_runs.add(value);
	}

	/**
	 * Removes a value from the {@link #getRuns()} list.
	 */
	public final void removeRun(com.top_logic.ai.chat.api.messages.RecordedRunDto value) {
		_runs.remove(value);
	}

	/**
	 * The ids of the files named in <code>turnsJson</code> that the account cannot read, mostly
	 * because they were deleted or have expired. The browser shows their names without a link.
	 */
	public final java.util.List<String> getMissingFiles() {
		return _missingFiles;
	}

	/**
	 * @see #getMissingFiles()
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse setMissingFiles(java.util.List<? extends String> value) {
		internalSetMissingFiles(value);
		return this;
	}

	/** Internal setter for {@link #getMissingFiles()} without chain call utility. */
	protected final void internalSetMissingFiles(java.util.List<? extends String> value) {
		_missingFiles.clear();
		_missingFiles.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getMissingFiles()} list.
	 */
	public com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse addMissingFile(String value) {
		internalAddMissingFile(value);
		return this;
	}

	/** Implementation of {@link #addMissingFile(String)} without chain call utility. */
	protected final void internalAddMissingFile(String value) {
		_missingFiles.add(value);
	}

	/**
	 * Removes a value from the {@link #getMissingFiles()} list.
	 */
	public final void removeMissingFile(String value) {
		_missingFiles.remove(value);
	}

	@Override
	public String jsonType() {
		return CHAT_SESSION_DETAIL_RESPONSE__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			ID__PROP, 
			TITLE__PROP, 
			TURNS_JSON__PROP, 
			LAST_PROMPT_USAGE__PROP, 
			CONTEXT_WINDOW__PROP, 
			PROMPT_MODEL__PROP, 
			LAST_AGENT__PROP, 
			LAST_MODEL__PROP, 
			FEEDBACK__PROP, 
			ASKS_ANOTHER__PROP, 
			LAST_EFFORT__PROP, 
			APPROVAL_MODE__PROP, 
			LAST_COMPOSITION__PROP, 
			IN_FLIGHT__PROP, 
			FEATURES__PROP, 
			RUNS__PROP, 
			MISSING_FILES__PROP);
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
			case ID__PROP: return getId();
			case TITLE__PROP: return getTitle();
			case TURNS_JSON__PROP: return getTurnsJson();
			case LAST_PROMPT_USAGE__PROP: return getLastPromptUsage();
			case CONTEXT_WINDOW__PROP: return getContextWindow();
			case PROMPT_MODEL__PROP: return getPromptModel();
			case LAST_AGENT__PROP: return getLastAgent();
			case LAST_MODEL__PROP: return getLastModel();
			case FEEDBACK__PROP: return getFeedback();
			case ASKS_ANOTHER__PROP: return isAsksAnother();
			case LAST_EFFORT__PROP: return getLastEffort();
			case APPROVAL_MODE__PROP: return getApprovalMode();
			case LAST_COMPOSITION__PROP: return getLastComposition();
			case IN_FLIGHT__PROP: return getInFlight();
			case FEATURES__PROP: return getFeatures();
			case RUNS__PROP: return getRuns();
			case MISSING_FILES__PROP: return getMissingFiles();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case ID__PROP: internalSetId((String) value); break;
			case TITLE__PROP: internalSetTitle((String) value); break;
			case TURNS_JSON__PROP: internalSetTurnsJson((String) value); break;
			case LAST_PROMPT_USAGE__PROP: internalSetLastPromptUsage((com.top_logic.ai.chat.api.messages.TokenUsageDto) value); break;
			case CONTEXT_WINDOW__PROP: internalSetContextWindow((int) value); break;
			case PROMPT_MODEL__PROP: internalSetPromptModel((String) value); break;
			case LAST_AGENT__PROP: internalSetLastAgent((String) value); break;
			case LAST_MODEL__PROP: internalSetLastModel((String) value); break;
			case FEEDBACK__PROP: internalSetFeedback(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.MessageFeedbackDto.class, value)); break;
			case ASKS_ANOTHER__PROP: internalSetAsksAnother((boolean) value); break;
			case LAST_EFFORT__PROP: internalSetLastEffort((String) value); break;
			case APPROVAL_MODE__PROP: internalSetApprovalMode((String) value); break;
			case LAST_COMPOSITION__PROP: internalSetLastComposition((com.top_logic.ai.chat.api.messages.ContextCompositionEvent) value); break;
			case IN_FLIGHT__PROP: internalSetInFlight((com.top_logic.ai.chat.api.messages.InFlightRunDto) value); break;
			case FEATURES__PROP: internalSetFeatures((com.top_logic.ai.chat.api.messages.ConversationFeaturesDto) value); break;
			case RUNS__PROP: internalSetRuns(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.RecordedRunDto.class, value)); break;
			case MISSING_FILES__PROP: internalSetMissingFiles(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse readChatSessionDetailResponse(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse result = new com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse();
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
		out.name(ID__PROP);
		out.value(getId());
		out.name(TITLE__PROP);
		out.value(getTitle());
		out.name(TURNS_JSON__PROP);
		out.value(getTurnsJson());
		if (hasLastPromptUsage()) {
			out.name(LAST_PROMPT_USAGE__PROP);
			getLastPromptUsage().writeTo(out);
		}
		out.name(CONTEXT_WINDOW__PROP);
		out.value(getContextWindow());
		out.name(PROMPT_MODEL__PROP);
		out.value(getPromptModel());
		out.name(LAST_AGENT__PROP);
		out.value(getLastAgent());
		out.name(LAST_MODEL__PROP);
		out.value(getLastModel());
		out.name(FEEDBACK__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.MessageFeedbackDto x : getFeedback()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(ASKS_ANOTHER__PROP);
		out.value(isAsksAnother());
		out.name(LAST_EFFORT__PROP);
		out.value(getLastEffort());
		out.name(APPROVAL_MODE__PROP);
		out.value(getApprovalMode());
		if (hasLastComposition()) {
			out.name(LAST_COMPOSITION__PROP);
			getLastComposition().writeTo(out);
		}
		if (hasInFlight()) {
			out.name(IN_FLIGHT__PROP);
			getInFlight().writeTo(out);
		}
		if (hasFeatures()) {
			out.name(FEATURES__PROP);
			getFeatures().writeTo(out);
		}
		out.name(RUNS__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.RecordedRunDto x : getRuns()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(MISSING_FILES__PROP);
		out.beginArray();
		for (String x : getMissingFiles()) {
			out.value(x);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case ID__PROP: setId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TITLE__PROP: setTitle(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TURNS_JSON__PROP: setTurnsJson(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case LAST_PROMPT_USAGE__PROP: setLastPromptUsage(com.top_logic.ai.chat.api.messages.TokenUsageDto.readTokenUsageDto(in)); break;
			case CONTEXT_WINDOW__PROP: setContextWindow(in.nextInt()); break;
			case PROMPT_MODEL__PROP: setPromptModel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case LAST_AGENT__PROP: setLastAgent(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case LAST_MODEL__PROP: setLastModel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case FEEDBACK__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.MessageFeedbackDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.MessageFeedbackDto.readMessageFeedbackDto(in));
				}
				in.endArray();
				setFeedback(newValue);
			}
			break;
			case ASKS_ANOTHER__PROP: setAsksAnother(in.nextBoolean()); break;
			case LAST_EFFORT__PROP: setLastEffort(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case APPROVAL_MODE__PROP: setApprovalMode(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case LAST_COMPOSITION__PROP: setLastComposition(com.top_logic.ai.chat.api.messages.ContextCompositionEvent.readContextCompositionEvent(in)); break;
			case IN_FLIGHT__PROP: setInFlight(com.top_logic.ai.chat.api.messages.InFlightRunDto.readInFlightRunDto(in)); break;
			case FEATURES__PROP: setFeatures(com.top_logic.ai.chat.api.messages.ConversationFeaturesDto.readConversationFeaturesDto(in)); break;
			case RUNS__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.RecordedRunDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.RecordedRunDto.readRecordedRunDto(in));
				}
				in.endArray();
				setRuns(newValue);
			}
			break;
			case MISSING_FILES__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setMissingFiles(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
