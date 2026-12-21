package com.top_logic.ai.core.session.persist.messages;

/**
 * The system prompt of a conversation, as it was composed with the first run, and what is needed to
 * tell a later run how the situation differs from what the prompt states.
 */
public class ConversationPromptDto extends de.haumacher.msgbuf.data.AbstractDataObject implements de.haumacher.msgbuf.data.ReflectiveDataObject {

	/**
	 * Creates a {@link com.top_logic.ai.core.session.persist.messages.ConversationPromptDto} instance.
	 */
	public static com.top_logic.ai.core.session.persist.messages.ConversationPromptDto create() {
		return new com.top_logic.ai.core.session.persist.messages.ConversationPromptDto();
	}

	/** Identifier for the {@link com.top_logic.ai.core.session.persist.messages.ConversationPromptDto} type in JSON format. */
	public static final String CONVERSATION_PROMPT_DTO__TYPE = "ConversationPromptDto";

	/** @see #getVersion() */
	public static final String VERSION__PROP = "version";

	/** @see #getAgent() */
	public static final String AGENT__PROP = "agent";

	/** @see #getAccount() */
	public static final String ACCOUNT__PROP = "account";

	/** @see #getSystemPrompt() */
	public static final String SYSTEM_PROMPT__PROP = "systemPrompt";

	/** @see #getSituation() */
	public static final String SITUATION__PROP = "situation";

	/** @see #getPlaceholders() */
	public static final String PLACEHOLDERS__PROP = "placeholders";

	/** @see #getValues() */
	public static final String VALUES__PROP = "values";

	/** @see #getChanged() */
	public static final String CHANGED__PROP = "changed";

	/** @see #getWithheldBlocks() */
	public static final String WITHHELD_BLOCKS__PROP = "withheldBlocks";

	private int _version = 0;

	private String _agent = "";

	private String _account = "";

	private String _systemPrompt = "";

	private String _situation = "";

	private final java.util.List<String> _placeholders = new java.util.ArrayList<>();

	private final java.util.List<com.top_logic.ai.core.session.persist.messages.PromptValueDto> _values = new java.util.ArrayList<>();

	private final java.util.List<String> _changed = new java.util.ArrayList<>();

	private final java.util.List<String> _withheldBlocks = new java.util.ArrayList<>();

	/**
	 * Creates a {@link ConversationPromptDto} instance.
	 *
	 * @see com.top_logic.ai.core.session.persist.messages.ConversationPromptDto#create()
	 */
	protected ConversationPromptDto() {
		super();
	}

	/**
	 * The version of this format.
	 */
	public final int getVersion() {
		return _version;
	}

	/**
	 * @see #getVersion()
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto setVersion(int value) {
		internalSetVersion(value);
		return this;
	}

	/** Internal setter for {@link #getVersion()} without chain call utility. */
	protected final void internalSetVersion(int value) {
		_version = value;
	}

	/**
	 * The name of the agent whose prompt this is.
	 */
	public final String getAgent() {
		return _agent;
	}

	/**
	 * @see #getAgent()
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto setAgent(String value) {
		internalSetAgent(value);
		return this;
	}

	/** Internal setter for {@link #getAgent()} without chain call utility. */
	protected final void internalSetAgent(String value) {
		_agent = value;
	}

	/**
	 * The ID of the account the prompt was composed for; empty for a run of no account.
	 */
	public final String getAccount() {
		return _account;
	}

	/**
	 * @see #getAccount()
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto setAccount(String value) {
		internalSetAccount(value);
		return this;
	}

	/** Internal setter for {@link #getAccount()} without chain call utility. */
	protected final void internalSetAccount(String value) {
		_account = value;
	}

	/**
	 * The system prompt, without the standing rule the agent loop appends.
	 */
	public final String getSystemPrompt() {
		return _systemPrompt;
	}

	/**
	 * @see #getSystemPrompt()
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto setSystemPrompt(String value) {
		internalSetSystemPrompt(value);
		return this;
	}

	/** Internal setter for {@link #getSystemPrompt()} without chain call utility. */
	protected final void internalSetSystemPrompt(String value) {
		_systemPrompt = value;
	}

	/**
	 * The part of {@link #getSystemPrompt()} that states the situation, for the record of a run.
	 */
	public final String getSituation() {
		return _situation;
	}

	/**
	 * @see #getSituation()
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto setSituation(String value) {
		internalSetSituation(value);
		return this;
	}

	/** Internal setter for {@link #getSituation()} without chain call utility. */
	protected final void internalSetSituation(String value) {
		_situation = value;
	}

	/**
	 * The names of the placeholders the prompt was composed with. What is stated by another one is
	 * not in the prompt.
	 */
	public final java.util.List<String> getPlaceholders() {
		return _placeholders;
	}

	/**
	 * @see #getPlaceholders()
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto setPlaceholders(java.util.List<? extends String> value) {
		internalSetPlaceholders(value);
		return this;
	}

	/** Internal setter for {@link #getPlaceholders()} without chain call utility. */
	protected final void internalSetPlaceholders(java.util.List<? extends String> value) {
		_placeholders.clear();
		_placeholders.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getPlaceholders()} list.
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto addPlaceholder(String value) {
		internalAddPlaceholder(value);
		return this;
	}

	/** Implementation of {@link #addPlaceholder(String)} without chain call utility. */
	protected final void internalAddPlaceholder(String value) {
		_placeholders.add(value);
	}

	/**
	 * Removes a value from the {@link #getPlaceholders()} list.
	 */
	public final void removePlaceholder(String value) {
		_placeholders.remove(value);
	}

	/**
	 * The values the prompt states. A value that was empty is not listed.
	 */
	public final java.util.List<com.top_logic.ai.core.session.persist.messages.PromptValueDto> getValues() {
		return _values;
	}

	/**
	 * @see #getValues()
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto setValues(java.util.List<? extends com.top_logic.ai.core.session.persist.messages.PromptValueDto> value) {
		internalSetValues(value);
		return this;
	}

	/** Internal setter for {@link #getValues()} without chain call utility. */
	protected final void internalSetValues(java.util.List<? extends com.top_logic.ai.core.session.persist.messages.PromptValueDto> value) {
		if (value == null) throw new IllegalArgumentException("Property 'values' cannot be null.");
		_values.clear();
		_values.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getValues()} list.
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto addValue(com.top_logic.ai.core.session.persist.messages.PromptValueDto value) {
		internalAddValue(value);
		return this;
	}

	/** Implementation of {@link #addValue(com.top_logic.ai.core.session.persist.messages.PromptValueDto)} without chain call utility. */
	protected final void internalAddValue(com.top_logic.ai.core.session.persist.messages.PromptValueDto value) {
		_values.add(value);
	}

	/**
	 * Removes a value from the {@link #getValues()} list.
	 */
	public final void removeValue(com.top_logic.ai.core.session.persist.messages.PromptValueDto value) {
		_values.remove(value);
	}

	/**
	 * The names of the values that differed from the prompt in some run. Each later turn states
	 * them.
	 */
	public final java.util.List<String> getChanged() {
		return _changed;
	}

	/**
	 * @see #getChanged()
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto setChanged(java.util.List<? extends String> value) {
		internalSetChanged(value);
		return this;
	}

	/** Internal setter for {@link #getChanged()} without chain call utility. */
	protected final void internalSetChanged(java.util.List<? extends String> value) {
		_changed.clear();
		_changed.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getChanged()} list.
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto addChanged(String value) {
		internalAddChanged(value);
		return this;
	}

	/** Implementation of {@link #addChanged(String)} without chain call utility. */
	protected final void internalAddChanged(String value) {
		_changed.add(value);
	}

	/**
	 * Removes a value from the {@link #getChanged()} list.
	 */
	public final void removeChanged(String value) {
		_changed.remove(value);
	}

	/**
	 * Digests of the per-turn blocks of earlier turns that were composed for another account and are
	 * left out of the requests.
	 */
	public final java.util.List<String> getWithheldBlocks() {
		return _withheldBlocks;
	}

	/**
	 * @see #getWithheldBlocks()
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto setWithheldBlocks(java.util.List<? extends String> value) {
		internalSetWithheldBlocks(value);
		return this;
	}

	/** Internal setter for {@link #getWithheldBlocks()} without chain call utility. */
	protected final void internalSetWithheldBlocks(java.util.List<? extends String> value) {
		_withheldBlocks.clear();
		_withheldBlocks.addAll(value);
	}

	/**
	 * Adds a value to the {@link #getWithheldBlocks()} list.
	 */
	public com.top_logic.ai.core.session.persist.messages.ConversationPromptDto addWithheldBlock(String value) {
		internalAddWithheldBlock(value);
		return this;
	}

	/** Implementation of {@link #addWithheldBlock(String)} without chain call utility. */
	protected final void internalAddWithheldBlock(String value) {
		_withheldBlocks.add(value);
	}

	/**
	 * Removes a value from the {@link #getWithheldBlocks()} list.
	 */
	public final void removeWithheldBlock(String value) {
		_withheldBlocks.remove(value);
	}

	@Override
	public String jsonType() {
		return CONVERSATION_PROMPT_DTO__TYPE;
	}

	static final java.util.List<String> PROPERTIES;
	static {
		java.util.List<String> local = java.util.Arrays.asList(
			VERSION__PROP, 
			AGENT__PROP, 
			ACCOUNT__PROP, 
			SYSTEM_PROMPT__PROP, 
			SITUATION__PROP, 
			PLACEHOLDERS__PROP, 
			VALUES__PROP, 
			CHANGED__PROP, 
			WITHHELD_BLOCKS__PROP);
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
			case VERSION__PROP: return getVersion();
			case AGENT__PROP: return getAgent();
			case ACCOUNT__PROP: return getAccount();
			case SYSTEM_PROMPT__PROP: return getSystemPrompt();
			case SITUATION__PROP: return getSituation();
			case PLACEHOLDERS__PROP: return getPlaceholders();
			case VALUES__PROP: return getValues();
			case CHANGED__PROP: return getChanged();
			case WITHHELD_BLOCKS__PROP: return getWithheldBlocks();
			default: return null;
		}
	}

	@Override
	public void set(String field, Object value) {
		switch (field) {
			case VERSION__PROP: internalSetVersion((int) value); break;
			case AGENT__PROP: internalSetAgent((String) value); break;
			case ACCOUNT__PROP: internalSetAccount((String) value); break;
			case SYSTEM_PROMPT__PROP: internalSetSystemPrompt((String) value); break;
			case SITUATION__PROP: internalSetSituation((String) value); break;
			case PLACEHOLDERS__PROP: internalSetPlaceholders(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
			case VALUES__PROP: internalSetValues(de.haumacher.msgbuf.util.Conversions.asList(com.top_logic.ai.core.session.persist.messages.PromptValueDto.class, value)); break;
			case CHANGED__PROP: internalSetChanged(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
			case WITHHELD_BLOCKS__PROP: internalSetWithheldBlocks(de.haumacher.msgbuf.util.Conversions.asList(String.class, value)); break;
		}
	}

	/** Reads a new instance from the given reader. */
	public static com.top_logic.ai.core.session.persist.messages.ConversationPromptDto readConversationPromptDto(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.ai.core.session.persist.messages.ConversationPromptDto result = new com.top_logic.ai.core.session.persist.messages.ConversationPromptDto();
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
		out.name(VERSION__PROP);
		out.value(getVersion());
		out.name(AGENT__PROP);
		out.value(getAgent());
		out.name(ACCOUNT__PROP);
		out.value(getAccount());
		out.name(SYSTEM_PROMPT__PROP);
		out.value(getSystemPrompt());
		out.name(SITUATION__PROP);
		out.value(getSituation());
		out.name(PLACEHOLDERS__PROP);
		out.beginArray();
		for (String x : getPlaceholders()) {
			out.value(x);
		}
		out.endArray();
		out.name(VALUES__PROP);
		out.beginArray();
		for (com.top_logic.ai.core.session.persist.messages.PromptValueDto x : getValues()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(CHANGED__PROP);
		out.beginArray();
		for (String x : getChanged()) {
			out.value(x);
		}
		out.endArray();
		out.name(WITHHELD_BLOCKS__PROP);
		out.beginArray();
		for (String x : getWithheldBlocks()) {
			out.value(x);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case VERSION__PROP: setVersion(in.nextInt()); break;
			case AGENT__PROP: setAgent(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case ACCOUNT__PROP: setAccount(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case SYSTEM_PROMPT__PROP: setSystemPrompt(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case SITUATION__PROP: setSituation(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case PLACEHOLDERS__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setPlaceholders(newValue);
			}
			break;
			case VALUES__PROP: {
				java.util.List<com.top_logic.ai.core.session.persist.messages.PromptValueDto> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.ai.core.session.persist.messages.PromptValueDto.readPromptValueDto(in));
				}
				in.endArray();
				setValues(newValue);
			}
			break;
			case CHANGED__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setChanged(newValue);
			}
			break;
			case WITHHELD_BLOCKS__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setWithheldBlocks(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
