package com.top_logic.ai.chat.api.messages;

/**
 * One field of the form with which an MCP server asks a person.
 */
public class ElicitationFieldDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.chat.api.messages.ElicitationFieldDto} instance.
	 */
	public static com.top_logic.ai.chat.api.messages.ElicitationFieldDto create() {
		return new com.top_logic.ai.chat.api.messages.ElicitationFieldDto();
	}

	/** Identifier for the {@link com.top_logic.ai.chat.api.messages.ElicitationFieldDto} type in JSON format. */
	public static final String ELICITATION_FIELD_DTO__TYPE = "ElicitationFieldDto";

	/** @see #getName() */
	public static final String NAME__PROP = "name";

	/** @see #getTitle() */
	public static final String TITLE__PROP = "title";

	/** @see #getDescription() */
	public static final String DESCRIPTION__PROP = "description";

	/** @see #getKind() */
	public static final String KIND__PROP = "kind";

	/** @see #isRequired() */
	public static final String REQUIRED__PROP = "required";

	/** @see #getFormat() */
	public static final String FORMAT__PROP = "format";

	/** @see #getMin() */
	public static final String MIN__PROP = "min";

	/** @see #getMax() */
	public static final String MAX__PROP = "max";

	/** @see #getOptions() */
	public static final String OPTIONS__PROP = "options";

	/** @see #getDefaults() */
	public static final String DEFAULTS__PROP = "defaults";

	private String _name = "";

	private String _title = "";

	private String _description = "";

	private String _kind = "";

	private boolean _required = false;

	private String _format = "";

	private String _min = "";

	private String _max = "";

	private final java.util.List<com.top_logic.ai.chat.api.messages.ElicitationOptionDto> _options = new java.util.ArrayList<>();

	private final java.util.List<String> _defaults = new java.util.ArrayList<>();

	/**
	 * Creates a {@link ElicitationFieldDto} instance.
	 *
	 * @see com.top_logic.ai.chat.api.messages.ElicitationFieldDto#create()
	 */
	protected ElicitationFieldDto() {
		super();
	}

	/**
	 * The key of the value in the answer.
	 */
	public final String getName() {
		return _name;
	}

	/**
	 * @see #getName()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setName(String value) {
		internalSetName(value);
		return this;
	}

	/** Internal setter for {@link #getName()} without chain call utility. */
	protected final void internalSetName(String value) {
		_name = value;
	}

	/**
	 * What the server calls the field.
	 */
	public final String getTitle() {
		return _title;
	}

	/**
	 * @see #getTitle()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setTitle(String value) {
		internalSetTitle(value);
		return this;
	}

	/** Internal setter for {@link #getTitle()} without chain call utility. */
	protected final void internalSetTitle(String value) {
		_title = value;
	}

	/**
	 * An explanation of the field; empty for none.
	 */
	public final String getDescription() {
		return _description;
	}

	/**
	 * @see #getDescription()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setDescription(String value) {
		internalSetDescription(value);
		return this;
	}

	/** Internal setter for {@link #getDescription()} without chain call utility. */
	protected final void internalSetDescription(String value) {
		_description = value;
	}

	/**
	 * What the person enters: "text", "number", "integer", "boolean", "choice" for one option, or
	 * "choices" for any number of them.
	 */
	public final String getKind() {
		return _kind;
	}

	/**
	 * @see #getKind()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setKind(String value) {
		internalSetKind(value);
		return this;
	}

	/** Internal setter for {@link #getKind()} without chain call utility. */
	protected final void internalSetKind(String value) {
		_kind = value;
	}

	/**
	 * Whether the answer must have a value.
	 */
	public final boolean isRequired() {
		return _required;
	}

	/**
	 * @see #isRequired()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setRequired(boolean value) {
		internalSetRequired(value);
		return this;
	}

	/** Internal setter for {@link #isRequired()} without chain call utility. */
	protected final void internalSetRequired(boolean value) {
		_required = value;
	}

	/**
	 * For a text: "email", "uri", "date" or "date-time"; empty for any text.
	 */
	public final String getFormat() {
		return _format;
	}

	/**
	 * @see #getFormat()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setFormat(String value) {
		internalSetFormat(value);
		return this;
	}

	/** Internal setter for {@link #getFormat()} without chain call utility. */
	protected final void internalSetFormat(String value) {
		_format = value;
	}

	/**
	 * The lowest number, the smallest length of a text, or the smallest number of options; empty for
	 * none.
	 */
	public final String getMin() {
		return _min;
	}

	/**
	 * @see #getMin()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setMin(String value) {
		internalSetMin(value);
		return this;
	}

	/** Internal setter for {@link #getMin()} without chain call utility. */
	protected final void internalSetMin(String value) {
		_min = value;
	}

	/**
	 * The highest number, the greatest length of a text, or the greatest number of options; empty
	 * for none.
	 */
	public final String getMax() {
		return _max;
	}

	/**
	 * @see #getMax()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setMax(String value) {
		internalSetMax(value);
		return this;
	}

	/** Internal setter for {@link #getMax()} without chain call utility. */
	protected final void internalSetMax(String value) {
		_max = value;
	}

	/**
	 * What the person can choose.
	 */
	public final java.util.List<com.top_logic.ai.chat.api.messages.ElicitationOptionDto> getOptions() {
		return _options;
	}

	/**
	 * @see #getOptions()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setOptions(java.util.List<? extends com.top_logic.ai.chat.api.messages.ElicitationOptionDto> value) {
		internalSetOptions(value);
		return this;
	}

	/** Internal setter for {@link #getOptions()} without chain call utility. */
	protected final void internalSetOptions(java.util.List<? extends com.top_logic.ai.chat.api.messages.ElicitationOptionDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'options' cannot be null.");
		_options.clear();
		_options.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getOptions()} list.
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto addOption(com.top_logic.ai.chat.api.messages.ElicitationOptionDto value) {
		internalAddOption(value);
		return this;
	}

	/** Implementation of {@link #addOption(com.top_logic.ai.chat.api.messages.ElicitationOptionDto)} without chain call utility. */
	protected final void internalAddOption(com.top_logic.ai.chat.api.messages.ElicitationOptionDto value) {
		_options.add(value);
	}

	/**
	 * Removes a value from the {@link #getOptions()} list.
	 */
	public final void removeOption(com.top_logic.ai.chat.api.messages.ElicitationOptionDto value) {
		_options.remove(value);
	}

	/**
	 * What the field starts with: nothing, one value, or for "choices" any number of them.
	 */
	public final java.util.List<String> getDefaults() {
		return _defaults;
	}

	/**
	 * @see #getDefaults()
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto setDefaults(java.util.List<? extends String> value) {
		internalSetDefaults(value);
		return this;
	}

	/** Internal setter for {@link #getDefaults()} without chain call utility. */
	protected final void internalSetDefaults(java.util.List<? extends String> value) {
		_defaults.clear();
		_defaults.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getDefaults()} list.
	 */
	public com.top_logic.ai.chat.api.messages.ElicitationFieldDto addDefault(String value) {
		internalAddDefault(value);
		return this;
	}

	/** Implementation of {@link #addDefault(String)} without chain call utility. */
	protected final void internalAddDefault(String value) {
		_defaults.add(value);
	}

	/**
	 * Removes a value from the {@link #getDefaults()} list.
	 */
	public final void removeDefault(String value) {
		_defaults.remove(value);
	}

	@Override
	public String jsonType() {
		return ELICITATION_FIELD_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			NAME__PROP, 
			TITLE__PROP, 
			DESCRIPTION__PROP, 
			KIND__PROP, 
			REQUIRED__PROP, 
			FORMAT__PROP, 
			MIN__PROP, 
			MAX__PROP, 
			OPTIONS__PROP, 
			DEFAULTS__PROP);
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
			case NAME__PROP: return getName();
			case TITLE__PROP: return getTitle();
			case DESCRIPTION__PROP: return getDescription();
			case KIND__PROP: return getKind();
			case REQUIRED__PROP: return isRequired();
			case FORMAT__PROP: return getFormat();
			case MIN__PROP: return getMin();
			case MAX__PROP: return getMax();
			case OPTIONS__PROP: return getOptions();
			case DEFAULTS__PROP: return getDefaults();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case NAME__PROP: internalSetName((String) value); break;
			case TITLE__PROP: internalSetTitle((String) value); break;
			case DESCRIPTION__PROP: internalSetDescription((String) value); break;
			case KIND__PROP: internalSetKind((String) value); break;
			case REQUIRED__PROP: internalSetRequired((boolean) value); break;
			case FORMAT__PROP: internalSetFormat((String) value); break;
			case MIN__PROP: internalSetMin((String) value); break;
			case MAX__PROP: internalSetMax((String) value); break;
			case OPTIONS__PROP: internalSetOptions(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.chat.api.messages.ElicitationOptionDto.class, value)); break;
			case DEFAULTS__PROP: internalSetDefaults(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.chat.api.messages.ElicitationFieldDto readElicitationFieldDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.chat.api.messages.ElicitationFieldDto result = new com.top_logic.ai.chat.api.messages.ElicitationFieldDto();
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
		out.name(NAME__PROP);
		out.value(getName());
		out.name(TITLE__PROP);
		out.value(getTitle());
		out.name(DESCRIPTION__PROP);
		out.value(getDescription());
		out.name(KIND__PROP);
		out.value(getKind());
		out.name(REQUIRED__PROP);
		out.value(isRequired());
		out.name(FORMAT__PROP);
		out.value(getFormat());
		out.name(MIN__PROP);
		out.value(getMin());
		out.name(MAX__PROP);
		out.value(getMax());
		out.name(OPTIONS__PROP);
		out.beginArray();
		for (com.top_logic.ai.chat.api.messages.ElicitationOptionDto x : getOptions()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(DEFAULTS__PROP);
		out.beginArray();
		for (String x : getDefaults()) {
			out.value(x);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case NAME__PROP: setName(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TITLE__PROP: setTitle(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case DESCRIPTION__PROP: setDescription(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case KIND__PROP: setKind(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case REQUIRED__PROP: setRequired(in.nextBoolean()); break;
			case FORMAT__PROP: setFormat(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case MIN__PROP: setMin(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case MAX__PROP: setMax(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case OPTIONS__PROP: {
				java.util.List<com.top_logic.ai.chat.api.messages.ElicitationOptionDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.chat.api.messages.ElicitationOptionDto.readElicitationOptionDto(in));
				}
				in.endArray();
				setOptions(newValue);
			}
			break;
			case DEFAULTS__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setDefaults(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
