/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.net.URI;


import com.top_logic.ai.chat.api.messages.InteractionResolvedEvent;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatSessionManager;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.basic.Logger;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.subagent.SubagentInbox;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.mcp.McpServerRegistry;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.Part;

/**
 * What an account does to its chat runs while they work: answering what a run asks, stopping a run,
 * writing to a background subagent and stopping one.
 *
 * <p>
 * A run's state hangs on the tracker of the browser window that started it, but the run belongs to
 * the account. Each of these is therefore looked up among the runs of <em>this account</em>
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

	/** Separates the user's comment from {@link #REJECTED} in what the waiting run receives. */
	private static final String COMMENT_SEPARATOR = ":";

	private AccountRuns() {
		// Static utility.
	}

	/**
	 * Hands the user's answer to the run of this account that waits for the given request.
	 *
	 * <p>
	 * Everything the decision changes is written before the waiting thread is let go: resolving the
	 * future unparks the agent mid-turn, and it may call the next tool before this call has returned.
	 * A tool approved "for this session" that the run learns of only afterwards would be asked about
	 * again. The account's other windows that listed the request are told it was answered; the run's
	 * own window hears that from the run. An answer to a sign-in cancels it, and the run sends no
	 * news of that to its window: so every window of the account is told, the run's own included,
	 * except the answering window, which closed the card itself.
	 * </p>
	 *
	 * @param window
	 *        The tracker of the conversation the answer was given in.
	 * @param responder
	 *        The acting account.
	 * @param requestId
	 *        The id of the approval or question.
	 * @param response
	 *        {@link #APPROVED}, {@link #APPROVED_FOR_SESSION}, {@link #REJECTED}, or the answer to a
	 *        question.
	 * @param toolName
	 *        The tool an {@link #APPROVED_FOR_SESSION} approves for the run's chat.
	 * @param comment
	 *        Why a {@link #REJECTED} call was denied; may be <code>null</code>.
	 * @param ownWords
	 *        What the user typed for a choice question, beside the labels in the response (#679).
	 * @return Whether a run of the account was waiting for the request. <code>false</code> for a
	 *         late answer to a request whose run already ended - cancelled, timed out - and for a
	 *         request of another account alike: the user must not see a failure for answering a
	 *         question the system already tore down, and the two must not be told apart.
	 */
	public static boolean respond(TaskProgressTracker window, Person responder, String requestId,
			String response, String toolName, String comment, String ownWords) {
		if (requestId == null || response == null) {
			return false;
		}
		PendingInteractionRegistry.Waiting run = PendingInteractionRegistry.findWaiting(responder, requestId);
		if (run == null) {
			Logger.info("Ignoring interaction response for request " + requestId
				+ ": no run of this account is waiting for it.", AccountRuns.class);
			return false;
		}
		UserInteractionStore store = run.store();

		UserInteractionRequest pending = store.pendingRequest(requestId);
		if (pending != null && pending.getSignIn() != null) {
			// A sign-in is completed only by signIn(...), with a token the server accepted, or by the
			// return from the page of the service (startSignIn(...)). An answer here cancels it,
			// whatever it says.
			store.resolve(requestId, UserInteractionRequest.CANCELLED);
			notifyInteractionResolved(responder, window, requestId, UserInteractionRequest.CANCELLED);
			return true;
		}

		// The rejection comment travels in the response, so the approval callback receives it.
		String resolvedResponse = response;
		if (REJECTED.equals(response) && comment != null && !comment.isEmpty()) {
			resolvedResponse = REJECTED + COMMENT_SEPARATOR + comment;
		}

		ConversationLogListener logListener = run.logListener();
		if (logListener != null) {
			if (APPROVED_FOR_SESSION.equals(response)) {
				logListener.resolveApproval(requestId, Part.ApprovalDecision.APPROVED_FOR_SESSION, null);
			} else if (resolvedResponse.startsWith(REJECTED)) {
				logListener.resolveApproval(requestId, Part.ApprovalDecision.DENIED, comment);
			} else {
				logListener.resolveApproval(requestId, Part.ApprovalDecision.APPROVED, null);
			}
		}

		// Into the run's own chat, not the answering window's nor the one its own window shows by
		// now: that chat's next runs are given the set. A subagent whose window has ended has no such
		// set any more.
		if (APPROVED_FOR_SESSION.equals(response) && toolName != null && !toolName.isEmpty()
			&& run.chat() != null) {
			run.chat().addApprovedTool(toolName);
		}

		store.resolve(requestId, resolvedResponse, ownWords);

		notifyInteractionResolved(responder, run.tracker(), requestId, resolvedResponse);
		return true;
	}

	/**
	 * Signs the account in at the MCP server of the sign-in request a run of the account waits for,
	 * and lets the run go on.
	 *
	 * <p>
	 * The server is the one the waiting request names. The token is tested with one request to the
	 * server and stored only if the server accepts it (see
	 * {@link McpServerRegistry#signInWithToken(Person, String, String)}); a refused token leaves the
	 * request waiting, so that the person can enter another one. Every window of the account that
	 * listed the request is told it was answered, the run's own included: the run sends no news of
	 * the sign-in to its window. Only the window that sent the token is left out, because it closed
	 * the card itself.
	 * </p>
	 *
	 * @param window
	 *        The tracker of the conversation the token was entered in.
	 * @param person
	 *        The acting account.
	 * @param requestId
	 *        The id of the sign-in request.
	 * @param token
	 *        The token the person entered. It goes into no log line and no answer.
	 * @return What came of it. A request of another account is {@link SignInStatus#IGNORED}, exactly
	 *         like one that does not exist.
	 */
	public static SignInStatus signIn(TaskProgressTracker window, Person person, String requestId, String token) {
		if (requestId == null || !McpServerRegistry.Module.INSTANCE.isActive()) {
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
		switch (McpServerRegistry.getInstance().signInWithToken(person, signIn.server(), token)) {
			case REJECTED:
				return SignInStatus.REJECTED;
			case FAILED:
				return SignInStatus.FAILED;
			case ACCEPTED:
				run.store().resolve(requestId, UserInteractionRequest.SIGNED_IN);
				notifyInteractionResolved(person, window, requestId, UserInteractionRequest.SIGNED_IN);
				return SignInStatus.SIGNED_IN;
		}
		throw new IllegalStateException("Unknown answer of the token check.");
	}

	/**
	 * Starts the sign-in with OAuth at the MCP server of the sign-in request a run of the account
	 * waits for.
	 *
	 * <p>
	 * The server is the one the waiting request names. The returned address is the page of the
	 * service, which the browser of the person opens in a window of its own. Once the person signed
	 * in there, the service sends the browser back to the application, which stores the sign-in and
	 * then answers the request: the run goes on, and every window of the account that listed the
	 * request is told it was answered. The run's own window is among them, because no window sent
	 * this answer. A person who refuses at the service cancels the request the same way. A failed
	 * sign-in leaves the request waiting, so that the person can try again. A run that stopped
	 * waiting meanwhile is left alone; the sign-in stays for its next call.
	 * </p>
	 *
	 * @param person
	 *        The acting account.
	 * @param requestId
	 *        The id of the sign-in request.
	 * @return What came of it. A request of another account is {@link SignInStart#IGNORED}, exactly
	 *         like one that does not exist, or one whose sign-in takes a token.
	 */
	public static SignInStart startSignIn(Person person, String requestId) {
		if (requestId == null || !McpServerRegistry.Module.INSTANCE.isActive()) {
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
			page = McpServerRegistry.getInstance().startOAuthSignIn(person, signIn.server(),
				response -> returned(person, run, requestId, response));
		} catch (I18NRuntimeException ex) {
			Logger.warn("Could not start the sign-in at MCP server '" + signIn.server() + "' for request "
				+ requestId + ": " + ex.getMessage(), AccountRuns.class);
			return new SignInStart(null, ex.getErrorKey());
		}
		return new SignInStart(page, null);
	}

	/**
	 * Lets the run go on that waits for the given sign-in request, once the browser returned from
	 * the page of the service with the sign-in stored or refused.
	 *
	 * <p>
	 * Every window of the account is told, the run's own included: the card there waits for this
	 * news, and unlike an approval the run sends no answer of its own to that window.
	 * </p>
	 */
	private static void returned(Person person, PendingInteractionRegistry.Waiting run, String requestId,
			String response) {
		if (run.store().pendingRequest(requestId) == null) {
			Logger.info("Returned from the sign-in for request " + requestId + " with " + response
				+ ", but no run waits for it any more.", AccountRuns.class);
			return;
		}
		run.store().resolve(requestId, response);
		notifyInteractionResolved(person, null, requestId, response);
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
	 * @implNote The answer of {@link AccountRuns#startSignIn(Person, String)}.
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
	 * @implNote The answer of {@link AccountRuns#signIn(TaskProgressTracker, Person, String, String)}.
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

	/**
	 * Tells the account's chat windows that a request they may be showing has been answered.
	 *
	 * <p>
	 * Best effort, and deliberately silent about failures: the answer has already reached the run,
	 * and a window that misses this frame shows a stale card until it next lists what is pending.
	 * </p>
	 *
	 * @param knowingWindow
	 *        The window to leave out, because it learns of the answer otherwise; <code>null</code>
	 *        to tell every window.
	 */
	private static void notifyInteractionResolved(Person responder, TaskProgressTracker knowingWindow,
			String requestId, String outcome) {
		InteractionResolvedEvent event = InteractionResolvedEvent.create()
			.setRequestId(requestId)
			.setOutcome(outcome);
		for (ChatEventHandler handler : ChatEventHandlerRegistry.findOthers(responder, knowingWindow)) {
			try {
				handler.sendInteractionResolved(event);
			} catch (RuntimeException ex) {
				Logger.info("Could not tell a window that interaction " + requestId
					+ " was answered: " + ex.getMessage(), AccountRuns.class);
			}
		}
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
	 * @param window
	 *        The tracker of the conversation the stop was pressed in.
	 * @param owner
	 *        The acting account.
	 * @param sessionId
	 *        The chat to stop; <code>null</code> for the run of the asking window.
	 * @return Whether a run was stopped; <code>false</code> for a chat of another account, a chat
	 *         that does not exist and a chat with no run alike.
	 */
	public static boolean cancel(TaskProgressTracker window, Person owner, String sessionId) {
		ChatProcessor.AIProcessingState state = window.getAnyActiveProcessingState();
		TaskProgressTracker runWindow = window;
		if (sessionId != null) {
			PendingInteractionRegistry.PendingRun run = PendingInteractionRegistry.findBySession(owner, sessionId);
			if (run != null) {
				state = run.state();
				runWindow = run.tracker();
			} else if (state != null && !sessionId.equals(state.getSessionId())) {
				// This window runs something, but not the chat the user pressed stop in - and the
				// account has no run there. Stopping the other one would stop a chat the user is not
				// even looking at.
				state = null;
			}
		}
		if (state == null) {
			return false;
		}

		runWindow.cancelRun(state);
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
	 * @param window
	 *        The tracker of the conversation the message was written in; names the chat when
	 *        {@code sessionId} names none.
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
	public static SubagentMessage messageSubagent(TaskProgressTracker window, Person person, String sessionId,
			String subagentId, String parentToolCallId, String text) {
		String message = text == null ? "" : text.strip();
		if (message.isEmpty()) {
			return new SubagentMessage(SubagentMessageStatus.EMPTY, "");
		}
		if (message.length() > MAX_SUBAGENT_MESSAGE_CHARS) {
			message = message.substring(0, MAX_SUBAGENT_MESSAGE_CHARS);
		}
		SubagentJob job = findOwnedSubagent(window, person, sessionId, subagentId, parentToolCallId);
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
	 * @see #messageSubagent(TaskProgressTracker, Person, String, String, String, String)
	 */
	public static boolean cancelSubagent(TaskProgressTracker window, Person person, String sessionId,
			String subagentId, String parentToolCallId) {
		SubagentJob job = findOwnedSubagent(window, person, sessionId, subagentId, parentToolCallId);
		if (job == null || job.status().isTerminal()) {
			return false;
		}
		job.cancellationToken().cancel();
		return true;
	}

	/**
	 * The subagent named, found in the named chat, whichever window started it; without a chat
	 * named, in the chat the window shows. The account must be allowed to write that chat.
	 *
	 * @return The subagent, or <code>null</code> when there is no account, no such chat this account
	 *         may write, or no such subagent in it.
	 */
	private static SubagentJob findOwnedSubagent(TaskProgressTracker window, Person person, String sessionId,
			String subagentId, String parentToolCallId) {
		if (person == null || subagentId == null) {
			return null;
		}
		String chat = sessionId == null || sessionId.isBlank() ? window.getActiveSessionId() : sessionId.trim();
		if (chat == null
			|| ChatHistoryService.findAccessibleSession(chat, person, SimpleBoundCommandGroup.WRITE) == null) {
			return null;
		}
		return ChatSessionManager.findSubagent(chat, subagentId, parentToolCallId);
	}
}
