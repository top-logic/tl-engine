/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.memory;

import java.util.List;
import java.util.Objects;

import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TokenUsage;

/**
 * Conversation memory with token tracking and compaction support.
 *
 * <p>Wraps a {@link Conversation}, adding hybrid token estimation (API baseline +
 * heuristic) and automatic compaction when the context window is approaching its limit.</p>
 *
 * <p><b>Thread safety:</b> Same contract as {@link Conversation} — single writer (agent loop),
 * concurrent readers (UI). All mutating methods must be called from the agent loop thread.</p>
 *
 * @see TokenEstimator
 * @see CompactionStrategy
 */
public class ConversationMemory {

	/** Default reserved tokens (output headroom + safety buffer). */
	public static final int DEFAULT_RESERVED_TOKENS = 33_000;

	/**
	 * The part of the {@link #usableTokens() usable budget} a compaction leaves to the messages at
	 * least, as its divisor: a quarter.
	 *
	 * <p>
	 * Where the system prompt and the tool definitions take most of the budget, what they leave may be
	 * nothing at all. A compaction to that would summarize the whole conversation, the question just
	 * asked included, and still not bring the request below the budget.
	 * </p>
	 */
	static final int MIN_MESSAGE_SHARE_DIVISOR = 4;

	private final Conversation _conversation;

	private final TokenEstimator _estimator;

	private final CompactionStrategy _strategy;

	private int _contextWindowTokens;

	private final int _reservedTokens;

	private int _apiBaselineTokens;

	private int _apiBaselineMessageCount;

	/**
	 * What the last measured request cost besides the estimate of its messages: the system prompt, the
	 * tool definitions and the error of the estimate. Zero as long as no request was measured.
	 */
	private int _requestOverheadTokens;

	/**
	 * @param conversation        the underlying conversation
	 * @param estimator           estimates token cost of messages
	 * @param strategy            compaction strategy
	 * @param contextWindowTokens total context window of the model
	 * @param reservedTokens      tokens reserved for output and safety buffer
	 */
	public ConversationMemory(Conversation conversation, TokenEstimator estimator,
			CompactionStrategy strategy, int contextWindowTokens, int reservedTokens) {
		_conversation = Objects.requireNonNull(conversation, "Conversation must not be null.");
		_estimator = Objects.requireNonNull(estimator, "Estimator must not be null.");
		_strategy = Objects.requireNonNull(strategy, "Strategy must not be null.");
		if (contextWindowTokens <= 0) {
			throw new IllegalArgumentException("contextWindowTokens must be positive.");
		}
		if (reservedTokens < 0) {
			throw new IllegalArgumentException("reservedTokens must not be negative.");
		}
		_contextWindowTokens = contextWindowTokens;
		_reservedTokens = reservedTokens;
	}

	/**
	 * Creates a {@link ConversationMemory} with a new {@link Conversation},
	 * {@link ByteBasedTokenEstimator}, and {@link #DEFAULT_RESERVED_TOKENS}.
	 */
	public static ConversationMemory withDefaults(CompactionStrategy strategy,
			int contextWindowTokens) {
		return new ConversationMemory(
			new Conversation(), new ByteBasedTokenEstimator(), strategy,
			contextWindowTokens, DEFAULT_RESERVED_TOKENS);
	}

	/** Appends a message to the conversation. */
	public void add(Message message) {
		_conversation.add(message);
	}

	/**
	 * Replaces the whole conversation.
	 *
	 * <p>
	 * Forgets what the provider reported about its size as well: the
	 * {@link #updateTokenBaseline(TokenUsage) baseline} counts the messages that were there before.
	 * What a request costs besides its messages stays known: the system prompt and the tools are not
	 * replaced.
	 * </p>
	 */
	public void replaceAll(List<Message> messages) {
		_conversation.replaceRange(0, _conversation.size(), messages);
		_apiBaselineTokens = 0;
		_apiBaselineMessageCount = 0;
	}

	/** All messages in the conversation. */
	public List<Message> messages() {
		return _conversation.messages();
	}

	/**
	 * Estimate the current token usage of the conversation.
	 *
	 * <p>Uses the API baseline if available, plus heuristic estimation for messages
	 * added since the baseline was set. Without a baseline, it is the heuristic estimation of all
	 * messages plus what the last measured request cost besides its messages (nothing, as long as no
	 * request was measured).</p>
	 */
	public int estimateTokens() {
		List<Message> msgs = _conversation.messages();

		if (_apiBaselineTokens > 0 && _apiBaselineMessageCount <= msgs.size()) {
			List<Message> newMessages = msgs.subList(_apiBaselineMessageCount, msgs.size());
			return _apiBaselineTokens + _estimator.estimateTokens(newMessages);
		}

		return _requestOverheadTokens + _estimator.estimateTokens(msgs);
	}

	/**
	 * Whether the conversation should be compacted: the next request reaches the usable budget, and
	 * the messages reach the size {@link #compact(String, RequestUsageListener)} would bring them below.
	 *
	 * <p>
	 * As long as the system prompt and the tool definitions leave room in the budget, the one implies
	 * the other. Where they take the budget on their own - a small window with many tools -, every
	 * request is over it, however short the conversation. Compacting messages that are below the target
	 * already would not change that: it would run again in every turn, and soon replace the history,
	 * the summary it starts with included, by nothing. Whether such a request fits the window in spite
	 * of the reserve is for the provider to say.
	 * </p>
	 */
	public boolean shouldCompact() {
		return estimateTokens() >= usableTokens()
			&& _estimator.estimateTokens(_conversation.messages()) >= messageTarget();
	}

	/** What a compaction brings the messages below, as the estimator counts them. */
	private int messageTarget() {
		return Math.max(usableTokens() - _requestOverheadTokens, usableTokens() / MIN_MESSAGE_SHARE_DIVISOR);
	}

	/**
	 * Run compaction with the specified trigger label.
	 *
	 * <p>
	 * The messages are compacted to what the system prompt and the tool definitions leave of the
	 * {@link #usableTokens() usable budget}, so that the next request fits it as a whole - but not below
	 * a {@link #MIN_MESSAGE_SHARE_DIVISOR quarter} of it.
	 * </p>
	 *
	 * @param trigger what triggered the compaction, reported back on the result
	 * @param usage   is told what the requests consumed that the compaction sends to a model
	 * @return the compaction result
	 * @throws java.util.concurrent.CancellationException if the agent run of this thread is cancelled
	 *         during the compaction. The conversation is unchanged then.
	 */
	public CompactionResult compact(String trigger, RequestUsageListener usage) {
		List<Message> messages = _conversation.messages();
		// The size of the whole request, not of the messages alone: it is what decided that a
		// compaction is needed.
		int tokensBefore = estimateTokens();

		// The strategy measures messages only, so its target is what is left for them.
		int targetTokens = messageTarget();
		CompactionResult result = _strategy.compact(messages, targetTokens, _estimator, tokensBefore, usage);

		replaceAll(result.replacementMessages());

		// An unchanged conversation is reported with the size it had.
		int tokensAfter = result.messagesSummarized() == 0
			? result.tokensAfter()
			: result.tokensAfter() + _requestOverheadTokens;
		return new CompactionResult(result.replacementMessages(), result.messagesSummarized(),
			result.tokensBefore(), tokensAfter, trigger);
	}

	/**
	 * Update the token baseline with actual usage from the last API response.
	 *
	 * <p>Call this after each LLM response, once its answer is added to the conversation, to
	 * improve token estimation accuracy. The baseline records the actual input token count and the
	 * current message count, so subsequent messages can be estimated incrementally.</p>
	 *
	 * <p>
	 * What the request cost besides the estimate of its messages is remembered as well; it stays in
	 * every request, also when a compaction replaces the messages. The answer the conversation ends
	 * with was not part of the request and is left out of that calculation. A response that reports no
	 * prompt tokens measures nothing and leaves the known value.
	 * </p>
	 *
	 * @param usage token usage from the provider response
	 */
	public void updateTokenBaseline(TokenUsage usage) {
		Objects.requireNonNull(usage, "Usage must not be null.");
		// Full prompt size: with prompt caching, inputTokens alone reports only the
		// non-cached slice and would reset the baseline to nearly zero on every turn.
		_apiBaselineTokens = usage.promptTokens();
		List<Message> messages = _conversation.messages();
		_apiBaselineMessageCount = messages.size();

		if (_apiBaselineTokens > 0) {
			_requestOverheadTokens =
				Math.max(0, _apiBaselineTokens - _estimator.estimateTokens(withoutAnswer(messages)));
		}
	}

	/** The messages of the request whose answer the given conversation ends with. */
	private static List<Message> withoutAnswer(List<Message> messages) {
		int last = messages.size() - 1;
		return last >= 0 && messages.get(last) instanceof AssistantMessage ? messages.subList(0, last) : messages;
	}

	/**
	 * Context window capacity minus reserved tokens.
	 *
	 * <p>The configured reserve is used as-is whenever it leaves a positive budget. Only
	 * when the reserve would consume the entire window (window &lt;= reserve — e.g. a small
	 * per-agent window override paired with the default 33K reserve) is it capped to half
	 * the window instead, so compaction still gets a usable budget rather than triggering
	 * on every turn. Windows comfortably larger than the reserve are unaffected, keeping
	 * the full configured output/safety margin.</p>
	 */
	public int usableTokens() {
		int reserved = _reservedTokens >= _contextWindowTokens
			? _contextWindowTokens / 2
			: _reservedTokens;
		return _contextWindowTokens - reserved;
	}

	/** The total context window in tokens. */
	public int contextWindowTokens() {
		return _contextWindowTokens;
	}

	/**
	 * Updates the context window to match the model actually used for the next run.
	 *
	 * <p>Session memory is created before the agent (and thus the model) is known; the
	 * agent runner calls this with the effective per-agent context window before each run.</p>
	 *
	 * @param contextWindowTokens total context window of the model, must be positive
	 */
	public void setContextWindowTokens(int contextWindowTokens) {
		if (contextWindowTokens <= 0) {
			throw new IllegalArgumentException("contextWindowTokens must be positive.");
		}
		_contextWindowTokens = contextWindowTokens;
	}

	/** The underlying conversation. */
	public Conversation conversation() {
		return _conversation;
	}
}
