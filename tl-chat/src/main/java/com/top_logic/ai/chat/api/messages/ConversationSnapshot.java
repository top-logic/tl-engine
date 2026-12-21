package com.top_logic.ai.chat.api.messages;

/**
 * What a chat control shows of the conversation its window shows, as the full state of the control
 * carries it: the conversation as it stands when the state is written, with the number of the last
 * batch of frames the control delivered before.
 *
 * <p>
 * The browser shows the snapshot and applies the batches that follow it; a batch it holds already
 * (a number not above {@link #getSeq()}) is in the snapshot.
 * </p>
 */
public class ConversationSnapshot extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.ConversationSnapshot} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.ConversationSnapshot create() {
		return new com.top_logic.ai.chat.api.messages.ConversationSnapshot();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.ConversationSnapshot} type in JSON format. */
	public static final String CONVERSATION_SNAPSHOT__TYPE = "ConversationSnapshot";

	/** @see #getSessionId() */
	public static final String SESSION_ID__PROP = "sessionId";

	/** @see #getSeq() */
	public static final String SEQ__PROP = "seq";

	/** @see #getTranscript() */
	public static final String TRANSCRIPT__PROP = "transcript";

	/** @see #getRunState() */
	public static final String RUN_STATE__PROP = "runState";

	private String _sessionId = "";

	private long _seq = 0L;

	private com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse _transcript = null;

	private com.top_logic.ai.chat.api.messages.RunStateEvent _runState = null;

	/**
	 * Creates a {@link ConversationSnapshot} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.ConversationSnapshot#create()
	 */
	protected ConversationSnapshot() {
		super();
	}

	/**
	 * The id of the chat; empty for a conversation that is not stored yet.
	 */
	public final String getSessionId() {
		return _sessionId;
	}

	/**
	 * @see #getSessionId()
	 */
	public com.top_logic.ai.chat.api.messages.ConversationSnapshot setSessionId(String value) {
		internalSetSessionId(value);
		return this;
	}

	/** Internal setter for {@link #getSessionId()} without chain call utility. */
	protected final void internalSetSessionId(String value) {
		_sessionId = value;
	}

	/**
	 * The number of the last batch of frames delivered to the control before the snapshot was taken.
	 */
	public final long getSeq() {
		return _seq;
	}

	/**
	 * @see #getSeq()
	 */
	public com.top_logic.ai.chat.api.messages.ConversationSnapshot setSeq(long value) {
		internalSetSeq(value);
		return this;
	}

	/** Internal setter for {@link #getSeq()} without chain call utility. */
	protected final void internalSetSeq(long value) {
		_seq = value;
	}

	/**
	 * The transcript of the chat; absent for a control that shows none, and for no stored chat.
	 */
	public final com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse getTranscript() {
		return _transcript;
	}

	/**
	 * @see #getTranscript()
	 */
	public com.top_logic.ai.chat.api.messages.ConversationSnapshot setTranscript(com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse value) {
		internalSetTranscript(value);
		return this;
	}

	/** Internal setter for {@link #getTranscript()} without chain call utility. */
	protected final void internalSetTranscript(com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse value) {
		_transcript = value;
	}

	/**
	 * Checks, whether {@link #getTranscript()} has a value.
	 */
	public final boolean hasTranscript() {
		return _transcript != null;
	}

	/**
	 * The run of the chat; absent where it could not be read.
	 */
	public final com.top_logic.ai.chat.api.messages.RunStateEvent getRunState() {
		return _runState;
	}

	/**
	 * @see #getRunState()
	 */
	public com.top_logic.ai.chat.api.messages.ConversationSnapshot setRunState(com.top_logic.ai.chat.api.messages.RunStateEvent value) {
		internalSetRunState(value);
		return this;
	}

	/** Internal setter for {@link #getRunState()} without chain call utility. */
	protected final void internalSetRunState(com.top_logic.ai.chat.api.messages.RunStateEvent value) {
		_runState = value;
	}

	/**
	 * Checks, whether {@link #getRunState()} has a value.
	 */
	public final boolean hasRunState() {
		return _runState != null;
	}

	@Override
	public String jsonType() {
		return CONVERSATION_SNAPSHOT__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			SESSION_ID__PROP, 
			SEQ__PROP, 
			TRANSCRIPT__PROP, 
			RUN_STATE__PROP);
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
			case SESSION_ID__PROP: return getSessionId();
			case SEQ__PROP: return getSeq();
			case TRANSCRIPT__PROP: return getTranscript();
			case RUN_STATE__PROP: return getRunState();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case SESSION_ID__PROP: internalSetSessionId((String) value); break;
			case SEQ__PROP: internalSetSeq((long) value); break;
			case TRANSCRIPT__PROP: internalSetTranscript((com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse) value); break;
			case RUN_STATE__PROP: internalSetRunState((com.top_logic.ai.chat.api.messages.RunStateEvent) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.ConversationSnapshot readConversationSnapshot(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.ConversationSnapshot result = new com.top_logic.ai.chat.api.messages.ConversationSnapshot();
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
		out.name(SESSION_ID__PROP);
		out.value(getSessionId());
		out.name(SEQ__PROP);
		out.value(getSeq());
		if (hasTranscript()) {
			out.name(TRANSCRIPT__PROP);
			getTranscript().writeTo(out);
		}
		if (hasRunState()) {
			out.name(RUN_STATE__PROP);
			getRunState().writeTo(out);
		}
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case SESSION_ID__PROP: setSessionId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case SEQ__PROP: setSeq(in.nextLong()); break;
			case TRANSCRIPT__PROP: setTranscript(com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse.readChatSessionDetailResponse(in)); break;
			case RUN_STATE__PROP: setRunState(com.top_logic.ai.chat.api.messages.RunStateEvent.readRunStateEvent(in)); break;
			default: super.readField(in, field);
		}
	}

}
