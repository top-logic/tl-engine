package com.top_logic.ai.chat.api.messages;

/**
 * What a person can choose in an {@link ElicitationFieldDto}.
 */
public class ElicitationOptionDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.ElicitationOptionDto} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.ElicitationOptionDto create() {
		return new com.top_logic.ai.chat.api.messages.ElicitationOptionDto();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.ElicitationOptionDto} type in JSON format. */
	public static final String ELICITATION_OPTION_DTO__TYPE = "ElicitationOptionDto";

	/** @see #getValue() */
	public static final String VALUE__PROP = "value";

	/** @see #getLabel() */
	public static final String LABEL__PROP = "label";

	private String _value = "";

	private String _label = "";

	/**
	 * Creates a {@link ElicitationOptionDto} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.ElicitationOptionDto#create()
	 */
	protected ElicitationOptionDto() {
		super();
	}

	/**
	 * What goes into the answer.
	 */
	public final String getValue() {
		return _value;
	}

	/**
	 * @see #getValue()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationOptionDto setValue(String value) {
		internalSetValue(value);
		return this;
	}

	/** Internal setter for {@link #getValue()} without chain call utility. */
	protected final void internalSetValue(String value) {
		_value = value;
	}

	/**
	 * What the person sees.
	 */
	public final String getLabel() {
		return _label;
	}

	/**
	 * @see #getLabel()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationOptionDto setLabel(String value) {
		internalSetLabel(value);
		return this;
	}

	/** Internal setter for {@link #getLabel()} without chain call utility. */
	protected final void internalSetLabel(String value) {
		_label = value;
	}

	@Override
	public String jsonType() {
		return ELICITATION_OPTION_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			VALUE__PROP, 
			LABEL__PROP);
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
			case VALUE__PROP: return getValue();
			case LABEL__PROP: return getLabel();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case VALUE__PROP: internalSetValue((String) value); break;
			case LABEL__PROP: internalSetLabel((String) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.ElicitationOptionDto readElicitationOptionDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.ElicitationOptionDto result = new com.top_logic.ai.chat.api.messages.ElicitationOptionDto();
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
		out.name(VALUE__PROP);
		out.value(getValue());
		out.name(LABEL__PROP);
		out.value(getLabel());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case VALUE__PROP: setValue(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case LABEL__PROP: setLabel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			default: super.readField(in, field);
		}
	}

}
