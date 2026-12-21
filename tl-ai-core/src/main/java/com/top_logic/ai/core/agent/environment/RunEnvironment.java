/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.Function;

import com.top_logic.ai.core.execution.AgentExecutionStore.MemoryKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.version.Version;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;

/**
 * What one agent run is told about the situation it happens in.
 *
 * <p>
 * Composed once, at the start of the run, from the acting account, the agent, the model and the
 * facts the host application stated. The result fills the {@code {{...}}} placeholders of the
 * agent's system prompt and - whether the prompt names them or not - is appended to it as one
 * {@code <environment>} block.
 * </p>
 *
 * <h2>One prompt for a conversation</h2>
 *
 * <p>
 * The block sits at the very front of every request of the conversation, which is exactly the part
 * the providers' prompt caches key on and the signatures of Claude's thinking cover. A conversation
 * therefore keeps the prompt composed with its first run, see {@link ConversationPrompt}. Every run
 * composes its environment nevertheless: the {@link #situation() values} are compared with those the
 * prompt states, and {@link TurnContext} states the ones that differ.
 * </p>
 *
 * <p>
 * The block carries the date at day granularity and never the time of day, and only the facts the
 * host marked {@link EnvironmentFact#stable() stable}. Facts that change while the conversation runs
 * are rendered by {@link TurnContext} into the turn itself.
 * </p>
 *
 * @see PromptPlaceholders
 * @see EnvironmentTemplate
 * @see TurnContext
 * @see UserMemories
 * @see ConversationPrompt
 */
public class RunEnvironment {

	/** Day granularity, unambiguous across locales, with the zone it is stated in. */
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

	private final Map<String, String> _values;

	private final String _block;

	private final String _template;

	private final List<SituationValue> _situation;

	private RunEnvironment(Map<String, String> values, String block, String template,
			List<SituationValue> situation) {
		_values = values;
		_block = block;
		_template = template;
		_situation = situation;
	}

	/**
	 * Composes the environment of a run that is a conversation of its own.
	 *
	 * @see #compose(ResKey, String, String, List, Collection, AgentSession)
	 */
	public static RunEnvironment compose(ResKey agentDisplayName, String agentName, String model,
			List<EnvironmentFact> facts) {
		return compose(agentDisplayName, agentName, model, facts, List.of(), null);
	}

	/**
	 * Composes the environment of a run.
	 *
	 * @param agentDisplayName
	 *        What the agent is called in front of a user; may be {@code null}, in which case the
	 *        agent name is used.
	 * @param agentName
	 *        The agent's identifier.
	 * @param model
	 *        The model this run talks to.
	 * @param facts
	 *        Everything the host application stated about this run; only the stable ones are
	 *        rendered here, the others by {@link TurnContext}. May be {@code null}.
	 * @param unreachable
	 *        The names of the capabilities the agent needs and the run cannot reach. The block does
	 *        not state them, the capability notice of the prompt does; they are part of the
	 *        {@link #situation()}.
	 * @param conversation
	 *        The session of the conversation the run belongs to, if later runs can continue it;
	 *        <code>null</code> for a run that is a conversation of its own.
	 */
	public static RunEnvironment compose(ResKey agentDisplayName, String agentName, String model,
			List<EnvironmentFact> facts, Collection<String> unreachable, AgentSession conversation) {
		Person account = currentAccount();
		Locale locale = localeOf(account);
		Resources resources = Resources.getInstance(locale);
		Function<ResKey, String> resolve = key -> key == null ? null : resources.getString(key);

		String user = userName(account);
		String language = language(locale);
		String date = date(account);
		String agent = agentLabel(agentDisplayName, agentName, resolve);
		String modelName = model == null ? "" : model;
		String application = application(resolve);
		String preferences = UserPreferences.of(account);
		String preferencesHeading = resources.getString(I18NConstants.ENVIRONMENT_PREFERENCES_HEADING);
		String memoriesHeading = resources.getString(I18NConstants.ENVIRONMENT_MEMORIES_HEADING);
		Function<MemoryKind, String> kindLabel = kind -> resources.getString(UserMemories.labelKey(kind));
		List<UserMemories.Entry> memories = UserMemories.load(account, conversation);
		int maxMemories = UserMemorySettings.maxLoaded();

		Map<String, String> values = new LinkedHashMap<>();
		values.put(PromptPlaceholders.USER, user);
		values.put(PromptPlaceholders.LANGUAGE, language);
		values.put(PromptPlaceholders.DATE, date);
		values.put(PromptPlaceholders.AGENT, agent);
		values.put(PromptPlaceholders.MODEL, modelName);
		values.put(PromptPlaceholders.APPLICATION, application);
		values.put(PromptPlaceholders.CONTEXT,
			contextSection(facts, resources.getString(I18NConstants.ENVIRONMENT_CONTEXT_HEADING)));
		values.put(PromptPlaceholders.TURN_CONTEXT,
			turnContextSection(facts, conversation != null, EnvironmentSettings.turnContextNote(resources)));
		values.put(PromptPlaceholders.PREFERENCES, preferencesSection(preferences, preferencesHeading));
		values.put(PromptPlaceholders.MEMORIES,
			UserMemories.section(UserMemories.capped(memories, maxMemories), memoriesHeading, kindLabel));

		List<SituationValue> situation = new ArrayList<>();
		situation.add(SituationValue.of(PromptPlaceholders.USER,
			resources.getString(I18NConstants.SITUATION_USER), user));
		situation.add(SituationValue.of(PromptPlaceholders.LANGUAGE,
			resources.getString(I18NConstants.SITUATION_LANGUAGE), language));
		situation.add(SituationValue.of(PromptPlaceholders.DATE,
			resources.getString(I18NConstants.SITUATION_DATE), date));
		situation.add(SituationValue.of(PromptPlaceholders.AGENT,
			resources.getString(I18NConstants.SITUATION_AGENT), agent));
		situation.add(SituationValue.of(PromptPlaceholders.MODEL,
			resources.getString(I18NConstants.SITUATION_MODEL), modelName));
		situation.add(SituationValue.of(PromptPlaceholders.APPLICATION,
			resources.getString(I18NConstants.SITUATION_APPLICATION), application));
		situation.add(SituationValue.capabilities(
			resources.getString(I18NConstants.SITUATION_CAPABILITIES), unreachable));
		situation.addAll(SituationValue.facts(facts));
		situation.add(SituationValue.of(PromptPlaceholders.PREFERENCES, preferencesHeading, preferences));
		situation.add(UserMemories.situation(memories, maxMemories, memoriesHeading, kindLabel));

		return of(EnvironmentSettings.template(resources), values, situation);
	}

	/**
	 * A {@link RunEnvironment} over values that are already resolved.
	 *
	 * <p>
	 * The seam {@link #compose} is built on, and what a test uses: it looks nothing up, so it has no
	 * opinion about which services are running.
	 * </p>
	 */
	public static RunEnvironment of(String template, Map<String, String> values) {
		return of(template, values, List.of());
	}

	/** {@link #of(String, Map)} with the values to compare with those of another run. */
	static RunEnvironment of(String template, Map<String, String> values, List<SituationValue> situation) {
		Map<String, String> all = new LinkedHashMap<>(values);
		String block = EnvironmentTemplate.render(template, all);
		all.put(PromptPlaceholders.ENVIRONMENT, block);
		return new RunEnvironment(Map.copyOf(all), block, template, List.copyOf(situation));
	}

	/** The composed {@code <environment>} block. */
	public String block() {
		return _block;
	}

	/**
	 * The values the system prompt of the run states or could state, to compare them with those the
	 * prompt of the conversation was composed from.
	 */
	List<SituationValue> situation() {
		return _situation;
	}

	/**
	 * The {@link SituationValue#placeholder() placeholders} of the values that a prompt composed from
	 * the given text states.
	 *
	 * @param systemPrompt
	 *        The agent's prompt with everything generated for the run except the environment, as given
	 *        to {@link #apply(String, String)}.
	 */
	Set<String> placeholders(String systemPrompt) {
		Set<String> result = new LinkedHashSet<>();
		result.add(SituationValue.CAPABILITIES);
		for (String name : PromptPlaceholders.NAMES) {
			if (PromptPlaceholders.uses(_template, name) || PromptPlaceholders.uses(systemPrompt, name)) {
				result.add(name);
			}
		}
		return result;
	}

	/**
	 * All that the system prompt says about the situation of the run: the instructions by subject
	 * type, if any, and the environment block.
	 */
	String situationText(String instructions) {
		return append(instructions == null ? "" : instructions, _block);
	}

	/** The value of every placeholder, for tests and for diagnostics. */
	public Map<String, String> values() {
		return _values;
	}

	/**
	 * Fills the placeholders of a system prompt, adds the instructions by subject type and makes sure
	 * the block is in it.
	 *
	 * <p>
	 * A prompt that names {@code {{environment}}} decides where the block goes. A prompt that does
	 * not - which is every prompt shipped today - gets it appended at the end, so an installation
	 * gains the block without editing a single agent.
	 * </p>
	 *
	 * <p>
	 * The instructions are added after the placeholders are filled, because they are data: a
	 * {@code {{user}}} that a user wrote into an attribute stays as it is. They stand after the
	 * contributed texts, which are part of the given prompt, and before the block.
	 * </p>
	 *
	 * @param systemPrompt
	 *        The agent's prompt with the contributed texts, possibly {@code null}.
	 * @param instructions
	 *        The instructions by subject type, as {@link SubjectTypes.Knowledge#instructions()}
	 *        gives them; possibly {@code null} or empty.
	 * @return The prompt the run sends.
	 */
	public String apply(String systemPrompt, String instructions) {
		String base = systemPrompt == null ? "" : systemPrompt;
		String filled = append(PromptPlaceholders.fill(base, _values), instructions);
		if (PromptPlaceholders.uses(base, PromptPlaceholders.ENVIRONMENT)) {
			return filled;
		}
		return append(filled, _block);
	}

	/** The text with the part after it, separated by a blank line; the text alone for no part. */
	private static String append(String text, String part) {
		if (part == null || part.isEmpty()) {
			return text;
		}
		String trimmed = text.stripTrailing();
		return trimmed.isEmpty() ? part : trimmed + "\n\n" + part;
	}

	/**
	 * The {@code {{context}}} section: the heading and the stable facts, or nothing when the host
	 * stated none.
	 *
	 * <p>
	 * Each fact is one line. Its name and its value go through {@link TurnContext#flatten(String)},
	 * the code of the per-turn block: a value is data that a user can write, for example the label
	 * of an object, and a line break or a block tag in it must not add a statement to a block that
	 * the model is told is authoritative.
	 * </p>
	 */
	static String contextSection(List<EnvironmentFact> facts, String heading) {
		if (facts == null || facts.isEmpty()) {
			return "";
		}
		List<String> lines = new ArrayList<>();
		for (EnvironmentFact fact : facts) {
			if (!fact.stable()) {
				// Rendered by TurnContext, into the turn itself: a fact that changes with the next
				// click would break the prompt cache on every turn it changes.
				continue;
			}
			lines.add("- " + TurnContext.flatten(fact.name()) + ": "
				+ TurnContext.flatten(fact.value()));
		}
		if (lines.isEmpty()) {
			return "";
		}
		return heading + "\n" + String.join("\n", lines);
	}

	/**
	 * The {@code {{turn_context}}} section: what a {@code <turn-context>} block is, or nothing at all
	 * for a run whose conversation cannot get one.
	 *
	 * <p>
	 * A conversation gets a block when the host states a fact per turn, and when a value the prompt
	 * states has changed since the prompt was composed. The second can happen to every conversation
	 * that later runs continue, and the prompt is fixed by then, so it explains the block from the
	 * start. A run that is a conversation of its own, such as one a script starts, is told about the
	 * block only if it sends one.
	 * </p>
	 *
	 * @param continuable
	 *        Whether later runs can continue the conversation.
	 */
	static String turnContextSection(List<EnvironmentFact> facts, boolean continuable, String note) {
		if (note == null || note.isBlank()) {
			return "";
		}
		boolean perTurn = facts != null && facts.stream().anyMatch(fact -> !fact.stable());
		return continuable || perTurn ? note : "";
	}

	/** The {@code {{preferences}}} section, or nothing when there is no text to send. */
	static String preferencesSection(String text, String heading) {
		if (text == null || text.isBlank()) {
			return "";
		}
		return heading + "\n" + text;
	}

	private static String agentLabel(ResKey displayName, String agentName,
			Function<ResKey, String> resolve) {
		String label = resolve.apply(displayName);
		if (label != null && !label.isBlank()) {
			return label;
		}
		return agentName == null ? "" : agentName;
	}

	private static String application(Function<ResKey, String> resolve) {
		String configured = resolve.apply(EnvironmentSettings.applicationName());
		if (configured != null && !configured.isBlank()) {
			return configured;
		}
		try {
			String name = Version.getApplicationName();
			return name == null ? "" : name;
		} catch (RuntimeException ex) {
			Logger.debug("No application name available for the environment block.", ex,
				RunEnvironment.class);
			return "";
		}
	}

	private static String userName(Person account) {
		if (account == null) {
			return "";
		}
		try {
			String full = account.getFullName();
			if (full != null && !full.isBlank()) {
				return full;
			}
			return account.getName();
		} catch (RuntimeException ex) {
			Logger.debug("Failed to read the acting account's name.", ex, RunEnvironment.class);
			return "";
		}
	}

	/**
	 * The language the answer is expected in, named in that language and tagged, so a model that
	 * does not recognise the name still recognises the tag.
	 */
	private static String language(Locale locale) {
		String name = locale.getDisplayLanguage(locale);
		String tag = locale.toLanguageTag();
		if (name == null || name.isBlank()) {
			return tag;
		}
		return name + " (" + tag + ")";
	}

	/** Today in the account's own time zone - the day it is where the user is, not on the server. */
	private static String date(Person account) {
		ZoneId zone = zoneOf(account);
		return DAY.format(ZonedDateTime.now(zone)) + " (" + zone.getId() + ")";
	}

	/** The acting account's own time zone, the system's when it states none. */
	static ZoneId zoneOf(Person account) {
		if (account != null) {
			try {
				TimeZone zone = account.getTimeZone();
				if (zone != null) {
					return zone.toZoneId();
				}
			} catch (RuntimeException ex) {
				Logger.debug("Failed to read the acting account's time zone.", ex, RunEnvironment.class);
			}
		}
		return ZoneId.systemDefault();
	}

	/**
	 * The UI language of the account the current run acts for - the language the environment block
	 * states, for a tool that hands the model text from the application's resources.
	 */
	public static Locale runLocale() {
		return localeOf(currentAccount());
	}

	/**
	 * The time zone of the account the current run acts for - the zone the environment block states
	 * the date in, for a tool that writes a date for that account.
	 */
	public static ZoneId runZone() {
		return zoneOf(currentAccount());
	}

	/** The acting account's UI language, the session's or English when it states none. */
	public static Locale localeOf(Person account) {
		if (account != null) {
			try {
				Locale locale = account.getLocale();
				if (locale != null) {
					return locale;
				}
			} catch (RuntimeException ex) {
				Logger.debug("Failed to read the acting account's locale.", ex, RunEnvironment.class);
			}
		}
		TLContext context = TLContext.getContext();
		Locale sessionLocale = context == null ? null : context.getCurrentLocale();
		return sessionLocale != null ? sessionLocale : Locale.ENGLISH;
	}

	/** The account this run acts for, or <code>null</code> outside a session. */
	static Person currentAccount() {
		TLContext context = TLContext.getContext();
		return context == null ? null : context.getPerson();
	}
}
