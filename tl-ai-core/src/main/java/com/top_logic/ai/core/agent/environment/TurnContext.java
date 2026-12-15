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
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.ai.core.message.ContentPart;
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
 * <h2>When there is no block</h2>
 *
 * <p>
 * Only when the host declared at least one per-turn fact. Turn number and time of day are added
 * <em>to</em> a block, they do not create one: an installation that states nothing per turn keeps
 * the turns it has today, with no tokens and no wording it never asked for.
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
	 * and only for a run that actually gets a block - an installation that states nothing per turn
	 * is told nothing about a block it never sends.
	 * </p>
	 *
	 * <p>
	 * It says one thing the block itself cannot: which of several blocks is the current one. The
	 * blocks of the earlier turns stay in the history - that is what keeps them out of the prompt
	 * cache's way - so a model reading the conversation sees the selection as it was three turns ago
	 * beside the selection as it is now.
	 * </p>
	 */
	public static final String NOTE = "Live state: each user message carries a <turn-context> block"
		+ " ahead of the user's own text, naming what this application states about that moment -"
		+ " among it the object the user has selected. The newest block is what is true now; an"
		+ " earlier one describes a moment that has passed.";

	/** Opens the block. */
	public static final String OPEN_TAG = "<turn-context>";

	/** Closes the block. */
	public static final String CLOSE_TAG = "</turn-context>";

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
	 * Composes the block one turn sends, in the language and time zone of the acting account.
	 *
	 * @param facts
	 *        Everything the host stated about this run; only the ones that are not
	 *        {@link EnvironmentFact#stable() stable} are rendered here. May be {@code null}.
	 * @param turnNumber
	 *        The 1-based turn of the conversation this run answers, or {@code 0} when the entry
	 *        point counts no turns (a headless or a scheduled run), in which case the line is
	 *        omitted.
	 * @return The block, or the empty string when the host stated no per-turn fact.
	 */
	public static String compose(List<EnvironmentFact> facts, int turnNumber) {
		if (perTurn(facts).isEmpty()) {
			// Cheap exit before anything is looked up: this is the case in every installation that
			// states nothing per turn, which is every one of them until a host writes a <fact>.
			return "";
		}
		Person account = RunEnvironment.currentAccount();
		Locale locale = RunEnvironment.localeOf(account);
		Resources resources = Resources.getInstance(locale);
		return render(facts, turnNumber,
			resources.getString(I18NConstants.TURN_CONTEXT_TURN),
			resources.getString(I18NConstants.TURN_CONTEXT_TIME),
			timeOfDay(RunEnvironment.zoneOf(account)));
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
	 */
	static String render(List<EnvironmentFact> facts, int turnNumber, String turnLabel,
			String timeLabel, String time) {
		List<EnvironmentFact> perTurn = perTurn(facts);
		if (perTurn.isEmpty()) {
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
	private static String line(String label, String value) {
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
