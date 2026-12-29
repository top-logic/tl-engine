package com.top_logic.ai.core.tools.authoring.messages;

/**
 * Short skill entry for listings.
 */
public class SkillSummary extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.core.tools.authoring.messages.SkillSummary} instance.
	 */
	public static com.top_logic.ai.core.tools.authoring.messages.SkillSummary create() {
		return new com.top_logic.ai.core.tools.authoring.messages.SkillSummary();
	}

	/** Identifier for the {@link com.top_logic.ai.core.tools.authoring.messages.SkillSummary} type in JSON format. */
	public static final String SKILL_SUMMARY__TYPE = "SkillSummary";

	/** @see #getName() */
	public static final String NAME__PROP = "name";

	/** @see #getDescription() */
	public static final String DESCRIPTION__PROP = "description";

	/** @see #getTools() */
	public static final String TOOLS__PROP = "tools";

	/** @see #getNotOffered() */
	public static final String NOT_OFFERED__PROP = "notOffered";

	private String _name = "";

	private String _description = "";

	private final java.util.List<String> _tools = new java.util.ArrayList<>();

	private String _notOffered = null;

	/**
	 * Creates a {@link SkillSummary} instance.
	 *
	 * @see com.top_logic.ai.core.tools.authoring.messages.SkillSummary#create()
	 */
	protected SkillSummary() {
		super();
	}

	/**
	 * Skill name.
	 */
	public final String getName() {
		return _name;
	}

	/**
	 * @see #getName()
	 */
	public com.top_logic.ai.core.tools.authoring.messages.SkillSummary setName(String value) {
		internalSetName(value);
		return this;
	}

	/** Internal setter for {@link #getName()} without chain call utility. */
	protected final void internalSetName(String value) {
		_name = value;
	}

	/**
	 * Skill description.
	 */
	public final String getDescription() {
		return _description;
	}

	/**
	 * @see #getDescription()
	 */
	public com.top_logic.ai.core.tools.authoring.messages.SkillSummary setDescription(String value) {
		internalSetDescription(value);
		return this;
	}

	/** Internal setter for {@link #getDescription()} without chain call utility. */
	protected final void internalSetDescription(String value) {
		_description = value;
	}

	/**
	 * Qualified tool names assigned to this skill.
	 */
	public final java.util.List<String> getTools() {
		return _tools;
	}

	/**
	 * @see #getTools()
	 */
	public com.top_logic.ai.core.tools.authoring.messages.SkillSummary setTools(java.util.List<? extends String> value) {
		internalSetTools(value);
		return this;
	}

	/** Internal setter for {@link #getTools()} without chain call utility. */
	protected final void internalSetTools(java.util.List<? extends String> value) {
		_tools.clear();
		_tools.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getTools()} list.
	 */
	public com.top_logic.ai.core.tools.authoring.messages.SkillSummary addTool(String value) {
		internalAddTool(value);
		return this;
	}

	/** Implementation of {@link #addTool(String)} without chain call utility. */
	protected final void internalAddTool(String value) {
		_tools.add(value);
	}

	/**
	 * Removes a value from the {@link #getTools()} list.
	 */
	public final void removeTool(String value) {
		_tools.remove(value);
	}

	/**
	 * Why no agent offers the skill to the current user at present, unset if its condition is met or
	 * it has none.
	 */
	public final String getNotOffered() {
		return _notOffered;
	}

	/**
	 * @see #getNotOffered()
	 */
	public com.top_logic.ai.core.tools.authoring.messages.SkillSummary setNotOffered(String value) {
		internalSetNotOffered(value);
		return this;
	}

	/** Internal setter for {@link #getNotOffered()} without chain call utility. */
	protected final void internalSetNotOffered(String value) {
		_notOffered = value;
	}

	/**
	 * Checks, whether {@link #getNotOffered()} has a value.
	 */
	public final boolean hasNotOffered() {
		return _notOffered != null;
	}

	@Override
	public String jsonType() {
		return SKILL_SUMMARY__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			NAME__PROP, 
			DESCRIPTION__PROP, 
			TOOLS__PROP, 
			NOT_OFFERED__PROP);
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
			case DESCRIPTION__PROP: return getDescription();
			case TOOLS__PROP: return getTools();
			case NOT_OFFERED__PROP: return getNotOffered();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case NAME__PROP: internalSetName((String) value); break;
			case DESCRIPTION__PROP: internalSetDescription((String) value); break;
			case TOOLS__PROP: internalSetTools(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
			case NOT_OFFERED__PROP: internalSetNotOffered((String) value); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.core.tools.authoring.messages.SkillSummary readSkillSummary(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.core.tools.authoring.messages.SkillSummary result = new com.top_logic.ai.core.tools.authoring.messages.SkillSummary();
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
		out.name(DESCRIPTION__PROP);
		out.value(getDescription());
		out.name(TOOLS__PROP);
		out.beginArray();
		for (String x : getTools()) {
			out.value(x);
		}
		out.endArray();
		if (hasNotOffered()) {
			out.name(NOT_OFFERED__PROP);
			out.value(getNotOffered());
		}
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case NAME__PROP: setName(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case DESCRIPTION__PROP: setDescription(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TOOLS__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setTools(newValue);
			}
			break;
			case NOT_OFFERED__PROP: setNotOffered(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			default: super.readField(in, field);
		}
	}

}
