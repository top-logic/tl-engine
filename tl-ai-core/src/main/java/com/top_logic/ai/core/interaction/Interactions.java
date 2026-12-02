/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.interaction;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.agent.approval.StoredApprovalCallback;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.RunInfoBinding;
import com.top_logic.ai.core.tools.interaction.AskUserTool;
import com.top_logic.basic.annotation.FrameworkInternal;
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
 *
 * <p>
 * An answer comes from a person through a channel, never from a run: code that an agent run or an
 * endpoint executes answers nothing (see {@link #answer(String, Person, Answer)}).
 * </p>
 */
public final class Interactions {

	private Interactions() {
		// Static utility.
	}

	/**
	 * Answers a stored request in the name of the given person.
	 *
	 * <p>
	 * The request takes the answer only if it is pending, is addressed to the given person, the
	 * account of the person exists and is not locked, it is answered by a person (not by the calling
	 * agent of an A2A run), its run is still running, and the answer fits the kind of the request.
	 * The first answer counts.
	 * </p>
	 *
	 * <p>
	 * A caller that offers the answer to a person checks before, whether the person may act in the
	 * channel at all; this function checks only that the request is addressed to the person.
	 * </p>
	 *
	 * <p>
	 * An answer comes from a person through a channel, never from a run: called on a thread that
	 * executes code of an agent run or of an endpoint (a tool call, a script of a run, a background
	 * run, an MCP request), the request takes no answer. A reply without text and without own words
	 * is refused as well.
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
		if (answer == null) {
			return false;
		}
		return answer(requestId, responder, type -> answer);
	}

	/**
	 * Answers a stored request with the answer that fits its kind.
	 *
	 * <p>
	 * For the TL-Script function, which receives the answer as text: what the text means depends on
	 * whether the request is an approval or a question, and only the stored request knows that.
	 * The kind is read where the answer is checked, in the same step.
	 * </p>
	 *
	 * @param answerOf
	 *        The answer for a request of the given kind; <code>null</code> when the text does not
	 *        fit the kind, which refuses the answer.
	 * @see #answer(String, Person, Answer)
	 */
	static boolean answer(String requestId, Person responder, Function<InteractionType, Answer> answerOf) {
		if (requestId == null || responder == null || executesRunCode()
			|| !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return false;
		}
		AtomicReference<Answer> taken = new AtomicReference<>();
		// The wait of this node goes on before the channels are told.
		return AgentExecutionStore.getInstance().answerInteraction(requestId, responder,
			type -> {
				Answer answer = answerOf.apply(type);
				if (answer == null || isEmpty(answer)) {
					return null;
				}
				taken.set(answer);
				return resolution(type, answer);
			},
			() -> UserInteractionStore.completeWait(requestId, waitResponse(taken.get()), ownWords(taken.get())));
	}

	/**
	 * Whether the current thread executes code of an agent run or of an endpoint of the application.
	 *
	 * <p>
	 * An answer and a stop are decisions of a person, so they never come from a run: not from a tool
	 * or a script that a run executes, not from a background run, and not from a request to the MCP
	 * endpoint, whose tool calls and resources execute with the context of their run bound. A run
	 * that could answer could approve its own calls, also the calls of another conversation of its
	 * person; a run that could stop could end the other conversations of its person. The model or an
	 * external caller would decide in place of the person. {@link #answer(String, Person, Answer)}
	 * and {@link com.top_logic.ai.core.execution.RunStops} refuse on such a thread.
	 * </p>
	 *
	 * <p>
	 * The engine binds the context of the run ({@link RunSecurityBinding}) for each run, each tool
	 * call and each MCP request, and the description of the run ({@link RunInfoBinding}) for each
	 * tool call.
	 * </p>
	 */
	@FrameworkInternal
	public static boolean executesRunCode() {
		return RunSecurityBinding.current() != null || RunInfoBinding.current().runId() != null;
	}

	/**
	 * Whether the given answer says nothing: a reply without text and without own words. The chat
	 * offers no such answer, and the first answer counts, so an empty one would take the question
	 * away from the person.
	 */
	private static boolean isEmpty(Answer answer) {
		return answer instanceof Answer.Reply reply && isBlank(reply.text()) && isBlank(reply.ownWords());
	}

	private static boolean isBlank(String text) {
		return text == null || text.isBlank();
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
			return StoredApprovalCallback.rejection(decline.comment());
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
