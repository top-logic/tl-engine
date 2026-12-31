/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;

import com.top_logic.ai.core.agent.AgentDefinition;
import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.InteractionRecorder;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.PersonalService;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.SignInMethod;
import com.top_logic.service.signin.SignInTarget;
import com.top_logic.util.Resources;

/**
 * Asks the person of a run to sign in at a service that the application uses on behalf of the person,
 * and waits for the answer.
 *
 * <p>
 * Only a run that the person sees in a chat window gets a card (see
 * {@link ApprovalCallback#hasChat()}). Every other run - a script, a scheduled task, a call through an
 * endpoint of the application - fails with a sentence that tells the model where the person signs in
 * without a chat. The run waits for the card as long as it waits for an approval.
 * </p>
 *
 * <p>
 * A token or a password never passes here: whoever stores the sign-in ends the request with the response
 * {@link UserInteractionRequest#SIGNED_IN}. Every sentence of this class is a tool result for the
 * model, so none of them holds one.
 * </p>
 *
 * @see ServiceSignInService#signInWithSecret(Person, String, SignInAccount, String)
 * @see ServiceSignInService#startOAuthSignIn(Person, String, SignInAccount, java.util.function.Consumer)
 */
public final class ServiceSignInPrompt {

	/**
	 * The prompt of the application: waits as long as for an approval.
	 */
	public static final ServiceSignInPrompt DEFAULT = new ServiceSignInPrompt(InteractionTimeoutService::approvalTimeout);

	private final Supplier<Duration> _timeout;

	/** Creates a {@link ServiceSignInPrompt} that waits for the person as long as the given timeout. */
	public ServiceSignInPrompt(Supplier<Duration> timeout) {
		_timeout = timeout;
	}

	/**
	 * Asks the person to sign in at the given service, with whichever account.
	 *
	 * @see #signIn(Person, PersonalService, String, ToolExecutionContext)
	 */
	public String signIn(Person person, PersonalService service, ToolExecutionContext context) {
		return signIn(person, service, null, context);
	}

	/**
	 * Asks the person to sign in at the given service and waits until the person signed in or the
	 * wait ended.
	 *
	 * @param person
	 *        The person of the run, <code>null</code> if the run acts for nobody.
	 * @param account
	 *        The account the call needs at a service that takes several, <code>null</code> if any will
	 *        do.
	 * @return <code>null</code> once the person is signed in; otherwise the sentence the call fails
	 *         with, naming the reason.
	 * @throws CancellationException
	 *         If the run was stopped while it waited.
	 */
	public String signIn(Person person, PersonalService service, String account, ToolExecutionContext context) {
		ResKey label = service.label();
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

		SignInMethod signInMethod = ServiceSignInService.getSignInMethod(service);
		if (signInMethod == null) {
			return "Error: " + quoted(label) + " cannot be reached, so the user cannot sign in now. Answer without "
				+ "this service.";
		}
		ResKey agent = agentLabel(context);
		SignInRequest card = new SignInRequest(service.name(), label, ServiceSignInService.getHint(service),
			cardMethod(signInMethod), agent, service.multipleAccounts(), service.sharedAccounts(), account);
		String header = text(I18NConstants.SIGN_IN_HEADER);
		String question = text(I18NConstants.SIGN_IN_QUESTION__AGENT_SERVICE.fill(agent, label));
		UserInteractionRequest request = store.createSignInRequest(card, question, header);
		Logger.info("Sign-in at service '" + service.name() + "' requested (id: " + request.getId() + ").",
			ServiceSignInPrompt.class);
		String interactionId = InteractionRecorder.begin(
			context instanceof ToolContext toolContext ? toolContext.executionHandle() : null,
			InteractionType.SIGN_IN, request.getId(), header, question, service.name());

		Duration timeout = _timeout.get();
		InteractionAnswer answer = await(store, request, timeout, context);
		switch (answer.state()) {
			case RESOLVED:
				if (UserInteractionRequest.SIGNED_IN.equals(answer.response())) {
					// The window stored the sign-in in a commit of its own, which the run would read
					// only from its next turn on.
					context.catchUpWithCommits();
					ServiceSignInService signIns = ServiceSignInService.getInstance();
					if (signIns.isSignedIn(person, service)) {
						InteractionRecorder.resolve(interactionId, InteractionState.RESOLVED,
							UserInteractionRequest.SIGNED_IN);
						return account == null || signIns.isUsable(person, SignInTarget.of(service, account)) ? null
							: "Error: the user signed in at " + quoted(label) + ", but with another account than \""
								+ account + "\". List the accounts and use one of them.";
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
	public static InteractionAnswer await(UserInteractionStore store, UserInteractionRequest request, Duration timeout,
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

	private static String cardMethod(SignInMethod method) {
		return switch (method) {
			case TOKEN -> SignInRequest.METHOD_TOKEN;
			case PASSWORD -> SignInRequest.METHOD_PASSWORD;
			case OAUTH -> SignInRequest.METHOD_OAUTH;
		};
	}

	private static String cancelledByUser(ResKey label) {
		return "Error: the user cancelled the sign-in at " + quoted(label) + ". Answer without this service, "
			+ "and do not call its tools again in this turn.";
	}

	/**
	 * The given text in the language of the current person, in quotes.
	 */
	public static String quoted(ResKey key) {
		return "\"" + text(key) + "\"";
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	/**
	 * Whether the person sees the run in a chat window that can show the card.
	 */
	public static boolean hasChat(ToolExecutionContext context) {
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
