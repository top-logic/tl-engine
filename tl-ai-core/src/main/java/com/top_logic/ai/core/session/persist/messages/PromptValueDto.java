package com.top_logic.ai.core.session.persist.messages;

/**
 * One value that the system prompt of a conversation states.
 */
public class PromptValueDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.core.session.persist.messages.PromptValueDto} instance.
	 */
	public static com.top_logic.ai.core.session.persist.messages.PromptValueDto create() {
		return new com.top_logic.ai.core.session.persist.messages.PromptValueDto();
	}

	/** Identifier for the {@link com.top_logic.ai.core.session.persist.messages.PromptValueDto} type in JSON format. */
	public static final String PROMPT_VALUE_DTO__TYPE = "PromptValueDto";

	/** @see #getName() */
	public static final String NAME__PROP = "name";

	/** @see #getEntries() */
	public static final String ENTRIES__PROP = "entries";

	private String _name = "";

	private final java.util.List<String> _entries = new java.util.ArrayList<>();

	/**
	 * Creates a {@link PromptValueDto} instance.
	 *
	 * @see com.top_logic.ai.core.session.persist.messages.PromptValueDto#create()
	 */
	protected PromptValueDto() {
		super();
	}

	/**
	 * The name of the value, unique within its prompt.
	 */
	public final String getName() {
		return _name;
	}

	/**
	 * @see #getName()
	 */
	public com.top_logic.ai.core.session.persist.messages.PromptValueDto setName(String value) {
		internalSetName(value);
		return this;
	}

	/** Internal setter for {@link #getName()} without chain call utility. */
	protected final void internalSetName(String value) {
		_name = value;
	}

	/**
	 * The value, one entry for a simple value.
	 */
	public final java.util.List<String> getEntries() {
		return _entries;
	}

	/**
	 * @see #getEntries()
	 */
	public com.top_logic.ai.core.session.persist.messages.PromptValueDto setEntries(java.util.List<? extends String> value) {
		internalSetEntries(value);
		return this;
	}

	/** Internal setter for {@link #getEntries()} without chain call utility. */
	protected final void internalSetEntries(java.util.List<? extends String> value) {
		_entries.clear();
		_entries.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getEntries()} list.
	 */
	public com.top_logic.ai.core.session.persist.messages.PromptValueDto addEntry(String value) {
		internalAddEntry(value);
		return this;
	}

	/** Implementation of {@link #addEntry(String)} without chain call utility. */
	protected final void internalAddEntry(String value) {
		_entries.add(value);
	}

	/**
	 * Removes a value from the {@link #getEntries()} list.
	 */
	public final void removeEntry(String value) {
		_entries.remove(value);
	}

	@Override
	public String jsonType() {
		return PROMPT_VALUE_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			NAME__PROP, 
			ENTRIES__PROP);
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
			case ENTRIES__PROP: return getEntries();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case NAME__PROP: internalSetName((String) value); break;
			case ENTRIES__PROP: internalSetEntries(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.core.session.persist.messages.PromptValueDto readPromptValueDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.core.session.persist.messages.PromptValueDto result = new com.top_logic.ai.core.session.persist.messages.PromptValueDto();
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
		out.name(ENTRIES__PROP);
		out.beginArray();
		for (String x : getEntries()) {
			out.value(x);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case NAME__PROP: setName(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case ENTRIES__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setEntries(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
