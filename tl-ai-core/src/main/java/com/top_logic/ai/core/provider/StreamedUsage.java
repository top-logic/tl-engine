/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import com.top_logic.ai.core.memory.ByteBasedTokenEstimator;
import com.top_logic.ai.core.memory.TokenEstimator;
import com.top_logic.ai.core.message.TokenUsage;

/**
 * Counts what one streamed request uses, also when its answer does not complete.
 *
 * <p>
 * A {@link StreamHandler} passes each event to {@link #onEvent(StreamEvent)} and asks for
 * {@link #used(int, boolean)} when the request has ended, however it ended.
 * </p>
 */
public class StreamedUsage {

	private static final TokenEstimator ESTIMATOR = new ByteBasedTokenEstimator();

	/** Whether the provider has accepted the request. */
	private boolean _accepted;

	/** Whether a part of the answer has arrived. */
	private boolean _answering;

	/** What the provider has counted before the end of the answer, <code>null</code> if nothing. */
	private TokenUsage _reported;

	/** What the provider has counted for the complete answer, <code>null</code> before its end. */
	private TokenUsage _complete;

	/** The text and the thinking that have arrived. */
	private final StringBuilder _text = new StringBuilder();

	/** The arguments of tool calls that have arrived. */
	private final StringBuilder _arguments = new StringBuilder();

	/** Takes the next event of the stream into account. */
	public void onEvent(StreamEvent event) {
		if (event instanceof StreamEvent.StreamStart) {
			_accepted = true;
		} else if (!(event instanceof StreamEvent.Error)) {
			_answering = true;
		}
		if (event instanceof StreamEvent.TextDelta delta) {
			_text.append(delta.text());
		} else if (event instanceof StreamEvent.ThinkingDelta delta) {
			_text.append(delta.text());
		} else if (event instanceof StreamEvent.ToolCallDelta delta) {
			_arguments.append(delta.partialJson());
		} else if (event instanceof StreamEvent.UsageReported reported) {
			_reported = reported.usage();
		} else if (event instanceof StreamEvent.MessageComplete complete) {
			_complete = complete.usage();
		}
	}

	/**
	 * What the request used, or <code>null</code> when the provider did not start to answer.
	 *
	 * <p>
	 * For an answer that did not complete, these are the counts of the provider, as far as it stated
	 * them before the end. A provider that states them with the end only leaves none, and none knows
	 * the length of an unfinished answer: the rest is estimated, the prompt from the request and the
	 * output from what was streamed.
	 * </p>
	 *
	 * @param estimatedInput
	 *        The estimated size of the prompt of the request.
	 * @param cancelled
	 *        Whether the caller ended the request. The provider was at work on it then, also if it had
	 *        sent nothing yet; a request the provider ended itself before that is not charged.
	 */
	public TokenUsage used(int estimatedInput, boolean cancelled) {
		if (_complete != null) {
			return _complete;
		}
		if (!_answering && !(cancelled && _accepted)) {
			return null;
		}
		TokenUsage reported = _reported != null ? _reported : TokenUsage.EMPTY;
		int input = reported.promptTokens() > 0 ? reported.inputTokens() : estimatedInput;
		int output = ESTIMATOR.estimateText(_text.toString()) + ESTIMATOR.estimateJson(_arguments.toString());
		return new TokenUsage(input, Math.max(reported.outputTokens(), output), reported.thinkingTokens(),
			reported.cacheReadTokens(), reported.cacheWriteTokens());
	}

}
