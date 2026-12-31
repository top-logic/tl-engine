/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.net.URI;
import java.util.Map;
import java.util.Set;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.basic.Logger;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ElicitationRequest;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.PendingApproval;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.subagent.SubagentInbox;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.service.signin.OAuthOutcome;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.SignInAccount;

/**
 * What an account does to its chat runs while they work: answering what a run asks, stopping a run,
 * writing to a background subagent and stopping one.
 *
 * <p>
 * A run belongs to its conversation and to the account that started it, not to a window. Each of these is therefore looked up among the runs of <em>this account</em>
 * ({@link PendingInteractionRegistry}), not among the runs of the window the request comes from:
 * a second tab, a reloaded page and a new login all reach a run another window started (#393,
 * #465, #769). A run, a request or a subagent of another account is never found, and answered
 * exactly like one that does not exist, so no answer says which ids exist.
 * </p>
 */
public final class AccountRuns {

	/** The longest message the user may write to a subagent, in characters. */
	public static final int MAX_SUBAGENT_MESSAGE_CHARS = 8000;

	/** The response that approves a tool call once. */
	public static final String APPROVED = "APPROVED";

	/** The response that approves a tool for the rest of the chat. */
	public static final String APPROVED_FOR_SESSION = "APPROVED_FOR_SESSION";

	/** The response that denies a tool call. */
	public static final String REJECTED = "REJECTED";

	/** The responses that fit an approval. */
	private static final Set<String> APPROVAL_RESPONSES = Set.of(APPROVED, APPROVED_FOR_SESSION, REJECTED);

	/**
	 * The way of an answer given in a chat window of the application, see
	 * {@link InteractionAnswer#answeredVia()}.
	 */
	public static final String ANSWERED_IN_CHAT = "chat";

	/**
	 * The person closed a question of an MCP server without a decision, see
	 * {@link #answerElicitation(Person, String, String, Map)}.
	 */
	public static final String ELICITATION_CANCELLED = "cancelled";

	private AccountRuns() {
		// Static utility.
	}

	/**
	 * Hands the user's answer to the run of this account that waits for the given request.
	 *
	 * <p>
	 * The answer ends the request in the store it waits in. Only the first answer counts, whatever
	 * way it comes. The tool of an approval {@link #APPROVED_FOR_SESSION approved for this chat} is
	 * the tool of the request, and it is added to the run's chat before the waiting thread is let
	 * go: ending the request unparks the agent mid-turn, and it may call the next tool before this
	 * call has returned. For a tool whose {@link ApprovalRequest#confirmEveryCall() every call the
	 * user confirms}, that answer approves the one call only. An answer to a sign-in request cancels it, whatever it says: a sign-in is
	 * completed only by {@link #signIn(Person, String, SignInAccount, String)} or by the return from the page of
	 * the service ({@link #startSignIn(Person, String, SignInAccount)}). An answer to a question of an MCP server
	 * is ignored: only {@link #answerElicitation(Person, String, String, Map)} answers it.
	 * </p>
	 *
	 * <p>
	 * Writes no log and tells no window: the run writes the decision into the log, and the listeners
	 * of the store tell the windows of the account that the request ended.
	 * </p>
	 *
	 * @param responder
	 *        The acting account.
	 * @param requestId
	 *        The id of the approval or question.
	 * @param response
	 *        For an approval {@link #APPROVED}, {@link #APPROVED_FOR_SESSION} or {@link #REJECTED}.
	 *        For a question the answer, for a choice the picked labels: any text, also an empty one
	 *        when the user only wrote in their own words.
	 * @param comment
	 *        Why a {@link #REJECTED} call was denied; may be <code>null</code>.
	 * @param ownWords
	 *        What the user typed for a choice question, beside the labels in the response (#679).
	 * @param answeredVia
	 *        The way the answer came: {@link #ANSWERED_IN_CHAT} for a chat window, a name of its own
	 *        for any other way of the application. Must not be empty.
	 * @return Whether this call ended the request. <code>false</code> for a request that ended
	 *         before (answered, timed out, stopped), for a request whose run has ended, and for a
	 *         request of another account alike: the two must not be told apart.
	 * @throws IllegalArgumentException
	 *         If {@code answeredVia} is empty, or if the response does not fit the kind of request:
	 *         anything but the three decisions for an approval, <code>null</code> for a question.
	 *         The request stays open.
	 */
	public static boolean respond(Person responder, String requestId, String response, String comment,
			String ownWords, String answeredVia) {
		if (answeredVia == null || answeredVia.isBlank()) {
			throw new IllegalArgumentException("The way of the answer must not be empty.");
		}
		PendingInteractionRegistry.Waiting run = PendingInteractionRegistry.findWaiting(responder, requestId);
		if (run == null) {
			Logger.info("Ignoring interaction response for request " + requestId
				+ ": no run of this account is waiting for it.", AccountRuns.class);
			return false;
		}
		UserInteractionStore store = run.store();
		PendingApproval approval = store.pendingApproval(requestId);
		if (approval != null) {
			if (response == null || !APPROVAL_RESPONSES.contains(response)) {
				throw new IllegalArgumentException(
					"Not a decision on approval " + requestId + ": " + response);
			}
			if (approval.request().confirmEveryCall() && APPROVED_FOR_SESSION.equals(response)) {
				// The answer reaches no further than the question: this one call.
				return respond(responder, requestId, APPROVED, comment, ownWords, answeredVia);
			}
		} else {
			UserInteractionRequest question = store.pendingRequest(requestId);
			if (question == null) {
				return ignoreEnded(requestId);
			}
			if (question.getSignIn() != null) {
				return store.end(requestId, InteractionAnswer.cancelled(), null) || ignoreEnded(requestId);
			}
			if (question.getElicitation() != null) {
				Logger.info("Ignoring interaction response for request " + requestId
					+ ": only the person answers it, in its card.", AccountRuns.class);
				return false;
			}
			if (response == null) {
				throw new IllegalArgumentException("No answer to question " + requestId + ".");
			}
		}

		Runnable beforeRelease = () -> {
			// Into the run's own chat, not the answering window's nor the one its own window shows by
			// now: that chat's next runs are given the set. A subagent whose window has ended has no
			// such set any more.
			if (approval != null && APPROVED_FOR_SESSION.equals(response) && run.chat() != null) {
				run.chat().addApprovedTool(approval.request().toolName());
			}
		};
		if (!store.end(requestId, InteractionAnswer.resolved(response, comment, ownWords, answeredVia),
			beforeRelease)) {
			return ignoreEnded(requestId);
		}
		return true;
	}

	/**
	 * Signs the account in with a token or a password at the service of the sign-in request a run of the
	 * account waits for, and lets the run go on.
	 *
	 * <p>
	 * A refused token or password leaves the request waiting, so that the person can enter another one. The
	 * listeners of the store tell the windows of the account that the request ended.
	 * </p>
	 *
	 * @param person
	 *        The acting account.
	 * @param requestId
	 *        The id of the sign-in request.
	 * @param account
	 *        The account at the service the person entered, {@link SignInAccount#NONE} for a service
	 *        that takes one account of a person only.
	 * @param secret
	 *        The token or the password the person entered. It goes into no log line and no answer.
	 * @return What came of it. A request of another account is {@link SignInStatus#IGNORED}, exactly
	 *         like one that does not exist.
	 * @see ServiceSignInService#signInWithSecret(Person, String, SignInAccount, String)
	 */
	public static SignInStatus signIn(Person person, String requestId, SignInAccount account, String secret) {
		if (requestId == null || !ServiceSignInService.Module.INSTANCE.isActive()) {
			return SignInStatus.IGNORED;
		}
		PendingInteractionRegistry.Waiting run = PendingInteractionRegistry.findWaiting(person, requestId);
		UserInteractionRequest request = run == null ? null : run.store().pendingRequest(requestId);
		SignInRequest signIn = request == null ? null : request.getSignIn();
		if (signIn == null) {
			Logger.info("Ignoring sign-in for request " + requestId
				+ ": no run of this account is waiting for such a request.", AccountRuns.class);
			return SignInStatus.IGNORED;
		}
		switch (ServiceSignInService.getInstance().signInWithSecret(person, signIn.service(), account, secret)) {
			case REJECTED:
				return SignInStatus.REJECTED;
			case FAILED:
				return SignInStatus.FAILED;
			case ACCEPTED:
				run.store().end(requestId, signedIn(), null);
				return SignInStatus.SIGNED_IN;
		}
		throw new IllegalStateException("Unknown answer of the service.");
	}

	/**
	 * Starts the sign-in with OAuth at the service of the sign-in request a run of the account
	 * waits for.
	 *
	 * <p>
	 * The return from the page of the service answers the request. A run that stopped waiting
	 * meanwhile is left alone; the sign-in stays for its next call.
	 * </p>
	 *
	 * @param person
	 *        The acting account.
	 * @param requestId
	 *        The id of the sign-in request.
	 * @param account
	 *        The account at the service the person entered, {@link SignInAccount#NONE} for a service
	 *        that takes one account of a person only.
	 * @return What came of it. A request of another account is {@link SignInStart#IGNORED}, exactly
	 *         like one that does not exist, or one whose sign-in takes a token or a password.
	 * @see ServiceSignInService#startOAuthSignIn(Person, String, SignInAccount, java.util.function.Consumer)
	 */
	public static SignInStart startSignIn(Person person, String requestId, SignInAccount account) {
		if (requestId == null || !ServiceSignInService.Module.INSTANCE.isActive()) {
			return SignInStart.IGNORED;
		}
		PendingInteractionRegistry.Waiting run = PendingInteractionRegistry.findWaiting(person, requestId);
		UserInteractionRequest request = run == null ? null : run.store().pendingRequest(requestId);
		SignInRequest signIn = request == null ? null : request.getSignIn();
		if (signIn == null || !SignInRequest.METHOD_OAUTH.equals(signIn.method())) {
			Logger.info("Ignoring the start of a sign-in for request " + requestId
				+ ": no run of this account is waiting for such a request.", AccountRuns.class);
			return SignInStart.IGNORED;
		}
		URI page;
		try {
			page = ServiceSignInService.getInstance().startOAuthSignIn(person, signIn.service(), account,
				outcome -> returned(run, requestId, outcome));
		} catch (I18NRuntimeException ex) {
			Logger.warn("Could not start the sign-in at service '" + signIn.service() + "' for request "
				+ requestId + ": " + ex.getMessage(), AccountRuns.class);
			return new SignInStart(null, ex.getErrorKey());
		}
		return new SignInStart(page, null);
	}

	/**
	 * Hands the decision of the person about a question of an MCP server to the run of the account
	 * that waits for it.
	 *
	 * <p>
	 * Values that are no answer leave the question open, so that the person can correct them. The
	 * caller makes sure that the browser of the person sends the decision.
	 * </p>
	 *
	 * @param person
	 *        The acting account.
	 * @param requestId
	 *        The id of the request.
	 * @param response
	 *        {@link ElicitationRequest#ACCEPTED}, {@link ElicitationRequest#DECLINED}, or
	 *        {@link #ELICITATION_CANCELLED}.
	 * @param values
	 *        The values the person entered, by the names of the fields; <code>null</code> for none.
	 *        They go into no log line and no answer.
	 * @return What came of it. A request of another account is
	 *         {@link ElicitationOutcome#IGNORED}, exactly like one that does not exist.
	 * @throws IllegalArgumentException
	 *         If the response is none of the three. The question stays open.
	 */
	public static ElicitationOutcome answerElicitation(Person person, String requestId, String response,
			Map<String, ?> values) {
		PendingInteractionRegistry.Waiting run =
			requestId == null ? null : PendingInteractionRegistry.findWaiting(person, requestId);
		UserInteractionRequest request = run == null ? null : run.store().pendingRequest(requestId);
		ElicitationRequest elicitation = request == null ? null : request.getElicitation();
		if (elicitation == null) {
			Logger.info("Ignoring answer to question " + requestId
				+ ": no run of this account is waiting for such a request.", AccountRuns.class);
			return ElicitationOutcome.IGNORED;
		}
		InteractionAnswer answer;
		Runnable beforeRelease;
		switch (response == null ? "" : response) {
			case ElicitationRequest.ACCEPTED: {
				Map<String, ?> entered = values == null ? Map.of() : values;
				Map<String, ResKey> problems = elicitation.check(entered);
				if (!problems.isEmpty()) {
					return new ElicitationOutcome(false, problems);
				}
				answer = InteractionAnswer.resolved(response, null, null, ANSWERED_IN_CHAT);
				beforeRelease = () -> elicitation.accept(entered);
				break;
			}
			case ElicitationRequest.DECLINED:
				answer = InteractionAnswer.resolved(response, null, null, ANSWERED_IN_CHAT);
				beforeRelease = elicitation::decline;
				break;
			case ELICITATION_CANCELLED:
				answer = InteractionAnswer.cancelled();
				beforeRelease = null;
				break;
			default:
				throw new IllegalArgumentException("Not a decision on question " + requestId + ".");
		}
		return run.store().end(requestId, answer, beforeRelease) || ignoreEnded(requestId)
			? ElicitationOutcome.ENDED
			: ElicitationOutcome.IGNORED;
	}

	/**
	 * What came of the answer to a question of an MCP server.
	 *
	 * @param ended
	 *        Whether the answer ended the question.
	 * @param problems
	 *        What is wrong with the values, by the names of the fields. The question stays open.
	 *
	 * @implNote The answer of {@link AccountRuns#answerElicitation(Person, String, String, Map)}.
	 */
	public record ElicitationOutcome(boolean ended, Map<String, ResKey> problems) {

		/** The run got the answer. */
		public static final ElicitationOutcome ENDED = new ElicitationOutcome(true, Map.of());

		/** No run of the account waits for such a request. */
		public static final ElicitationOutcome IGNORED = new ElicitationOutcome(false, Map.of());

	}

	/**
	 * Ends the given sign-in request, once the browser returned from the page of the service: with
	 * a sign-in the run goes on, without one the request is cancelled.
	 */
	private static void returned(PendingInteractionRegistry.Waiting run, String requestId, OAuthOutcome outcome) {
		InteractionAnswer answer =
			outcome == OAuthOutcome.SIGNED_IN ? signedIn() : InteractionAnswer.cancelled();
		if (!run.store().end(requestId, answer, null)) {
			Logger.info("Returned from the sign-in for request " + requestId + " with " + outcome
				+ ", but no run waits for it any more.", AccountRuns.class);
		}
	}

	private static InteractionAnswer signedIn() {
		return InteractionAnswer.resolved(UserInteractionRequest.SIGNED_IN, null, null, ANSWERED_IN_CHAT);
	}

	/**
	 * What came of the start of a sign-in at the page of a service.
	 *
	 * @param page
	 *        The address of the page of the service, which the browser of the person opens;
	 *        <code>null</code> unless the sign-in started.
	 * @param failure
	 *        Why the sign-in did not start, e.g. the authorization server cannot be reached;
	 *        <code>null</code> unless it failed.
	 *
	 * @implNote The answer of {@link AccountRuns#startSignIn(Person, String, SignInAccount)}.
	 */
	public record SignInStart(URI page, ResKey failure) {

		/** No run of the account waits for such a request. */
		public static final SignInStart IGNORED = new SignInStart(null, null);

		@Override
		public String toString() {
			// Without the address, which holds the state of the login.
			return "SignInStart(started=" + (page != null) + ", failure=" + failure + ")";
		}
	}

	/**
	 * What came of a sign-in at a service that a running agent asked for.
	 *
	 * @implNote The answer of {@link AccountRuns#signIn(Person, String, SignInAccount, String)}.
	 */
	public enum SignInStatus {
		/** The token is stored, and the run goes on. */
		SIGNED_IN,

		/** The server refused the token. Nothing is stored, and the run still waits. */
		REJECTED,

		/** The server gave no answer. Nothing is stored, and the run still waits. */
		FAILED,

		/** No run of the account waits for such a request. */
		IGNORED;
	}

	private static boolean ignoreEnded(String requestId) {
		Logger.info("Ignoring interaction response for request " + requestId
			+ ": it ended before this answer came.", AccountRuns.class);
		return false;
	}

	/**
	 * Stops the run of the given chat of this account, wherever it was started.
	 *
	 * <p>
	 * A chat that is named is looked up among the runs of this account
	 * ({@link PendingInteractionRegistry#findBySession}), which is what makes the stop hit the chat
	 * the user is looking at rather than whatever else the asking window happens to be running. A
	 * stop that names no chat stops what the asking window runs: the stop button is the way out of a
	 * run that is going wrong, and must not start refusing requests.
	 * </p>
	 *
	 * <p>
	 * The run's subagents are cancelled with it, so that the work it spawned does not go on in the
	 * background; their cancellation also ends a subagent's wait on a question. Cooperative
	 * cancellation only, never an interrupt of the agent thread: that thread may be reading the
	 * database, and an interrupt during a read closes H2's file for the whole application.
	 * </p>
	 *
	 * @param shown
	 *        The conversation the stop was pressed in; <code>null</code> for none.
	 * @param owner
	 *        The acting account.
	 * @param sessionId
	 *        The chat to stop; <code>null</code> for the run of the shown conversation.
	 * @return Whether a run was stopped; <code>false</code> for a chat of another account, a chat
	 *         that does not exist and a chat with no run alike.
	 */
	public static boolean cancel(ConversationRuntime shown, Person owner, String sessionId) {
		ChatProcessor.AIProcessingState state = shown == null ? null : shown.run();
		if (sessionId != null) {
			PendingInteractionRegistry.PendingRun run = PendingInteractionRegistry.findBySession(owner, sessionId);
			if (run != null) {
				state = run.state();
			} else if (state != null && !sessionId.equals(state.getSessionId())) {
				// The shown conversation runs something, but not the chat the user pressed stop in -
				// and the account has no run there. Stopping the other one would stop a chat the user is not
				// even looking at.
				state = null;
			}
		}
		if (state == null) {
			return false;
		}

		ConversationRuntime runtime = state.getRuntime();
		(runtime != null ? runtime : shown).cancelRun(state);
		return true;
	}

	/** What became of a message the user wrote to a subagent. */
	public enum SubagentMessageStatus {
		/** The subagent reads it at the start of its next turn. */
		SENT("sent"),

		/** The subagent has ended and reads no more messages. */
		ENDED("ended"),

		/** There is no such subagent in a chat of this account. */
		UNKNOWN("unknown"),

		/** There was no text. */
		EMPTY("empty");

		private final String _code;

		SubagentMessageStatus(String code) {
			_code = code;
		}

		/** The status as the browser reads it. */
		public String code() {
			return _code;
		}
	}

	/**
	 * What the user's message to a subagent came to.
	 *
	 * @param status
	 *        What became of the message.
	 * @param messageId
	 *        The id of the message, empty unless it was {@link SubagentMessageStatus#SENT}; the frame
	 *        that says it was read names it.
	 */
	public record SubagentMessage(SubagentMessageStatus status, String messageId) {
		// Pure data.
	}

	/**
	 * Leaves the user's message in the inbox of one background subagent, which {@code send_to_subagent}
	 * fills too; the subagent reads it at the start of its next turn.
	 *
	 * @param shown
	 *        The conversation the message was written in; names the chat when {@code sessionId}
	 *        names none.
	 * @param person
	 *        The acting account.
	 * @param sessionId
	 *        The chat whose lead started the subagent.
	 * @param subagentId
	 *        The subagent's id.
	 * @param parentToolCallId
	 *        The lead's call that started it, which tells it from a namesake.
	 * @param text
	 *        What the user wrote; cut to {@link #MAX_SUBAGENT_MESSAGE_CHARS}.
	 */
	public static SubagentMessage messageSubagent(ConversationRuntime shown, Person person, String sessionId,
			String subagentId, String parentToolCallId, String text) {
		String message = text == null ? "" : text.strip();
		if (message.isEmpty()) {
			return new SubagentMessage(SubagentMessageStatus.EMPTY, "");
		}
		if (message.length() > MAX_SUBAGENT_MESSAGE_CHARS) {
			message = message.substring(0, MAX_SUBAGENT_MESSAGE_CHARS);
		}
		SubagentJob job = findOwnedSubagent(shown, person, sessionId, subagentId, parentToolCallId);
		if (job == null) {
			return new SubagentMessage(SubagentMessageStatus.UNKNOWN, "");
		}
		SubagentInbox.Message posted = SubagentInbox.Message.of(SubagentInbox.Sender.USER, message);
		if (job.status().isTerminal() || !job.inbox().post(posted)) {
			return new SubagentMessage(SubagentMessageStatus.ENDED, "");
		}
		return new SubagentMessage(SubagentMessageStatus.SENT, posted.id());
	}

	/**
	 * Stops one background subagent, from its card or from the panel above the composer.
	 *
	 * @return Whether a running subagent was stopped; <code>false</code> for one of another account
	 *         and an unknown one alike.
	 * @see #messageSubagent(ConversationRuntime, Person, String, String, String, String)
	 */
	public static boolean cancelSubagent(ConversationRuntime shown, Person person, String sessionId,
			String subagentId, String parentToolCallId) {
		SubagentJob job = findOwnedSubagent(shown, person, sessionId, subagentId, parentToolCallId);
		if (job == null || job.status().isTerminal()) {
			return false;
		}
		job.cancellationToken().cancel();
		return true;
	}

	/**
	 * The subagent named, found in the named chat, whichever window started it; without a chat
	 * named, in the shown chat. The account must be allowed to write that chat.
	 *
	 * @return The subagent, or <code>null</code> when there is no account, no such chat this account
	 *         may write, or no such subagent in it.
	 */
	private static SubagentJob findOwnedSubagent(ConversationRuntime shown, Person person, String sessionId,
			String subagentId, String parentToolCallId) {
		if (person == null || subagentId == null) {
			return null;
		}
		String chat = sessionId == null || sessionId.isBlank() ? (shown == null ? null : shown.sessionId())
			: sessionId.trim();
		if (chat == null
			|| ChatHistoryService.findAccessibleSession(chat, person, SimpleBoundCommandGroup.WRITE) == null) {
			return null;
		}
		return findSubagent(chat, subagentId, parentToolCallId);
	}

	/**
	 * The background subagent of the given id in the given chat, whichever window started it.
	 *
	 * @param sessionId
	 *        The chat whose lead started the subagent; <code>null</code> finds nothing.
	 * @param subagentId
	 *        The subagent's id; <code>null</code> finds nothing.
	 * @param parentToolCallId
	 *        The lead's call that started it, which tells it from a namesake; <code>null</code> or
	 *        empty for any call.
	 * @return The subagent, or <code>null</code>.
	 */
	public static SubagentJob findSubagent(String sessionId, String subagentId, String parentToolCallId) {
		if (sessionId == null || subagentId == null) {
			return null;
		}
		boolean anyCall = parentToolCallId == null || parentToolCallId.isEmpty();
		for (SubagentJobRegistry registry : SubagentRegistries.ofConversation(sessionId)) {
			SubagentJob job = registry.get(subagentId);
			if (job != null && (anyCall || parentToolCallId.equals(job.parentToolCallId()))) {
				return job;
			}
		}
		return null;
	}
}
