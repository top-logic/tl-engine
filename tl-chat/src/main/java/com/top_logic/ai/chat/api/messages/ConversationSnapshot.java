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

	/** @see #getKey() */
	public static final String KEY__PROP = "key";

	/** @see #getDraft() */
	public static final String DRAFT__PROP = "draft";

	/** @see #getDraftAttachments() */
	public static final String DRAFT_ATTACHMENTS__PROP = "draftAttachments";

	/** @see #getSeq() */
	public static final String SEQ__PROP = "seq";

	/** @see #getTranscript() */
	public static final String TRANSCRIPT__PROP = "transcript";

	/** @see #getRunState() */
	public static final String RUN_STATE__PROP = "runState";

	private String _sessionId = "";

	private String _key = "";

	private String _draft = "";

	private final java.util.List<com.top_logic.ai.chat.api.messages.DraftAttachmentDto> _draftAttachments = new java.util.ArrayList<>();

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
	 * What names the conversation for the browser: the id of the chat, or a key of its own for a
	 * conversation that is not stored yet; empty while the control shows no conversation.
	 */
	public final String getKey() {
		return _key;
	}

	/**
	 * @see #getKey()
	 */
	public com.top_logic.ai.chat.api.messages.ConversationSnapshot setKey(String value) {
		internalSetKey(value);
		return this;
	}

	/** Internal setter for {@link #getKey()} without chain call utility. */
	protected final void internalSetKey(String value) {
		_key = value;
	}

	/**
	 * The text the account has written in the conversation and not sent yet.
	 */
	public final String getDraft() {
		return _draft;
	}

	/**
	 * @see #getDraft()
	 */
	public com.top_logic.ai.chat.api.messages.ConversationSnapshot setDraft(String value) {
		internalSetDraft(value);
		return this;
	}

	/** Internal setter for {@link #getDraft()} without chain call utility. */
	protected final void internalSetDraft(String value) {
		_draft = value;
	}

	/**
	 * The files the account has attached in the conversation and not sent yet.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.DraftAttachmentDto> getDraftAttachments() {
		return _draftAttachments;
	}

	/**
	 * @see #getDraftAttachments()
	 */
	public com.top_logic.ai.chat.api.messages.ConversationSnapshot setDraftAttachments(java.util.List<? extends com.top_logic.ai.chat.api.messages.DraftAttachmentDto> value) {
		internalSetDraftAttachments(value);
		return this;
	}

	/** Internal setter for {@link #getDraftAttachments()} without chain call utility. */
	protected final void internalSetDraftAttachments(java.util.List<? extends com.top_logic.ai.chat.api.messages.DraftAttachmentDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'draftAttachments' cannot be null.");
		_draftAttachments.clear();
		_draftAttachments.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getDraftAttachments()} list.
	 */
	public com.top_logic.ai.chat.api.messages.ConversationSnapshot addDraftAttachment(com.top_logic.ai.chat.api.messages.DraftAttachmentDto value) {
		internalAddDraftAttachment(value);
		return this;
	}

	/** Implementation of {@link #addDraftAttachment(com.top_logic.ai.chat.api.messages.DraftAttachmentDto)} without chain call utility. */
	protected final void internalAddDraftAttachment(com.top_logic.ai.chat.api.messages.DraftAttachmentDto value) {
		_draftAttachments.add(value);
	}

	/**
	 * Removes a value from the {@link #getDraftAttachments()} list.
	 */
	public final void removeDraftAttachment(com.top_logic.ai.chat.api.messages.DraftAttachmentDto value) {
		_draftAttachments.remove(value);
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
			KEY__PROP, 
			DRAFT__PROP, 
			DRAFT_ATTACHMENTS__PROP, 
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
			case KEY__PROP: return getKey();
			case DRAFT__PROP: return getDraft();
			case DRAFT_ATTACHMENTS__PROP: return getDraftAttachments();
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
			case KEY__PROP: internalSetKey((String) value); break;
			case DRAFT__PROP: internalSetDraft((String) value); break;
			case DRAFT_ATTACHMENTS__PROP: internalSetDraftAttachments(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.DraftAttachmentDto.class, value)); break;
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
		out.name(KEY__PROP);
		out.value(getKey());
		out.name(DRAFT__PROP);
		out.value(getDraft());
		out.name(DRAFT_ATTACHMENTS__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.DraftAttachmentDto x : getDraftAttachments()) {
			x.writeTo(out);
		}
		out.endArray();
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
			case KEY__PROP: setKey(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case DRAFT__PROP: setDraft(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case DRAFT_ATTACHMENTS__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.DraftAttachmentDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.DraftAttachmentDto.readDraftAttachmentDto(in));
				}
				in.endArray();
				setDraftAttachments(newValue);
			}
			break;
			case SEQ__PROP: setSeq(in.nextLong()); break;
			case TRANSCRIPT__PROP: setTranscript(com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse.readChatSessionDetailResponse(in)); break;
			case RUN_STATE__PROP: setRunState(com.top_logic.ai.chat.api.messages.RunStateEvent.readRunStateEvent(in)); break;
			default: super.readField(in, field);
		}
	}

}
