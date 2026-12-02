/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.interaction;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionResponderKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.TLContext;

/**
 * TL-Script functions for the requests that agent runs ask a person: the approval of a tool call, a
 * question or a choice.
 *
 * <p>
 * A run stores each request addressed to one account, before it waits. These functions list the
 * requests that wait for the current account and answer them, through the same way as every other
 * channel ({@link Interactions#answer(String, Person, Answer)}): only the addressed account answers,
 * the first answer counts, and the answer reaches the run on every node. They always act as the
 * current account; none of them takes a person.
 * </p>
 */
@ScriptPrefix("ai")
public class InteractionScriptFunctions extends TLScriptFunctions {

	/**
	 * The requests of agent runs that wait for the answer of the current account, oldest first.
	 *
	 * <p>
	 * Each kind of run counts: a chat, a run that a connector of the application started, a run of
	 * an agent account whose responsible person the account is, and a question of a script run. A
	 * request that the calling agent of an A2A run answers is not listed: no person answers it.
	 * </p>
	 *
	 * <p>
	 * Only a person's own request lists the requests. Code that an agent run or an endpoint executes
	 * (a tool call, a script of a run, a background run, an MCP request) gets an empty list, so a run
	 * does not read the requests of the other conversations of its person.
	 * </p>
	 *
	 * <p>
	 * Each entry is a {@code tl.ai.execution:InteractionRequest}: its {@code type} (an approval, a
	 * question or a choice), {@code header} and {@code prompt}, for an approval the tool
	 * ({@code header}), its {@code toolMode} and its arguments ({@code payload}), for a choice its
	 * options ({@code payload}) and {@code multiSelect}, the time it was asked ({@code createdAt})
	 * and its run ({@code execution}). Answer it with {@code aiInteractionAnswer}.
	 * </p>
	 *
	 * <pre>
	 * aiInteractionsWaiting().size()
	 * </pre>
	 *
	 * @return The waiting requests; empty without a signed-in account.
	 */
	@SideEffectFree
	@Label("Waiting requests")
	public static List<InteractionRequest> interactionsWaiting() {
		Person person = TLContext.currentUser();
		if (person == null || RunSecurityBinding.executesRunCode() || !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return List.of();
		}
		List<InteractionRequest> result = new ArrayList<>();
		for (InteractionRequest request : AgentExecutionStore.getInstance().pendingInteractionsFor(person)) {
			if (isPersonal(request)) {
				result.add(request);
			}
		}
		return result;
	}

	/**
	 * Answers a request of an agent run as the current account.
	 *
	 * <p>
	 * An approval takes {@code APPROVED} (approve the call once), {@code APPROVED_FOR_SESSION}
	 * (approve the tool for the rest of the conversation) or {@code REJECTED} (decline the call,
	 * with {@code comment} as the reason the agent reads). A question takes the answer as text; a
	 * choice takes the picked options, and {@code comment} holds what the person wrote in their
	 * own words. The request decides how the text is read: a question answered with the word
	 * {@code APPROVED} gets that word as its answer.
	 * </p>
	 *
	 * <p>
	 * The request takes the answer only if it still waits, is addressed to the current account, is
	 * answered by a person, its run still works, and the answer fits its kind. The first answer
	 * counts. An answer without text and without own words is refused.
	 * </p>
	 *
	 * <p>
	 * Only a person answers, through a channel: called by code that an agent run or an endpoint
	 * executes (a tool call, a script of a run, a background run, an MCP request), the function answers
	 * nothing and returns {@code false}. A run cannot approve its own calls.
	 * </p>
	 *
	 * <pre>
	 * aiInteractionAnswer($request, "REJECTED", "Not this event.")
	 * </pre>
	 *
	 * @param request
	 *        The request: an entry of {@code aiInteractionsWaiting()}, or its {@code requestId}.
	 * @param answer
	 *        The answer: {@code APPROVED}, {@code APPROVED_FOR_SESSION} or {@code REJECTED} for an
	 *        approval, the text for a question, the picked options for a choice.
	 * @param comment
	 *        The reason of a decline, or the own words of a choice; may be empty.
	 * @return Whether the run took the answer. The same {@code false} for every refusal, so that
	 *         the answer tells nobody which requests exist.
	 */
	@Label("Answer a waiting request")
	public static boolean interactionAnswer(@Mandatory Object request, @Mandatory String answer, String comment) {
		String requestId = requestId(request);
		Person person = TLContext.currentUser();
		if (requestId == null || person == null || answer == null) {
			return false;
		}
		String reason = comment == null || comment.isBlank() ? null : comment;
		return Interactions.answer(requestId, person, type -> answerOf(type, answer.strip(), reason));
	}

	/** What the given text means for a request of the given kind, or <code>null</code> if nothing. */
	private static Answer answerOf(InteractionType type, String answer, String comment) {
		if (type != InteractionType.APPROVAL) {
			return new Answer.Reply(answer, comment);
		}
		if (ApprovalOutcome.APPROVED.name().equals(answer)) {
			return new Answer.Approve();
		}
		if (ApprovalOutcome.APPROVED_FOR_SESSION.name().equals(answer)) {
			return new Answer.ApproveForConversation();
		}
		if (ApprovalOutcome.REJECTED.name().equals(answer)) {
			return new Answer.Decline(comment);
		}
		return null;
	}

	private static String requestId(Object request) {
		if (request instanceof InteractionRequest row) {
			return row.tValid() ? row.getRequestId() : null;
		}
		if (request instanceof String id && !id.isBlank()) {
			return id.strip();
		}
		return null;
	}

	/** Whether a person answers the given request; an empty kind is a person's. */
	private static boolean isPersonal(InteractionRequest request) {
		TLClassifier kind = request.getResponderKind();
		return kind == null || InteractionResponderKind.PERSON.name().equals(kind.getName());
	}
}
