/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionTimeoutService;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.agent.AgentDefinition;
import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.InteractionRecorder;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.Resources;

/**
 * Asks the person of a run to sign in at an MCP server in the context of the person, and waits for
 * the answer.
 *
 * <p>
 * Only a run that the person sees in a chat window gets a card (see
 * {@link com.top_logic.ai.core.agent.approval.ApprovalCallback#hasChat()}). Every other run - a
 * script, a scheduled task, a call through an endpoint of the application - fails with a sentence
 * that tells the model where the person signs in without a chat. The run waits for the card as long
 * as it waits for an approval.
 * </p>
 *
 * <p>
 * The token never passes here: whoever stores the sign-in ends the request with the response
 * {@link UserInteractionRequest#SIGNED_IN}. Every sentence of this class is a tool result for the
 * model, so none of them holds a token.
 * </p>
 *
 * @see McpServerRegistry#signInWithToken(Person, String, String)
 * @see McpServerRegistry#startOAuthSignIn(Person, String, java.util.function.Consumer)
 */
final class McpSignInPrompt {

	/**
	 * The prompt of the application: waits as long as for an approval.
	 */
	static final McpSignInPrompt DEFAULT = new McpSignInPrompt(InteractionTimeoutService::approvalTimeout);

	private final Supplier<Duration> _timeout;

	/** Creates a {@link McpSignInPrompt} that waits for the person as long as the given timeout. */
	McpSignInPrompt(Supplier<Duration> timeout) {
		_timeout = timeout;
	}

	/**
	 * Asks the person to sign in at the given server and waits until the person signed in or the
	 * wait ended.
	 *
	 * @param person
	 *        The person of the run, <code>null</code> if the run acts for nobody.
	 * @return <code>null</code> once the person is signed in; otherwise the sentence the call fails
	 *         with, naming the reason.
	 * @throws CancellationException
	 *         If the run was stopped while it waited.
	 */
	String signIn(McpServerRegistry registry, Person person, String server, ToolExecutionContext context) {
		ResKey label = registry.getLabel(server);
		if (person == null) {
			return "Error: this run acts for no person, so it cannot use " + quoted(label)
				+ ", which needs the sign-in of a person. Answer without this service.";
		}
		UserInteractionStore store = UserInteractionStoreBinding.getStore();
		if (!hasChat(context) || store == null) {
			return "Error: the user is not signed in at " + quoted(label) + ", and this run has no chat window "
				+ "in which the user could sign in. Do not call tools of this service again in this run. Tell "
				+ "the user to sign in under \"" + text(I18NConstants.SIGN_IN_PATH) + "\" and then to ask again.";
		}

		McpSignInMethod signInMethod = registry.getSignInMethod(server);
		if (signInMethod == null) {
			return "Error: " + quoted(label) + " cannot be reached, so the user cannot sign in now. Answer without "
				+ "this service.";
		}
		ResKey agent = agentLabel(context);
		String method = signInMethod == McpSignInMethod.OAUTH ? SignInRequest.METHOD_OAUTH : SignInRequest.METHOD_TOKEN;
		SignInRequest card = new SignInRequest(server, label, registry.getHint(server), method, agent);
		String header = text(I18NConstants.SIGN_IN_HEADER);
		String question = text(I18NConstants.SIGN_IN_QUESTION__AGENT_SERVICE.fill(agent, label));
		UserInteractionRequest request = store.createSignInRequest(card, question, header);
		Logger.info("Sign-in at MCP server '" + server + "' requested (id: " + request.getId() + ").",
			McpSignInPrompt.class);
		String interactionId = InteractionRecorder.begin(
			context instanceof ToolContext toolContext ? toolContext.executionHandle() : null,
			InteractionType.SIGN_IN, request.getId(), header, question, server);

		Duration timeout = _timeout.get();
		InteractionAnswer answer = await(store, request, timeout, context);
		switch (answer.state()) {
			case RESOLVED:
				if (UserInteractionRequest.SIGNED_IN.equals(answer.response())) {
					// The window stored the sign-in in a commit of its own, which the run would read
					// only from its next turn on.
					context.catchUpWithCommits();
					if (registry.isSignedIn(person, server)) {
						InteractionRecorder.resolve(interactionId, InteractionState.RESOLVED,
							UserInteractionRequest.SIGNED_IN);
						return null;
					}
				}
				InteractionRecorder.resolve(interactionId, InteractionState.CANCELLED, null);
				return cancelledByUser(label);
			case TIMED_OUT:
				InteractionRecorder.resolve(interactionId, InteractionState.TIMED_OUT, null);
				long minutes = Math.max(1, timeout.toMinutes());
				return "Error: the user did not sign in at " + quoted(label) + " within " + minutes
					+ (minutes == 1 ? " minute" : " minutes") + ". Answer without this service, and do not call its "
					+ "tools again in this turn.";
			default:
				InteractionRecorder.resolve(interactionId, InteractionState.CANCELLED, null);
				if (context.cancellationToken().isCancelled()) {
					throw new CancellationException("The run was stopped while it waited for a sign-in.");
				}
				if (Thread.currentThread().isInterrupted()) {
					return "Error: the sign-in at " + quoted(label) + " was interrupted. Answer without this service.";
				}
				return cancelledByUser(label);
		}
	}

	/**
	 * Waits until the person answers the card of the given request.
	 *
	 * @return The answer. For a run that was stopped meanwhile {@link InteractionAnswer#cancelled()},
	 *         also when the person answered at the same moment.
	 */
	static InteractionAnswer await(UserInteractionStore store, UserInteractionRequest request, Duration timeout,
			ToolExecutionContext context) {
		InteractionAnswer answer;
		// The wait ends with the stop of the token of this call: the run's, or the subagent's that
		// asks.
		try (RunCancellationBinding.Binding binding = RunCancellationBinding.bind(context.cancellationToken())) {
			answer = store.await(request.getId(), timeout);
		}
		return context instanceof ToolContext toolContext && toolContext.executionHandle().isStopRequested()
			? InteractionAnswer.cancelled()
			: answer;
	}

	private static String cancelledByUser(ResKey label) {
		return "Error: the user cancelled the sign-in at " + quoted(label) + ". Answer without this service, "
			+ "and do not call its tools again in this turn.";
	}

	/**
	 * The given text in the language of the current person, in quotes.
	 */
	static String quoted(ResKey key) {
		return "\"" + text(key) + "\"";
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	/**
	 * Whether the person sees the run in a chat window that can show the card.
	 */
	static boolean hasChat(ToolExecutionContext context) {
		return context.attended() && context instanceof ToolContext toolContext && toolContext.approval().hasChat();
	}

	/**
	 * What the person calls the agent of the run: its display name, else its name.
	 */
	private static ResKey agentLabel(ToolExecutionContext context) {
		String name = context.runInfo().agentName();
		if (name == null) {
			return ResKey.text("");
		}
		AgentDefinition agent = AgentDefinitionQuery.getInstance().findAgentByName(name);
		ResKey displayName = agent == null ? null : agent.displayName();
		return displayName == null ? ResKey.text(name) : displayName;
	}

}
