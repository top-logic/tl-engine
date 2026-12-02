/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.interaction;

import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.tools.interaction.AskUserTool;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The one way to answer what a run asks, for every channel and every node.
 *
 * <p>
 * A run waits only on a request that is stored and addressed to an account
 * ({@link com.top_logic.ai.core.execution.model.InteractionRequest}). An answer is stored in that
 * request, and the wait of the run gets it: at once when the run waits on this node, and through
 * the observer of the run, which reads the stored requests of the run, when it waits on another
 * node.
 * </p>
 */
public final class Interactions {

	/** The resolution of a declined call, before its comment. */
	private static final String REJECTED = ApprovalOutcome.REJECTED.name();

	private Interactions() {
		// Static utility.
	}

	/**
	 * Answers a stored request in the name of the given person.
	 *
	 * <p>
	 * The request takes the answer only if it is pending, is addressed to the given person, is
	 * answered by a person (not by the calling agent of an A2A run), its run is still running, and
	 * the answer fits the kind of the request. The first answer counts.
	 * </p>
	 *
	 * <p>
	 * A caller that offers the answer to a person checks before, whether the person may act in the
	 * channel at all; this function checks only that the request is addressed to the person.
	 * </p>
	 *
	 * @param requestId
	 *        The id of the request.
	 * @param responder
	 *        The person who answers.
	 * @param answer
	 *        The answer.
	 * @return Whether the request took the answer. The same <code>false</code> for every refusal, so
	 *         that the answer tells nobody which requests exist.
	 */
	public static boolean answer(String requestId, Person responder, Answer answer) {
		if (requestId == null || responder == null || answer == null
			|| !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return false;
		}
		boolean taken = AgentExecutionStore.getInstance().answerInteraction(requestId, responder,
			type -> resolution(type, answer));
		if (taken) {
			UserInteractionStore.completeWait(requestId, waitResponse(answer), ownWords(answer));
		}
		return taken;
	}

	/**
	 * What is stored as the resolution of a request of the given kind, or <code>null</code> when the
	 * answer does not fit the kind.
	 */
	private static String resolution(InteractionType type, Answer answer) {
		boolean approval = type == InteractionType.APPROVAL;
		if (answer instanceof Answer.Reply reply) {
			return approval ? null : AskUserTool.answer(nonNull(reply.text()), reply.ownWords());
		}
		return approval ? waitResponse(answer) : null;
	}

	/**
	 * What the waiting thread of this node receives.
	 *
	 * <p>
	 * For an approval the stored resolution, which a wait on another node receives as well. For a
	 * question the text alone: the own words of a choice go apart, so that the run tells the model
	 * which of the two the person wrote.
	 * </p>
	 */
	private static String waitResponse(Answer answer) {
		if (answer instanceof Answer.Approve) {
			return ApprovalOutcome.APPROVED.name();
		}
		if (answer instanceof Answer.ApproveForConversation) {
			return ApprovalOutcome.APPROVED_FOR_SESSION.name();
		}
		if (answer instanceof Answer.Decline decline) {
			String comment = decline.comment();
			return comment == null || comment.isBlank() ? REJECTED : REJECTED + ": " + comment.strip();
		}
		return nonNull(((Answer.Reply) answer).text());
	}

	private static String ownWords(Answer answer) {
		return answer instanceof Answer.Reply reply ? reply.ownWords() : null;
	}

	private static String nonNull(String text) {
		return text == null ? "" : text;
	}
}
