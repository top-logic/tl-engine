/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.HistoryDigest;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.Resources;

/**
 * What the host states about <em>this</em> turn - the facts that change while the conversation
 * runs.
 *
 * <p>
 * The counterpart of {@link RunEnvironment}, split from it by one question: does the value hold for
 * the whole conversation? A fact the host marked {@link EnvironmentFact#stable() stable} does, and
 * goes into the {@code <environment>} block of the system prompt. Everything else - which object is
 * open, which row is selected, which section the user is reading - changes with the next click, and
 * a system prompt that changes with it would miss the providers' prompt caches on every turn of the
 * conversation. Those facts travel here instead: in the turn itself, beside the user's text.
 * </p>
 *
 * <h2>What it looks like</h2>
 *
 * <pre>
 * &lt;turn-context&gt;
 * Turn: 3
 * Time: 14:32 (Europe/Berlin)
 * Open invoice: RE-2026-0042
 * &lt;/turn-context&gt;
 * </pre>
 *
 * <p>
 * The block is a content block of the user message, ahead of the user's own text, which stays
 * exactly what the user wrote - in the bubble, in the log and in the request. Every provider this
 * product speaks to renders a message's content parts as separate blocks, so the two arrive apart;
 * the {@code <turn-context>} tags are there because nothing guarantees a <em>visible</em> separator
 * between them once the model reads them. Self-delimiting text needs no {@code [user]} marker on the
 * other half, which is what lets the user's text stay untouched.
 * </p>
 *
 * <h2>Turn number and time of day</h2>
 *
 * <p>
 * Added by the framework, because both change per turn by nature and neither can therefore sit in
 * the environment block: the date there is stated at day granularity for exactly that reason.
 * </p>
 *
 * <h2>Values that changed since the prompt was composed</h2>
 *
 * <p>
 * The system prompt of a conversation is composed once, see {@link ConversationPrompt}. When the
 * date, the model, a stable fact or another value it states is a different one in a later run, the
 * block states the value as it is now, and from then on in every turn of the conversation - also when
 * it is the original value again, because the earlier turns state another one.
 * </p>
 *
 * <h2>When there is no block</h2>
 *
 * <p>
 * A turn has a block only if the host declared a per-turn fact or a value has changed. Turn number
 * and time of day are added <em>to</em> a block, they do not create one.
 * </p>
 *
 * @see EnvironmentFact#stable()
 * @see RunEnvironment
 */
public final class TurnContext {

	/**
	 * What the system prompt says about this block, in English.
	 *
	 * <p>
	 * The shipped wording is the resource {@link EnvironmentSettings#TURN_CONTEXT_RESOURCE}, for the
	 * reason the template itself is a resource; this constant is the fallback, and a test pins the
	 * two together. It is rendered as the {@code {{turn_context}}} section of the environment block,
	 * see {@link RunEnvironment}.
	 * </p>
	 *
	 * <p>
	 * It says one thing the block itself cannot: which statement holds. The blocks of the earlier
	 * turns stay in the history and the environment block stays as it was composed, so a model reading
	 * the conversation sees the selection, the date or the model as it was three turns ago beside what
	 * it is now.
	 * </p>
	 */
	public static final String NOTE = "Live state: a user message can carry a <turn-context> block"
		+ " ahead of the user's own text, naming what this application states about that moment -"
		+ " such as the object the user has selected, or a value of this environment block that has"
		+ " changed since the conversation began. The newest block is what is true now: it takes"
		+ " precedence over this environment block and over every earlier block, which describes a"
		+ " moment that has passed.";

	/** Opens the block. */
	public static final String OPEN_TAG = "<turn-context>";

	/** Closes the block. */
	public static final String CLOSE_TAG = "</turn-context>";

	private static final String DIGEST_SEED = "tl-ai/turn-context/v1";

	/** Hours and minutes; the date is in the environment block, at day granularity. */
	private static final DateTimeFormatter TIME_OF_DAY = DateTimeFormatter.ofPattern("HH:mm");

	/** Every line terminator, {@code \r\n} as one. */
	private static final Pattern LINE_BREAK = Pattern.compile("\\R");

	/**
	 * The start of a tag of this block or of the environment block, wherever a value tries to write
	 * one.
	 *
	 * <p>
	 * The start only, in any case, with the optional slash and the inner white space, the form
	 * {@link com.top_logic.ai.tool.api.UntrustedEnvelope} matches: a model that reads loosely also
	 * reads {@code </ environment>}, {@code <environment source='x'>} or {@code <environment/>} as a
	 * tag of the block. The word boundary keeps a longer name such as {@code <environmental>} as it
	 * is.
	 * </p>
	 */
	private static final Pattern BLOCK_TAG_IN_VALUE =
		Pattern.compile("<\\s*/?\\s*(?:turn-context|environment)\\b", Pattern.CASE_INSENSITIVE);

	private TurnContext() {
		// Static utility.
	}

	/**
	 * Composes the block of a run whose prompt was composed for it, so that no value has changed.
	 *
	 * @see #compose(List, List, int)
	 */
	public static String compose(List<EnvironmentFact> facts, int turnNumber) {
		return compose(facts, List.of(), turnNumber);
	}

	/**
	 * Composes the block one turn sends, in the language and time zone of the acting account.
	 *
	 * @param facts
	 *        Everything the host stated about this run; only the ones that are not
	 *        {@link EnvironmentFact#stable() stable} are rendered here. May be {@code null}.
	 * @param changed
	 *        The values that changed since the prompt of the conversation was composed, see
	 *        {@link ConversationPrompt#toState(List)}.
	 * @param turnNumber
	 *        The 1-based turn of the conversation this run answers, or {@code 0} when the entry
	 *        point counts no turns (a headless or a scheduled run), in which case the line is
	 *        omitted.
	 * @return The block, or the empty string when there is neither a per-turn fact nor a changed
	 *         value.
	 */
	static String compose(List<EnvironmentFact> facts, List<SituationValue> changed, int turnNumber) {
		if (perTurn(facts).isEmpty() && changed.isEmpty()) {
			// Cheap exit before anything is looked up.
			return "";
		}
		Person account = RunEnvironment.currentAccount();
		Locale locale = RunEnvironment.localeOf(account);
		Resources resources = Resources.getInstance(locale);
		return render(facts, changed, turnNumber,
			resources.getString(I18NConstants.TURN_CONTEXT_TURN),
			resources.getString(I18NConstants.TURN_CONTEXT_TIME),
			timeOfDay(RunEnvironment.zoneOf(account)),
			resources.getString(I18NConstants.SITUATION_NONE));
	}

	/**
	 * The seam {@link #compose} is built on, and what a test uses: it looks nothing up, so it has no
	 * opinion about which services are running.
	 *
	 * @param turnLabel
	 *        What to call the turn number in front of the model.
	 * @param timeLabel
	 *        What to call the time of day in front of the model.
	 * @param time
	 *        The time of day, already formatted with its zone.
	 * @param none
	 *        What to state for a changed value that is empty now.
	 */
	static String render(List<EnvironmentFact> facts, List<SituationValue> changed, int turnNumber,
			String turnLabel, String timeLabel, String time, String none) {
		List<EnvironmentFact> perTurn = perTurn(facts);
		if (perTurn.isEmpty() && changed.isEmpty()) {
			return "";
		}
		StringBuilder block = new StringBuilder();
		block.append(OPEN_TAG).append('\n');
		if (turnNumber > 0) {
			block.append(line(turnLabel, String.valueOf(turnNumber)));
		}
		if (time != null && !time.isBlank()) {
			block.append(line(timeLabel, time));
		}
		for (SituationValue value : changed) {
			value.appendTo(block, none);
		}
		for (EnvironmentFact fact : perTurn) {
			block.append(line(fact.name(), fact.value()));
		}
		block.append(CLOSE_TAG);
		return block.toString();
	}

	/**
	 * Makes sure the given history carries the block exactly once.
	 *
	 * <p>
	 * The block is prepended to the newest {@link UserMessage} rather than inserted as a message of
	 * its own, because a lone message between an assistant's tool calls and their results is
	 * rejected by the provider APIs. Only when the history holds no user message at all - which a
	 * truncating compaction can bring about - is the block appended as a message, at the very end,
	 * where no such pair can be broken.
	 * </p>
	 *
	 * <p>
	 * The one rule of where the block goes, for the running agent as well as for a conversation
	 * rebuilt from its log.
	 * </p>
	 *
	 * @param history
	 *        The messages the next request carries; changed in place.
	 * @param block
	 *        The block of the turn; <code>null</code> or blank for a turn without one.
	 * @return Whether the history was changed.
	 */
	public static boolean place(List<Message> history, String block) {
		if (block == null || block.isBlank()) {
			return false;
		}
		int newestUser = -1;
		for (int i = history.size() - 1; i >= 0; i--) {
			if (!(history.get(i) instanceof UserMessage user)) {
				continue;
			}
			if (carries(user, block)) {
				// Already there - the ordinary case from the second iteration of a turn onwards.
				return false;
			}
			if (newestUser < 0) {
				newestUser = i;
			}
		}
		if (newestUser < 0) {
			history.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
				List.of(new TextContent(block)), UserMessage.Origin.FRAMEWORK));
			return true;
		}
		UserMessage target = (UserMessage) history.get(newestUser);
		List<ContentPart> content = new ArrayList<>(target.content().size() + 1);
		content.add(new TextContent(block));
		content.addAll(target.content());
		history.set(newestUser, new UserMessage(target.id(), target.timestamp(), content, target.origin()));
		return true;
	}

	/**
	 * Digests of the blocks in the given history.
	 *
	 * @see #remove(List, Set)
	 */
	static Set<String> digests(List<Message> history) {
		Set<String> result = new LinkedHashSet<>();
		for (Message message : history) {
			String block = blockOf(message);
			if (block != null) {
				result.add(digest(block));
			}
		}
		return result;
	}

	/**
	 * Removes blocks from the given history.
	 *
	 * @param history
	 *        The messages the next request carries; changed in place.
	 * @param digests
	 *        The {@link #digests(List) digests} of the blocks to remove.
	 * @return Whether the history was changed.
	 */
	public static boolean remove(List<Message> history, Set<String> digests) {
		if (digests.isEmpty()) {
			return false;
		}
		boolean changed = false;
		for (int i = history.size() - 1; i >= 0; i--) {
			String block = blockOf(history.get(i));
			if (block == null || !digests.contains(digest(block))) {
				continue;
			}
			UserMessage user = (UserMessage) history.get(i);
			if (user.content().size() == 1) {
				history.remove(i);
			} else {
				history.set(i, new UserMessage(user.id(), user.timestamp(),
					user.content().subList(1, user.content().size()), user.origin()));
			}
			changed = true;
		}
		return changed;
	}

	/**
	 * The block that {@link #place} put into the given message; <code>null</code> for a message without
	 * one. A text of the user that looks like a block is none.
	 */
	private static String blockOf(Message message) {
		if (!(message instanceof UserMessage user) || user.content().isEmpty()) {
			return null;
		}
		if (user.content().size() == 1 && user.origin() != UserMessage.Origin.FRAMEWORK) {
			return null;
		}
		return user.content().get(0) instanceof TextContent text && text.text().startsWith(OPEN_TAG + "\n")
			&& text.text().endsWith("\n" + CLOSE_TAG) ? text.text() : null;
	}

	private static String digest(String block) {
		HistoryDigest digest = HistoryDigest.recorded(DIGEST_SEED);
		digest.field(block);
		return digest.value();
	}

	/** Whether the given message already carries the block as one of its content parts. */
	private static boolean carries(UserMessage message, String block) {
		for (ContentPart part : message.content()) {
			if (part instanceof TextContent text && block.equals(text.text())) {
				return true;
			}
		}
		return false;
	}

	/** The facts of this block: the ones whose value does not hold for the whole conversation. */
	private static List<EnvironmentFact> perTurn(List<EnvironmentFact> facts) {
		if (facts == null || facts.isEmpty()) {
			return List.of();
		}
		List<EnvironmentFact> perTurn = new ArrayList<>(facts.size());
		for (EnvironmentFact fact : facts) {
			if (!fact.stable()) {
				perTurn.add(fact);
			}
		}
		return perTurn;
	}

	/**
	 * One {@code Label: value} line, with the label and the value {@link #flatten(String)
	 * flattened}.
	 */
	static String line(String label, String value) {
		return flatten(label) + ": " + flatten(value) + "\n";
	}

	/**
	 * The text as one line that cannot open or close a block.
	 *
	 * <p>
	 * Every name and value of a fact goes through here, in this block and in the
	 * {@code <environment>} block of {@link RunEnvironment}, and so does every memory that
	 * {@link UserMemories} writes into the environment block. Both blocks are read line by line, and
	 * the system prompt tells the model that the environment block is authoritative. A line break in
	 * a value would let the next line read as a fact of its own, and a tag of either block would end
	 * the block early and let everything after it read as something else: the user's words after
	 * this block, the instructions of the agent after the environment block. Each line terminator
	 * therefore becomes a space, and the leading {@code <} of a tag is escaped rather than the phrase
	 * deleted, the way {@link com.top_logic.ai.tool.api.UntrustedEnvelope} does it: the text stays
	 * readable and structurally inert.
	 * </p>
	 *
	 * <p>
	 * One method for both blocks, so that a rule added for one of them protects the other too.
	 * </p>
	 */
	static String flatten(String text) {
		if (text == null || text.isEmpty()) {
			return "";
		}
		return escapeBlockTags(LINE_BREAK.matcher(text).replaceAll(" "));
	}

	/**
	 * The text with the start of each tag of this block and of the environment block made harmless,
	 * its lines kept.
	 *
	 * <p>
	 * The half of {@link #flatten(String)} for a text that has more than one line and must neither
	 * open nor close a block either: the instructions by subject type, which stand in the system
	 * prompt in front of the environment block.
	 * </p>
	 */
	static String escapeBlockTags(String text) {
		if (text == null || text.isEmpty()) {
			return "";
		}
		Matcher matcher = BLOCK_TAG_IN_VALUE.matcher(text);
		if (!matcher.find()) {
			return text;
		}
		StringBuilder out = new StringBuilder(text.length() + 8);
		int copied = 0;
		do {
			out.append(text, copied, matcher.start());
			// Keep the matched text verbatim apart from its opening angle bracket.
			out.append("&lt;").append(text, matcher.start() + 1, matcher.end());
			copied = matcher.end();
		} while (matcher.find());
		out.append(text, copied, text.length());
		return out.toString();
	}

	/** The time it is where the user is, not on the server, with the zone it is stated in. */
	private static String timeOfDay(ZoneId zone) {
		return TIME_OF_DAY.format(ZonedDateTime.now(zone)) + " (" + zone.getId() + ")";
	}
}
