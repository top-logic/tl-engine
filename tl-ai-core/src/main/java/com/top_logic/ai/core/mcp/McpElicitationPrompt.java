/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ElicitationForm;
import com.top_logic.ai.core.agent.approval.ElicitationRequest;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionTimeoutService;
import com.top_logic.ai.core.agent.approval.ServiceSignInPrompt;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.InteractionRecorder;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.Resources;

import io.modelcontextprotocol.modern.McpSchema.ElicitFormRequest;
import io.modelcontextprotocol.modern.McpSchema.ElicitInputRequest;
import io.modelcontextprotocol.modern.McpSchema.ElicitRequest;
import io.modelcontextprotocol.modern.McpSchema.ElicitResult;
import io.modelcontextprotocol.modern.McpSchema.ElicitUrlRequest;
import io.modelcontextprotocol.modern.McpSchema.InputRequest;

/**
 * Shows the person of a run the questions of an MCP server (elicitation), from inside a call.
 *
 * <p>
 * Runs on the thread of the call, which waits for the person as long as for an approval. It holds no
 * connection to the server meanwhile.
 * </p>
 *
 * <p>
 * The record of the run gets the server, the question and how the person decided, never the values
 * the person entered and never the address of a page.
 * </p>
 *
 * @see McpTool
 */
final class McpElicitationPrompt {

	/**
	 * The prompt of the application: waits as long as for an approval.
	 */
	static final McpElicitationPrompt DEFAULT = new McpElicitationPrompt(InteractionTimeoutService::approvalTimeout);

	/**
	 * How the person decided about a question.
	 */
	enum Decision {

		/** The person answered. */
		ACCEPTED,

		/** The person does not want what the server asks for. */
		DECLINED,

		/** The person closed the question without a decision. */
		CANCELLED,

		/** The person did not decide in time. */
		EXPIRED;

	}

	private final Supplier<Duration> _timeout;

	/** Creates a {@link McpElicitationPrompt} that waits for the person as long as the given timeout. */
	McpElicitationPrompt(Supplier<Duration> timeout) {
		_timeout = timeout;
	}

	/**
	 * How long a question waits for the person.
	 */
	Duration timeout() {
		return _timeout.get();
	}

	/**
	 * The given question of a server, as the chat shows it.
	 *
	 * @param label
	 *        What the person calls the server.
	 * @throws IllegalArgumentException
	 *         If the server asks for something that no person can be shown: a form that is none of
	 *         the protocol, an address that is not allowed, or something else than an elicitation.
	 */
	static ElicitationRequest question(String server, ResKey label, InputRequest question) {
		ElicitRequest request = question instanceof ElicitInputRequest elicitation ? elicitation.params() : null;
		if (request instanceof ElicitFormRequest form) {
			Map<String, Object> schema = form.requestedSchema();
			return ElicitationRequest.form(server, label, form.message(),
				ElicitationForm.parse(schema == null ? Map.of() : schema));
		}
		if (request instanceof ElicitUrlRequest page) {
			return ElicitationRequest.url(server, label, page.message(), page.url());
		}
		throw new IllegalArgumentException("Not a question to a person.");
	}

	/**
	 * Shows the question in the chat of the run and waits for the decision of the person.
	 *
	 * @param store
	 *        The open questions of the run.
	 * @throws CancellationException
	 *         If the run was stopped while it waited, or if another party interrupted the thread.
	 *         In the second case, the interrupt flag stays set.
	 */
	Decision ask(UserInteractionStore store, ElicitationRequest question, ToolExecutionContext context) {
		String header = Resources.getInstance().getString(I18NConstants.ELICITATION_HEADER);
		UserInteractionRequest request = store.createElicitation(question, header);
		Logger.info("MCP server '" + question.getServer() + "' asks the person (id: " + request.getId() + ").",
			McpElicitationPrompt.class);
		String interactionId = InteractionRecorder.begin(
			context instanceof ToolContext toolContext ? toolContext.executionHandle() : null,
			InteractionType.ELICITATION, request.getId(), header, question.getMessage(), question.getServer());

		InteractionAnswer answer = ServiceSignInPrompt.await(store, request, timeout(), context);
		if (answer.state() == InteractionState.TIMED_OUT) {
			InteractionRecorder.resolve(interactionId, InteractionState.TIMED_OUT, null);
			return Decision.EXPIRED;
		}
		String response = answer.state() == InteractionState.RESOLVED ? question.getResponse() : null;
		if (response != null) {
			InteractionRecorder.resolve(interactionId, InteractionState.RESOLVED, response);
			return ElicitationRequest.ACCEPTED.equals(response) ? Decision.ACCEPTED : Decision.DECLINED;
		}
		InteractionRecorder.resolve(interactionId, InteractionState.CANCELLED, null);
		if (context.cancellationToken().isCancelled() || Thread.currentThread().isInterrupted()) {
			throw new CancellationException("The run was stopped while a question of an MCP server was open.");
		}
		return Decision.CANCELLED;
	}

	/**
	 * What the server gets for the given decision.
	 */
	static ElicitResult result(ElicitationRequest question, Decision decision) {
		switch (decision) {
			case ACCEPTED:
				return ElicitResult.accept(question.getContent());
			case DECLINED:
				return ElicitResult.decline();
			default:
				return ElicitResult.cancel();
		}
	}

}
