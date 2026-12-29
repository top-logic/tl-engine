package com.top_logic.ai.chat.api.messages;

/**
 * SSE event saying that a message was sent into the conversation, before a run answers it.
 *
 * <p>
 * The window the message was sent from shows it already. Every other window showing the conversation
 * learns of it here, also when its run never starts.
 * </p>
 */
public class MessageSentEvent extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.MessageSentEvent} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.MessageSentEvent create() {
		return new com.top_logic.ai.chat.api.messages.MessageSentEvent();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.MessageSentEvent} type in JSON format. */
	public static final String MESSAGE_SENT_EVENT__TYPE = "MessageSentEvent";

	/** @see #getTurnId() */
	public static final String TURN_ID__PROP = "turnId";

	/** @see #getUserText() */
	public static final String USER_TEXT__PROP = "userText";

	/** @see #getTurnNumber() */
	public static final String TURN_NUMBER__PROP = "turnNumber";

	/** @see #isEdited() */
	public static final String EDITED__PROP = "edited";

	/** @see #getFiles() */
	public static final String FILES__PROP = "files";

	private String _turnId = "";

	private String _userText = "";

	private int _turnNumber = 0;

	private boolean _edited = false;

	private final java.util.List<com.top_logic.ai.chat.api.messages.MessageFileDto> _files = new java.util.ArrayList<>();

	/**
	 * Creates a {@link MessageSentEvent} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.MessageSentEvent#create()
	 */
	protected MessageSentEvent() {
		super();
	}

	/**
	 * ID of the turn the message opens, as in {@link ChatSessionDetailResponse#getTurnsJson()}.
	 */
	public final String getTurnId() {
		return _turnId;
	}

	/**
	 * @see #getTurnId()
	 */
	public com.top_logic.ai.chat.api.messages.MessageSentEvent setTurnId(String value) {
		internalSetTurnId(value);
		return this;
	}

	/** Internal setter for {@link #getTurnId()} without chain call utility. */
	protected final void internalSetTurnId(String value) {
		_turnId = value;
	}

	/**
	 * What the user said; empty for a message with files only.
	 */
	public final String getUserText() {
		return _userText;
	}

	/**
	 * @see #getUserText()
	 */
	public com.top_logic.ai.chat.api.messages.MessageSentEvent setUserText(String value) {
		internalSetUserText(value);
		return this;
	}

	/** Internal setter for {@link #getUserText()} without chain call utility. */
	protected final void internalSetUserText(String value) {
		_userText = value;
	}

	/**
	 * The number of the turn, counted from one. The turns from this one on that a window still shows
	 * were removed.
	 */
	public final int getTurnNumber() {
		return _turnNumber;
	}

	/**
	 * @see #getTurnNumber()
	 */
	public com.top_logic.ai.chat.api.messages.MessageSentEvent setTurnNumber(int value) {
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
	public com.top_logic.ai.chat.api.messages.MessageSentEvent setEdited(boolean value) {
		internalSetEdited(value);
		return this;
	}

	/** Internal setter for {@link #isEdited()} without chain call utility. */
	protected final void internalSetEdited(boolean value) {
		_edited = value;
	}

	/**
	 * The files of the message.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.MessageFileDto> getFiles() {
		return _files;
	}

	/**
	 * @see #getFiles()
	 */
	public com.top_logic.ai.chat.api.messages.MessageSentEvent setFiles(java.util.List<? extends com.top_logic.ai.chat.api.messages.MessageFileDto> value) {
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
	public com.top_logic.ai.chat.api.messages.MessageSentEvent addFile(com.top_logic.ai.chat.api.messages.MessageFileDto value) {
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
		return MESSAGE_SENT_EVENT__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			TURN_ID__PROP, 
			USER_TEXT__PROP, 
			TURN_NUMBER__PROP, 
			EDITED__PROP, 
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
			case TURN_ID__PROP: return getTurnId();
			case USER_TEXT__PROP: return getUserText();
			case TURN_NUMBER__PROP: return getTurnNumber();
			case EDITED__PROP: return isEdited();
			case FILES__PROP: return getFiles();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case TURN_ID__PROP: internalSetTurnId((String) value); break;
			case USER_TEXT__PROP: internalSetUserText((String) value); break;
			case TURN_NUMBER__PROP: internalSetTurnNumber((int) value); break;
			case EDITED__PROP: internalSetEdited((boolean) value); break;
			case FILES__PROP: internalSetFiles(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.MessageFileDto.class, value)); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.MessageSentEvent readMessageSentEvent(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.MessageSentEvent result = new com.top_logic.ai.chat.api.messages.MessageSentEvent();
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
		out.name(TURN_ID__PROP);
		out.value(getTurnId());
		out.name(USER_TEXT__PROP);
		out.value(getUserText());
		out.name(TURN_NUMBER__PROP);
		out.value(getTurnNumber());
		out.name(EDITED__PROP);
		out.value(isEdited());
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
			case TURN_ID__PROP: setTurnId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case USER_TEXT__PROP: setUserText(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TURN_NUMBER__PROP: setTurnNumber(in.nextInt()); break;
			case EDITED__PROP: setEdited(in.nextBoolean()); break;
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
