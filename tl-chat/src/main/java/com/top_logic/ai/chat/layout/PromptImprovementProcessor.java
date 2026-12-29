/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import com.top_logic.ai.chat.layout.PromptImprovements.PromptImprovementState;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.ai.core.execution.UsageLedger.Purpose;
import com.top_logic.ai.core.execution.UsageScope;
import com.top_logic.ai.core.security.ToolSecurityException;
import com.top_logic.util.Resources;

/**
 * Runs prompt improvement independently from the main chat conversation.
 *
 * <p>
 * An improvement is a call to a model and takes seconds. {@link #start} therefore checks the request
 * and hands the run to a chat worker ({@link ChatRunExecutor}) at once; the result reaches the caller
 * when the run is done. The caller - a command of the window - is answered without waiting, so the
 * window's other commands are not held up behind the model.
 * </p>
 */
public final class PromptImprovementProcessor {

	/** Maximum accepted draft length in UTF-16 characters. */
	public static final int MAX_DRAFT_LENGTH = 20_000;

	/** The prompt was improved successfully. */
	public static final String STATUS_COMPLETED = "completed";

	/** The prompt-improvement request was cancelled. */
	public static final String STATUS_CANCELLED = "cancelled";

	/** A newer prompt-improvement request replaced this request. */
	public static final String STATUS_STALE = "stale";

	/**
	 * The acting account may not use what the improver runs with - the model or an MCP server;
	 * {@link Result#reason()} says why, in the user's language.
	 */
	public static final String STATUS_FORBIDDEN = "forbidden";

	/** The improvement failed; the draft stays as it is. */
	public static final String STATUS_ERROR = "error";

	/**
	 * Longest draft still considered "very short", below which a rewrite may not balloon.
	 */
	private static final int SHORT_DRAFT_CHARS = 40;

	/** How much longer than a very short draft its rewrite may be. */
	private static final int MAX_SHORT_GROWTH = 3;

	/**
	 * Length a rewrite of a very short draft may always reach, whatever the ratio says.
	 *
	 * <p>
	 * Three words turned into one clear sentence is the point of the feature and can easily be five
	 * times as long; the ratio alone would refuse it. What the ratio is there to catch is an essay,
	 * and an essay is longer than this either way.
	 * </p>
	 */
	private static final int SHORT_REWRITE_CEILING = 120;

	/**
	 * How many words a draft needs before the whole {@link #SHORT_REWRITE_CEILING} is granted.
	 *
	 * <p>
	 * The ceiling exists so a handful of words may become one clear sentence. A single word cannot
	 * be clarified, only replaced: there is nothing in it to make precise, so anything the improver
	 * adds it invented. The allowance therefore grows with the draft - a word at a time - and only a
	 * draft of this many words gets the full ceiling.
	 * </p>
	 */
	private static final int WORDS_FOR_FULL_CEILING = 4;

	/**
	 * How many words a draft needs before a faithful rewrite may outgrow its share of the ceiling.
	 *
	 * <p>
	 * One word names a subject and asks nothing, so there is no instruction in it that a rewrite
	 * could be faithful to: "everything the draft said survives" is true of any sentence built
	 * around that word, which is exactly how {@code "Belege"} became "evaluate the receipts and
	 * summarize the results". From two words on the draft says something, and a rewrite can be held
	 * to it.
	 * </p>
	 */
	private static final int MIN_WORDS_TO_CLARIFY = 2;

	/**
	 * How much of a word has to reappear for it to count as still being there.
	 *
	 * <p>
	 * A word is matched by stem, not literally: German inflects and splits, so {@code "auswerten"}
	 * comes back as "Werte ... aus" with nothing of it left whole. Either form may be the longer
	 * one, so containment is tested both ways - with this floor on the shorter side, so that a
	 * particle cannot vouch for a word it has nothing to do with.
	 * </p>
	 */
	private static final int STEM_CHARS = 4;

	/** A sentence end followed by more text. */
	private static final Pattern SENTENCE_BREAK = Pattern.compile("[.!?]\\s");

	/** Runs of anything that is not part of a word. */
	private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

	/** Shortest token still carrying meaning of its own; below this a word is grammar. */
	private static final int CONTENT_WORD_CHARS = 3;

	/**
	 * Longest a faithful rewrite of a very short draft may be.
	 *
	 * <p>
	 * Tighter than {@link #SHORT_REWRITE_CEILING}, which is the bound for drafts that already say a
	 * lot. A clarification of two or three words is one short sentence; past this the rewrite is
	 * carrying requirements the draft never gave, however carefully it repeats the words it was
	 * given - {@code "offene rechnungen"} came back with a supplier column and an overdue filter,
	 * with both of its own words intact, in a single sentence of 119 characters.
	 * </p>
	 */
	private static final int FAITHFUL_REWRITE_CEILING = 90;

	/**
	 * Phrases that only occur when the reply is about the prompt instead of being one.
	 *
	 * <p>
	 * English and German, lower case, matched anywhere. A genuine prompt can of course contain
	 * "your" or "ich" - what it does not contain is these pairings, which belong to an assistant
	 * addressing its user.
	 * </p>
	 */
	private static final String[] META_PHRASES = {
		"your message", "your prompt", "your draft", "your request",
		"could you", "can you provide", "please provide", "please specify", "please share",
		"i can help", "i'd be happy", "i would be happy", "it looks like", "it seems like",
		"here is the", "here's the", "improved prompt", "improved version",
		"deine nachricht", "deine anfrage", "dein prompt", "ihre nachricht", "ihre anfrage",
		"ihr prompt", "bitte gib an", "bitte geben sie an", "bitte teile mit",
		"kannst du mir", "k\u00f6nnen sie mir", "ich kann dir", "ich kann ihnen",
		"verbesserter prompt", "hier ist der",
	};

	/** Runs the agent that revises a draft. */
	private static final InfrastructureAgent.Invocation IMPROVER =
		InfrastructureAgent.bookedOn(new UsageScope(Purpose.DRAFT, null));

	private PromptImprovementProcessor() {
		// Static utility.
	}

	/**
	 * Improves the given draft with the agent of the composer.
	 *
	 * <p>
	 * The run is one of an {@link InfrastructureAgent}: it cannot append to the chat transcript or
	 * memory, emit chat SSE events, register a main processing state, or create an agent execution.
	 * </p>
	 *
	 * @throws PromptImprovementException
	 *         If the request or the administrator configuration is invalid.
	 */
	public static Result improve(PromptImprovements improvements, String requestId, String draft) {
		return improve(improvements, requestId, draft, InfrastructureAgent::exists,
			IMPROVER);
	}

	static Result improve(PromptImprovements improvements, String requestId, String draft,
			Predicate<String> agentExists, InfrastructureAgent.Invocation invocation) {
		return run(improvements, prepare(improvements, requestId, draft, agentExists), invocation);
	}

	/**
	 * Starts improving the given draft with the agent of the composer, on a chat worker,
	 * and returns at once; what {@link #improve(PromptImprovements, String, String)} answers is
	 * handed to {@code done} when the run is over.
	 *
	 * <p>
	 * The run executes in a sub-session derived from the given one - the window's - so it acts with
	 * the rights and in the language of the account that asked, while the window goes on serving its
	 * own requests. A run that fails hands {@code done} a result of
	 * {@link #STATUS_FORBIDDEN} (with the reason) or {@link #STATUS_ERROR}; {@code done} is called
	 * exactly once for every improvement that was started.
	 * </p>
	 *
	 * @throws PromptImprovementException
	 *         If the request or the administrator configuration is invalid, or there is no room for
	 *         the run right now ({@link Failure#NO_ROOM}); nothing is started then.
	 */
	public static void start(PromptImprovements improvements, String requestId, String draft,
			TLSubSessionContext subSession, Consumer<Result> done) {
		start(improvements, requestId, draft, subSession, done, InfrastructureAgent::exists,
			IMPROVER);
	}

	static void start(PromptImprovements improvements, String requestId, String draft, TLSubSessionContext subSession,
			Consumer<Result> done, Predicate<String> agentExists, InfrastructureAgent.Invocation invocation) {
		Prepared prepared = prepare(improvements, requestId, draft, agentExists);
		try {
			ChatRunExecutor.submit(() -> done.accept(runInContext(improvements, prepared, subSession, invocation)));
		} catch (ChatRunExecutor.NoRoom ex) {
			improvements.clearState(prepared.state());
			throw new PromptImprovementException(Failure.NO_ROOM, ex.getMessage());
		}
	}

	/** Runs a started improvement in a sub-session derived from the window's; never throws. */
	private static Result runInContext(PromptImprovements improvements, Prepared prepared,
			TLSubSessionContext subSession, InfrastructureAgent.Invocation invocation) {
		String requestId = prepared.state().getRequestId();
		try {
			return ThreadContextManager.inDerivedContext(subSession, () -> {
				try {
					return run(improvements, prepared, invocation);
				} catch (ToolSecurityException ex) {
					// A refusal, not a failure: it gets a reason the user reads and no ERROR line.
					// The improver itself is exempt from the agent allowlist (InfrastructureAgent), so
					// reaching this means the model or an MCP server was refused, which is a decision
					// an administrator made.
					Logger.info("Prompt improvement refused: " + ex.getMessage(), PromptImprovementProcessor.class);
					return new Result(requestId, "", STATUS_FORBIDDEN, ex.reason() == null
						? ex.getMessage() : Resources.getInstance().getString(ex.reason()));
				}
			});
		} catch (Throwable ex) {
			Logger.error("Prompt improvement failed: " + ex.getMessage(), ex, PromptImprovementProcessor.class);
			return new Result(requestId, "", STATUS_ERROR);
		}
	}

	/** A checked request whose state is registered as the composer's improvement, ready to run. */
	private record Prepared(PromptImprovementState state, String agentName, String draft) {
		// Pure data.
	}

	/**
	 * Checks the request and registers it as the composer's improvement in progress, cancelling the
	 * one before.
	 */
	private static Prepared prepare(PromptImprovements improvements, String requestId, String draft,
			Predicate<String> agentExists) {
		String normalizedRequestId = requireRequestId(requestId);
		String normalizedDraft = requireDraft(draft);
		String agentName = configuredAgent(improvements);
		if (!agentExists.test(agentName)) {
			throw new PromptImprovementException(Failure.MISSING_AGENT,
				"Configured prompt-improver agent '" + agentName + "' does not exist.");
		}

		CancellationToken cancellationToken = new CancellationToken();
		PromptImprovementState state =
			new PromptImprovementState(normalizedRequestId, cancellationToken);
		PromptImprovementState previous = improvements.replaceState(state);
		if (previous != null) {
			previous.getCancellationToken().cancel();
		}
		return new Prepared(state, agentName, normalizedDraft);
	}

	private static Result run(PromptImprovements improvements, Prepared prepared, InfrastructureAgent.Invocation invocation) {
		PromptImprovementState state = prepared.state();
		String normalizedRequestId = state.getRequestId();
		String agentName = prepared.agentName();
		String normalizedDraft = prepared.draft();
		CancellationToken cancellationToken = state.getCancellationToken();
		try {
			String improved = invocation.run(agentName, normalizedDraft, cancellationToken);
			if (improvements.getState() != state) {
				return new Result(normalizedRequestId, "", STATUS_STALE);
			}
			if (cancellationToken.isCancelled()) {
				return new Result(normalizedRequestId, "", STATUS_CANCELLED);
			}
			if (improved == null || improved.isBlank()) {
				throw new IllegalStateException(
					"Prompt-improver agent '" + agentName + "' returned no improved prompt.");
			}
			String cleaned = AnswerWrapper.strip(improved);
			if (cleaned.isEmpty()) {
				throw new IllegalStateException(
					"Prompt-improver agent '" + agentName + "' returned only a wrapper.");
			}
			return new Result(normalizedRequestId, keepOrFallBack(normalizedDraft, cleaned),
				STATUS_COMPLETED);
		} catch (CancellationException ex) {
			return cancelledOrStale(improvements, state);
		} catch (RuntimeException ex) {
			if (cancellationToken.isCancelled()) {
				return cancelledOrStale(improvements, state);
			}
			throw ex;
		} finally {
			improvements.clearState(state);
		}
	}

	/**
	 * Returns the rewrite, or the draft when the rewrite is not one.
	 *
	 * <p>
	 * A prompt improver has exactly one failure mode that matters: instead of rewriting the draft it
	 * starts talking to the user - asking what they meant, explaining what it would need, offering
	 * to help. Pasting that into the input box replaces the user's question with a machine's request
	 * for clarification, which is worse than doing nothing. Three shapes are refused, and refusing
	 * means handing back the draft unchanged so the UI can say "no changes":
	 * </p>
	 *
	 * <ul>
	 * <li>a reply that addresses the user - a first- or second-person meta phrase such as "your
	 * prompt", "could you", "I can";</li>
	 * <li>a question the draft did not ask, which is what a request for clarification looks like;</li>
	 * <li>a reply several times longer than a very short draft, which is an essay grown from three
	 * words rather than a rewrite of them - and the shorter the draft, the less room its rewrite
	 * gets, because a one-word draft has nothing in it to clarify.</li>
	 * </ul>
	 *
	 * <p>
	 * The checks are deliberately blunt. A false refusal costs the user nothing - they keep the
	 * text they wrote - while a false acceptance costs them their prompt.
	 * </p>
	 */
	static String keepOrFallBack(String draft, String improved) {
		if (improved.equalsIgnoreCase(draft)) {
			return draft;
		}
		String lower = improved.toLowerCase(Locale.ROOT);
		for (String phrase : META_PHRASES) {
			if (lower.contains(phrase)) {
				return draft;
			}
		}
		if (improved.indexOf('?') >= 0 && draft.indexOf('?') < 0) {
			return draft;
		}
		if (draft.length() <= SHORT_DRAFT_CHARS
			&& improved.length() > Math.max(draft.length() * MAX_SHORT_GROWTH, shortRewriteCeiling(draft))
			&& !saysTheSameThing(draft, improved)) {
			return draft;
		}
		return improved;
	}

	/**
	 * Whether the rewrite is one sentence in which everything the draft said is still there.
	 *
	 * <p>
	 * The per-word allowance is what keeps a single word from becoming an instruction, but it also
	 * suppressed {@code "belege auswerten"} - a real request, whose rewrite "Werte die vorhandenen
	 * Belege aus und fasse die Ergebnisse zusammen." the first review recorded as good. Two words
	 * buying a 60-character ceiling is an accident of counting words, not a judgement about the
	 * rewrite. So a rewrite that keeps every content word of the draft and says it in a single
	 * sentence is let through on its own terms, no matter how many words the draft had - bounded
	 * only by {@link #FAITHFUL_REWRITE_CEILING}, which is what separates a clarifying sentence from
	 * a briefing.
	 * </p>
	 */
	private static boolean saysTheSameThing(String draft, String improved) {
		if (wordCount(draft) < MIN_WORDS_TO_CLARIFY) {
			return false;
		}
		if (improved.length() > FAITHFUL_REWRITE_CEILING) {
			return false;
		}
		if (SENTENCE_BREAK.matcher(improved.trim().replaceAll("[.!?\\s]+$", "")).find()) {
			return false;
		}
		List<String> rewritten = words(improved);
		for (String word : words(draft)) {
			if (word.length() < CONTENT_WORD_CHARS) {
				continue;
			}
			if (!survives(word, rewritten)) {
				return false;
			}
		}
		return true;
	}

	/** Whether a word of the draft is still recognisable somewhere in the rewrite. */
	private static boolean survives(String word, List<String> rewritten) {
		for (String other : rewritten) {
			if (other.length() >= STEM_CHARS && word.contains(other)) {
				return true;
			}
			if (word.length() >= STEM_CHARS && other.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/** The words of a text, lower cased, with the punctuation between them dropped. */
	private static List<String> words(String text) {
		return NON_WORD.splitAsStream(text.toLowerCase(Locale.ROOT))
			.filter(word -> !word.isEmpty())
			.toList();
	}

	/**
	 * The absolute length a rewrite of this draft may reach, whatever the ratio allows.
	 *
	 * <p>
	 * Proportional to how much the draft actually says: a quarter of the ceiling per word, up to
	 * the full {@link #SHORT_REWRITE_CEILING} from {@link #WORDS_FOR_FULL_CEILING} words on. This is
	 * what keeps {@code "Belege"} from coming back as {@code "Werte die vorhandenen Belege aus und
	 * fasse die Ergebnisse zusammen."} - an instruction the user never gave.
	 * </p>
	 */
	private static int shortRewriteCeiling(String draft) {
		int words = wordCount(draft);
		if (words >= WORDS_FOR_FULL_CEILING) {
			return SHORT_REWRITE_CEILING;
		}
		return Math.max(1, words) * SHORT_REWRITE_CEILING / WORDS_FOR_FULL_CEILING;
	}

	/** How many words the draft is made of; anything between whitespace counts as one. */
	private static int wordCount(String draft) {
		String trimmed = draft.trim();
		return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
	}

	private static Result cancelledOrStale(PromptImprovements improvements, PromptImprovementState state) {
		String status = improvements.getState() == state ? STATUS_CANCELLED : STATUS_STALE;
		return new Result(state.getRequestId(), "", status);
	}

	private static String requireRequestId(String requestId) {
		if (requestId == null || requestId.isBlank()) {
			throw new PromptImprovementException(Failure.INVALID_REQUEST,
				"Missing or empty 'requestId'.");
		}
		return requestId.trim();
	}

	private static String requireDraft(String draft) {
		if (draft == null || draft.isBlank()) {
			throw new PromptImprovementException(Failure.INVALID_REQUEST,
				"Missing or empty 'draft'.");
		}
		if (draft.length() > MAX_DRAFT_LENGTH) {
			throw new PromptImprovementException(Failure.INVALID_REQUEST,
				"Draft is too long (max " + MAX_DRAFT_LENGTH + " characters).");
		}
		return draft.strip();
	}

	private static String configuredAgent(PromptImprovements improvements) {
		String agentName = improvements.getAgentName();
		if (agentName == null || agentName.isBlank()) {
			throw new PromptImprovementException(Failure.DISABLED,
				"Prompt improvement is not enabled for this chat.");
		}
		return agentName.trim();
	}

	/**
	 * Outcome of one prompt-improvement request.
	 *
	 * @param requestId
	 *        Correlation ID supplied by the browser.
	 * @param improvedText
	 *        Improved prompt, or an empty string when no result must be applied.
	 * @param status
	 *        One of {@link #STATUS_COMPLETED}, {@link #STATUS_CANCELLED}, {@link #STATUS_STALE},
	 *        {@link #STATUS_FORBIDDEN} and {@link #STATUS_ERROR}.
	 * @param reason
	 *        Why the improvement was refused, a sentence in the user's language; empty unless the
	 *        status is {@link #STATUS_FORBIDDEN}.
	 */
	public record Result(String requestId, String improvedText, String status, String reason) {

		/** A result without a reason. */
		public Result(String requestId, String improvedText, String status) {
			this(requestId, improvedText, status, "");
		}
	}

	/** Request or configuration failure category. */
	public enum Failure {
		/** The browser request is malformed. */
		INVALID_REQUEST,

		/** Prompt improvement is not configured. */
		DISABLED,

		/** The configured agent does not exist. */
		MISSING_AGENT,

		/** Every chat worker is busy and the queue has no room either. */
		NO_ROOM
	}

	/**
	 * Reports a rejected prompt-improvement request.
	 */
	public static final class PromptImprovementException extends RuntimeException {

		private final Failure _failure;

		PromptImprovementException(Failure failure, String message) {
			super(message);
			_failure = failure;
		}

		/** Returns the failure category. */
		public Failure getFailure() {
			return _failure;
		}
	}
}
