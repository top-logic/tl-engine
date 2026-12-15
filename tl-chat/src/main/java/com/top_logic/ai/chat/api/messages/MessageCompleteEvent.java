package com.top_logic.ai.chat.api.messages;

/**
 * SSE event for completed assistant message with server-rendered HTML.
 */
public class MessageCompleteEvent extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.MessageCompleteEvent} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.MessageCompleteEvent create() {
		return new com.top_logic.ai.chat.api.messages.MessageCompleteEvent();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.MessageCompleteEvent} type in JSON format. */
	public static final String MESSAGE_COMPLETE_EVENT__TYPE = "MessageCompleteEvent";

	/** @see #getContentHtml() */
	public static final String CONTENT_HTML__PROP = "contentHtml";

	/** @see #getContentText() */
	public static final String CONTENT_TEXT__PROP = "contentText";

	/** @see #getCitations() */
	public static final String CITATIONS__PROP = "citations";

	/** @see #getTimestamp() */
	public static final String TIMESTAMP__PROP = "timestamp";

	private String _contentHtml = "";

	private String _contentText = "";

	private final java.util.List<com.top_logic.ai.chat.api.messages.CitationDto> _citations = new java.util.ArrayList<>();

	private long _timestamp = 0L;

	/**
	 * Creates a {@link MessageCompleteEvent} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.MessageCompleteEvent#create()
	 */
	protected MessageCompleteEvent() {
		super();
	}

	/**
	 * Server-rendered markdown-to-HTML content.
	 */
	public final String getContentHtml() {
		return _contentHtml;
	}

	/**
	 * @see #getContentHtml()
	 */
	public com.top_logic.ai.chat.api.messages.MessageCompleteEvent setContentHtml(String value) {
		internalSetContentHtml(value);
		return this;
	}

	/** Internal setter for {@link #getContentHtml()} without chain call utility. */
	protected final void internalSetContentHtml(String value) {
		_contentHtml = value;
	}

	/**
	 * Raw markdown text for persistence.
	 */
	public final String getContentText() {
		return _contentText;
	}

	/**
	 * @see #getContentText()
	 */
	public com.top_logic.ai.chat.api.messages.MessageCompleteEvent setContentText(String value) {
		internalSetContentText(value);
		return this;
	}

	/** Internal setter for {@link #getContentText()} without chain call utility. */
	protected final void internalSetContentText(String value) {
		_contentText = value;
	}

	/**
	 * Citations the validator kept, in marker order.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.CitationDto> getCitations() {
		return _citations;
	}

	/**
	 * @see #getCitations()
	 */
	public com.top_logic.ai.chat.api.messages.MessageCompleteEvent setCitations(java.util.List<? extends com.top_logic.ai.chat.api.messages.CitationDto> value) {
		internalSetCitations(value);
		return this;
	}

	/** Internal setter for {@link #getCitations()} without chain call utility. */
	protected final void internalSetCitations(java.util.List<? extends com.top_logic.ai.chat.api.messages.CitationDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'citations' cannot be null.");
		_citations.clear();
		_citations.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getCitations()} list.
	 */
	public com.top_logic.ai.chat.api.messages.MessageCompleteEvent addCitation(com.top_logic.ai.chat.api.messages.CitationDto value) {
		internalAddCitation(value);
		return this;
	}

	/** Implementation of {@link #addCitation(com.top_logic.ai.chat.api.messages.CitationDto)} without chain call utility. */
	protected final void internalAddCitation(com.top_logic.ai.chat.api.messages.CitationDto value) {
		_citations.add(value);
	}

	/**
	 * Removes a value from the {@link #getCitations()} list.
	 */
	public final void removeCitation(com.top_logic.ai.chat.api.messages.CitationDto value) {
		_citations.remove(value);
	}

	/**
	 * When the answer was given, in milliseconds since the epoch: the time recorded with its text,
	 * which a chat opened again shows. Zero when the turn recorded no text.
	 */
	public final long getTimestamp() {
		return _timestamp;
	}

	/**
	 * @see #getTimestamp()
	 */
	public com.top_logic.ai.chat.api.messages.MessageCompleteEvent setTimestamp(long value) {
		internalSetTimestamp(value);
		return this;
	}

	/** Internal setter for {@link #getTimestamp()} without chain call utility. */
	protected final void internalSetTimestamp(long value) {
		_timestamp = value;
	}

	@Override
	public String jsonType() {
		return MESSAGE_COMPLETE_EVENT__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			CONTENT_HTML__PROP, 
			CONTENT_TEXT__PROP, 
			CITATIONS__PROP, 
			TIMESTAMP__PROP);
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
			case CONTENT_HTML__PROP: return getContentHtml();
			case CONTENT_TEXT__PROP: return getContentText();
			case CITATIONS__PROP: return getCitations();
			case TIMESTAMP__PROP: return getTimestamp();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case CONTENT_HTML__PROP: internalSetContentHtml((String) value); break;
			case CONTENT_TEXT__PROP: internalSetContentText((String) value); break;
			case CITATIONS__PROP: internalSetCitations(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.CitationDto.class, value)); break;
			case TIMESTAMP__PROP: internalSetTimestamp((long) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.MessageCompleteEvent readMessageCompleteEvent(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.MessageCompleteEvent result = new com.top_logic.ai.chat.api.messages.MessageCompleteEvent();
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
		out.name(CONTENT_HTML__PROP);
		out.value(getContentHtml());
		out.name(CONTENT_TEXT__PROP);
		out.value(getContentText());
		out.name(CITATIONS__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.CitationDto x : getCitations()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(TIMESTAMP__PROP);
		out.value(getTimestamp());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case CONTENT_HTML__PROP: setContentHtml(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case CONTENT_TEXT__PROP: setContentText(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case CITATIONS__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.CitationDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.CitationDto.readCitationDto(in));
				}
				in.endArray();
				setCitations(newValue);
			}
			break;
			case TIMESTAMP__PROP: setTimestamp(in.nextLong()); break;
			default: super.readField(in, field);
		}
	}

}
