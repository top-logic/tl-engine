package com.top_logic.ai.core.session.persist.messages;

/**
 * One answer of the model: the parts of one assistant message.
 */
public class ModelAnswerDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.core.session.persist.messages.ModelAnswerDto} instance.
	 */
	public static com.top_logic.ai.core.session.persist.messages.ModelAnswerDto create() {
		return new com.top_logic.ai.core.session.persist.messages.ModelAnswerDto();
	}

	/** Identifier for the {@link com.top_logic.ai.core.session.persist.messages.ModelAnswerDto} type in JSON format. */
	public static final String MODEL_ANSWER_DTO__TYPE = "ModelAnswerDto";

	/** @see #getPartIds() */
	public static final String PART_IDS__PROP = "partIds";

	private final java.util.List<String> _partIds = new java.util.ArrayList<>();

	/**
	 * Creates a {@link ModelAnswerDto} instance.
	 *
	 * @see com.top_logic.ai.core.session.persist.messages.ModelAnswerDto#create()
	 */
	protected ModelAnswerDto() {
		super();
	}

	/**
	 * Identifiers of the parts, in the order of the message's content.
	 */
	public final java.util.List<String> getPartIds() {
		return _partIds;
	}

	/**
	 * @see #getPartIds()
	 */
	public com.top_logic.ai.core.session.persist.messages.ModelAnswerDto setPartIds(java.util.List<? extends String> value) {
		internalSetPartIds(value);
		return this;
	}

	/** Internal setter for {@link #getPartIds()} without chain call utility. */
	protected final void internalSetPartIds(java.util.List<? extends String> value) {
		_partIds.clear();
		_partIds.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getPartIds()} list.
	 */
	public com.top_logic.ai.core.session.persist.messages.ModelAnswerDto addPartId(String value) {
		internalAddPartId(value);
		return this;
	}

	/** Implementation of {@link #addPartId(String)} without chain call utility. */
	protected final void internalAddPartId(String value) {
		_partIds.add(value);
	}

	/**
	 * Removes a value from the {@link #getPartIds()} list.
	 */
	public final void removePartId(String value) {
		_partIds.remove(value);
	}

	@Override
	public String jsonType() {
		return MODEL_ANSWER_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			PART_IDS__PROP);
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
			case PART_IDS__PROP: return getPartIds();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case PART_IDS__PROP: internalSetPartIds(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.core.session.persist.messages.ModelAnswerDto readModelAnswerDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.core.session.persist.messages.ModelAnswerDto result = new com.top_logic.ai.core.session.persist.messages.ModelAnswerDto();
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
		out.name(PART_IDS__PROP);
		out.beginArray();
		for (String x : getPartIds()) {
			out.value(x);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case PART_IDS__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setPartIds(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
