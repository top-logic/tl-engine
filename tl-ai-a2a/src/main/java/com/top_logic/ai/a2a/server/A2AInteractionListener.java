/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.top_logic.ai.a2a.protocol.A2AJson;
import com.top_logic.ai.a2a.protocol.Json;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.approval.InteractionOption;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;

/**
 * The "user" of an A2A run is the remote agent: a question the local agent asks with its
 * {@code askUser} tool becomes the task's {@code INPUT_REQUIRED} status, and the client's next
 * message on the task is the answer.
 *
 * <p>
 * {@code AskUserTool} waits for the question in the run's {@link UserInteractionStore}, exactly as
 * in a chat; this listener of that store publishes the question on the task and ends it with the
 * client's answer. So the run resumes where it asked - nothing is restarted, and the conversation
 * goes on in the same turn. Cancelling the task cancels the run's token, which ends the waiting
 * question as cancelled.
 * </p>
 */
final class A2AInteractionListener implements InteractionListener {

	/** The way an answer of the calling agent comes, see {@link InteractionAnswer#answeredVia()}. */
	static final String ANSWERED_VIA = "a2a";

	private static final String CHOICE_TYPE = "choice";

	private final UserInteractionStore _store;

	private final A2ATask _task;

	private final Runnable _onQuestion;

	private A2AInteractionListener(UserInteractionStore store, A2ATask task, Runnable onQuestion) {
		_store = store;
		_task = task;
		_onQuestion = onQuestion;
	}

	/**
	 * Creates the interaction store of a run behind the given task, whose questions go to the
	 * calling agent.
	 *
	 * @param onQuestion
	 *        Called on the asking thread once a question is published (persists the task).
	 */
	static UserInteractionStore storeFor(A2ATask task, Runnable onQuestion) {
		UserInteractionStore store = new UserInteractionStore();
		store.addListener(new A2AInteractionListener(store, task, onQuestion));
		return store;
	}

	@Override
	public void questionAsked(UserInteractionRequest question) {
		String id = question.getId();
		if (question.needsCard()) {
			// Only a person answers it, never the calling agent.
			_store.end(id, InteractionAnswer.cancelled(), null);
			return;
		}
		boolean waiting = _task.requestInput(questionMessage(question),
			answer -> _store.end(id, InteractionAnswer.resolved(answer, null, null, ANSWERED_VIA), null));
		if (!waiting) {
			// The task ended (canceled) while the agent was asking.
			_store.end(id, InteractionAnswer.cancelled(), null);
		} else {
			_onQuestion.run();
		}
	}

	private Map<String, Object> questionMessage(UserInteractionRequest question) {
		String questionText = question.getQuestion();
		StringBuilder text = new StringBuilder(questionText == null ? "" : questionText);
		List<Map<String, Object>> options = null;
		if (CHOICE_TYPE.equals(question.getType()) && !question.getOptions().isEmpty()) {
			options = new ArrayList<>();
			List<String> labels = new ArrayList<>();
			for (InteractionOption option : question.getOptions()) {
				options.add(Json.map("label", option.label(), "description", option.description()));
				if (option.label() != null) {
					labels.add(option.label());
				}
			}
			if (!labels.isEmpty()) {
				text.append("\n\nOptions").append(question.isMultiSelect() ? " (several possible)" : "").append(": ")
					.append(String.join(" | ", labels));
			}
		}
		List<Map<String, Object>> parts = new ArrayList<>();
		parts.add(A2AJson.textPart(text.toString()));
		parts.add(A2AJson.dataPart(Json.map("question", questionText, "header", question.getHeader(),
			"type", question.getType(), "options", options, "multiSelect", question.isMultiSelect())));
		return A2AJson.message(A2AJson.ROLE_AGENT, _task.contextId(), _task.id(), parts);
	}
}
