/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.function.Consumer;

import com.top_logic.ai.core.memory.ByteBasedTokenEstimator;
import com.top_logic.ai.core.memory.TokenEstimator;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.tool.api.CancellationToken;

/**
 * A single request to a model whose answer is a text: no tools, no conversation that goes on, e.g.
 * the summary of a conversation.
 *
 * <p>
 * The answer is either complete or an exception. The part of an answer that was cut off - by a
 * cancellation, or by an error the provider reports in the middle of the stream - is never returned.
 * </p>
 */
public class TextRequest {

	private static final TokenEstimator ESTIMATOR = new ByteBasedTokenEstimator();

	/**
	 * Sends the request and waits for the complete answer.
	 *
	 * @param provider
	 *        The provider that serves the model.
	 * @param request
	 *        The request to send.
	 * @param cancellation
	 *        Ends the request when it is cancelled.
	 * @param usage
	 *        Is told what the request used, also when its answer was cut off. Not called for a request
	 *        the provider did not start to answer.
	 * @return The text of the answer.
	 * @throws java.util.concurrent.CancellationException
	 *         If the token is cancelled, whatever the provider makes of it.
	 * @throws ProviderException
	 *         If the provider fails, or ends its answer before it is complete.
	 */
	public static String send(LLMProvider provider, ProviderRequest request, CancellationToken cancellation,
			Consumer<? super TokenUsage> usage) throws ProviderException {
		Answer answer = new Answer(cancellation);
		try {
			provider.stream(request, answer);
		} catch (ProviderException | RuntimeException ex) {
			cancellation.checkCancelled(ex);
			throw ex;
		} finally {
			TokenUsage used = answer._usage.used(estimatedInput(request), cancellation.isCancelled());
			if (used != null) {
				usage.accept(used);
			}
		}
		cancellation.checkCancelled();
		return answer.completeText();
	}

	private static int estimatedInput(ProviderRequest request) {
		String systemPrompt = request.systemPrompt();
		return (systemPrompt == null ? 0 : ESTIMATOR.estimateText(systemPrompt))
			+ ESTIMATOR.estimateTokens(request.messages());
	}

	/** Collects the answer. */
	private static final class Answer implements StreamHandler {

		final StreamedUsage _usage = new StreamedUsage();

		private final CancellationToken _cancellation;

		private final StringBuilder _text = new StringBuilder();

		private boolean _complete;

		private StreamEvent.Error _error;

		Answer(CancellationToken cancellation) {
			_cancellation = cancellation;
		}

		@Override
		public CancellationToken cancellation() {
			return _cancellation;
		}

		@Override
		public void onEvent(StreamEvent event) {
			_usage.onEvent(event);
			if (event instanceof StreamEvent.TextDelta delta) {
				_text.append(delta.text());
			} else if (event instanceof StreamEvent.MessageComplete) {
				_complete = true;
			} else if (event instanceof StreamEvent.Error error) {
				_error = error;
			}
		}

		String completeText() throws ProviderException {
			if (_error != null) {
				throw new ProviderException(_error.kind(), 0, _error.message());
			}
			if (!_complete) {
				throw new ProviderException(ProviderException.Kind.UNKNOWN, 0,
					"The stream ended before the answer was complete.");
			}
			return _text.toString();
		}
	}

}
