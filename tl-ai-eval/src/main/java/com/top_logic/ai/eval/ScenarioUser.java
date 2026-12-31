/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.approval.InteractionOption;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.thread.CancelScope;

/**
 * The user of a {@link EvalScenario}: writes its messages and answers what the agent and its subagents
 * ask in between.
 *
 * <p>
 * A question is answered with the first {@link EvalScenario#getReplies() reply} for it. Without one,
 * the user answers with the next {@link EvalScenario#getFollowUps() follow-up}, which is then not sent
 * as a message any more: it fits whatever the agent said, and it makes no difference to the user
 * whether the agent asks in its answer or with a card. A question for which there is neither stops the
 * run at once, see {@link #unanswered()}.
 * </p>
 */
final class ScenarioUser implements InteractionListener, SubagentJobRegistry.Listener {

	/** Names the eval as the way an approval or an answer was given. */
	static final String ANSWERED_VIA = "eval";

	/** The text of each reply by the pattern of the questions it is for, in their order. */
	private final Map<Pattern, String> _replies = new LinkedHashMap<>();

	private final Deque<String> _messages = new ArrayDeque<>();

	/** What was asked since the last {@link #takeQuestions()}. */
	private final List<String> _questions = new ArrayList<>();

	private final UserInteractionStore _store;

	private CancelScope _run;

	private String _unanswered;

	/**
	 * Creates a {@link ScenarioUser}.
	 *
	 * @param store
	 *        Where the agent asks. The questions of a subagent come from the store of its job.
	 */
	ScenarioUser(EvalScenario scenario, UserInteractionStore store) {
		for (EvalScenario.Reply reply : scenario.getReplies()) {
			_replies.put(Graders.pattern(reply.getTo()), reply.getText());
		}
		_messages.add(scenario.getPrompt());
		for (EvalScenario.FollowUp followUp : scenario.getFollowUps()) {
			_messages.add(followUp.getText());
		}
		_store = store;
		_store.addListener(this);
	}

	/** The next message of the user, <code>null</code> if there is nothing left to say. */
	synchronized String nextMessage() {
		return _messages.poll();
	}

	/**
	 * Names the run that answers the last message.
	 *
	 * @param run
	 *        Stopped when a question is asked that this user cannot answer.
	 */
	synchronized void waitsFor(CancelScope run) {
		_run = run;
	}

	/** The questions asked since the last call, as the user read them. */
	synchronized List<String> takeQuestions() {
		List<String> result = List.copyOf(_questions);
		_questions.clear();
		return result;
	}

	/** The question that stopped the run because this user has no answer to it, or <code>null</code>. */
	synchronized String unanswered() {
		return _unanswered;
	}

	@Override
	public void started(SubagentJob job) {
		job.interactionStore().addListener(new InteractionListener() {
			@Override
			public void questionAsked(UserInteractionRequest question) {
				answer(job.interactionStore(), question);
			}
		});
	}

	@Override
	public void questionAsked(UserInteractionRequest question) {
		answer(_store, question);
	}

	private synchronized void answer(UserInteractionStore store, UserInteractionRequest question) {
		String asked = text(question);
		_questions.add(asked);
		String reply = reply(question, asked);
		if (reply == null) {
			_unanswered = asked;
			if (_run != null) {
				_run.cancel();
			}
			store.end(question.getId(), InteractionAnswer.cancelled(), null);
			return;
		}
		boolean options = !question.getOptions().isEmpty();
		store.end(question.getId(),
			InteractionAnswer.resolved(options ? "" : reply, null, options ? reply : null, ANSWERED_VIA), null);
	}

	private String reply(UserInteractionRequest question, String asked) {
		if (question.needsCard()) {
			// Words are neither a sign-in nor an answer to an MCP server.
			return null;
		}
		for (Map.Entry<Pattern, String> reply : _replies.entrySet()) {
			if (reply.getKey().matcher(asked).find()) {
				return reply.getValue();
			}
		}
		return _messages.poll();
	}

	/** The question with its options, one per line. */
	private static String text(UserInteractionRequest question) {
		StringBuilder result = new StringBuilder();
		result.append(StringServices.nonNull(question.getQuestion()));
		for (InteractionOption option : question.getOptions()) {
			result.append("\n- ").append(option.label());
			if (!StringServices.isEmpty(option.description())) {
				result.append(": ").append(option.description());
			}
		}
		return result.toString();
	}

}
