package com.top_logic.ai.chat.api.messages;

/**
 * The {@code draft} frame: the text and the files the account has not sent yet in the conversation,
 * changed in another place that shows it.
 */
public class DraftEvent extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.DraftEvent} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.DraftEvent create() {
		return new com.top_logic.ai.chat.api.messages.DraftEvent();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.DraftEvent} type in JSON format. */
	public static final String DRAFT_EVENT__TYPE = "DraftEvent";

	/** @see #getText() */
	public static final String TEXT__PROP = "text";

	/** @see #getAttachments() */
	public static final String ATTACHMENTS__PROP = "attachments";

	private String _text = "";

	private final java.util.List<com.top_logic.ai.chat.api.messages.DraftAttachmentDto> _attachments = new java.util.ArrayList<>();

	/**
	 * Creates a {@link DraftEvent} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.DraftEvent#create()
	 */
	protected DraftEvent() {
		super();
	}

	/**
	 * The unsent text.
	 */
	public final String getText() {
		return _text;
	}

	/**
	 * @see #getText()
	 */
	public com.top_logic.ai.chat.api.messages.DraftEvent setText(String value) {
		internalSetText(value);
		return this;
	}

	/** Internal setter for {@link #getText()} without chain call utility. */
	protected final void internalSetText(String value) {
		_text = value;
	}

	/**
	 * The unsent files.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.DraftAttachmentDto> getAttachments() {
		return _attachments;
	}

	/**
	 * @see #getAttachments()
	 */
	public com.top_logic.ai.chat.api.messages.DraftEvent setAttachments(java.util.List<? extends com.top_logic.ai.chat.api.messages.DraftAttachmentDto> value) {
		internalSetAttachments(value);
		return this;
	}

	/** Internal setter for {@link #getAttachments()} without chain call utility. */
	protected final void internalSetAttachments(java.util.List<? extends com.top_logic.ai.chat.api.messages.DraftAttachmentDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'attachments' cannot be null.");
		_attachments.clear();
		_attachments.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getAttachments()} list.
	 */
	public com.top_logic.ai.chat.api.messages.DraftEvent addAttachment(com.top_logic.ai.chat.api.messages.DraftAttachmentDto value) {
		internalAddAttachment(value);
		return this;
	}

	/** Implementation of {@link #addAttachment(com.top_logic.ai.chat.api.messages.DraftAttachmentDto)} without chain call utility. */
	protected final void internalAddAttachment(com.top_logic.ai.chat.api.messages.DraftAttachmentDto value) {
		_attachments.add(value);
	}

	/**
	 * Removes a value from the {@link #getAttachments()} list.
	 */
	public final void removeAttachment(com.top_logic.ai.chat.api.messages.DraftAttachmentDto value) {
		_attachments.remove(value);
	}

	@Override
	public String jsonType() {
		return DRAFT_EVENT__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			TEXT__PROP, 
			ATTACHMENTS__PROP);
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
			case TEXT__PROP: return getText();
			case ATTACHMENTS__PROP: return getAttachments();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case TEXT__PROP: internalSetText((String) value); break;
			case ATTACHMENTS__PROP: internalSetAttachments(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.DraftAttachmentDto.class, value)); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.DraftEvent readDraftEvent(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.DraftEvent result = new com.top_logic.ai.chat.api.messages.DraftEvent();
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
		out.name(TEXT__PROP);
		out.value(getText());
		out.name(ATTACHMENTS__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.DraftAttachmentDto x : getAttachments()) {
			x.writeTo(out);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case TEXT__PROP: setText(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case ATTACHMENTS__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.DraftAttachmentDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.DraftAttachmentDto.readDraftAttachmentDto(in));
				}
				in.endArray();
				setAttachments(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
