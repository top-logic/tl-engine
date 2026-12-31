/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.basic.Logger;

/**
 * Session-scoped store for the interactions an agent run is waiting on.
 *
 * <p>
 * Holds two kinds, both discoverable and both answered through
 * {@link #end(String, InteractionAnswer, Runnable)}: questions the agent asked
 * ({@link #getPendingRequests()}) and tool approvals it needs ({@link #getPendingApprovals()}).
 * The store is the only place that knows which requests are open and how each one ended: the
 * asking thread waits in {@link #await(String, Duration)}, and an answer, the timeout and the stop
 * of the asking run all end a request through the same {@link #end(String, InteractionAnswer,
 * Runnable) end}, of which only the first counts. An ended request is forgotten; its
 * {@link InteractionListener listeners} have been told how it ended.
 * </p>
 *
 * <p>
 * Thread-safe: the agent thread creates requests, the servlet thread answers them.
 * Generalizes the former {@code ApprovalStore} to support all interaction types.
 * </p>
 *
 * <p>
 * A background subagent asks through a store of its own, which lives as long as the subagent rather
 * than as long as the turn that started it, and which names it as the {@link #asker()} of everything
 * it asks.
 * </p>
 */
public class UserInteractionStore {

	private final Map<String, UserInteractionRequest> _pending = new ConcurrentHashMap<>();
	private final Map<String, PendingApproval> _approvals = new ConcurrentHashMap<>();

	/**
	 * The answer of every request whose asker has not yet taken it in {@link #await(String, Duration)}.
	 *
	 * <p>
	 * Outlives the request in {@link #_pending} or {@link #_approvals}: an answer can come before the
	 * asker starts to wait.
	 * </p>
	 */
	private final Map<String, CompletableFuture<InteractionAnswer>> _answers = new ConcurrentHashMap<>();

	private final List<InteractionListener> _listeners = new CopyOnWriteArrayList<>();
	private final AtomicInteger _nextId = new AtomicInteger(1);
	private final String _storeId = UUID.randomUUID().toString().substring(0, 8);
	private final InteractionAsker _asker;

	/** Creates a store for the run the user started. */
	public UserInteractionStore() {
		this(null);
	}

	/**
	 * Creates a store whose every request names who asks.
	 *
	 * @param asker
	 *        The background subagent asking through this store, or <code>null</code> for the run the
	 *        user started.
	 */
	public UserInteractionStore(InteractionAsker asker) {
		_asker = asker;
	}

	/**
	 * The background subagent asking through this store, or <code>null</code> when it is the run the
	 * user started.
	 *
	 * @see UserInteractionRequest#getAskedBy()
	 */
	public InteractionAsker asker() {
		return _asker;
	}

	/**
	 * Tells the given listener of every request asked and ended from now on.
	 *
	 * @see InteractionListener
	 */
	public void addListener(InteractionListener listener) {
		_listeners.add(listener);
	}

	/**
	 * Stops telling the given listener.
	 *
	 * @see #addListener(InteractionListener)
	 */
	public void removeListener(InteractionListener listener) {
		_listeners.remove(listener);
	}

	/**
	 * Creates a new pending interaction request.
	 *
	 * <p>
	 * The caller waits for its end in {@link #await(String, Duration)}.
	 * </p>
	 *
	 * @param question    The question to present.
	 * @param header      Short label.
	 * @param type        Interaction type: "text" or "choice".
	 * @param options     For "choice": the options to pick from; empty for other types.
	 * @param multiSelect For "choice": whether multiple selections are allowed.
	 * @return The created request, already open for an answer.
	 */
	public UserInteractionRequest createRequest(String question, String header, String type,
			List<InteractionOption> options, boolean multiSelect) {
		return open(new UserInteractionRequest(
			newId(), question, header, type, options, multiSelect, System.currentTimeMillis(), _asker));
	}

	/**
	 * Creates a new pending request that asks the person to sign in at an MCP server.
	 *
	 * <p>
	 * It ends with the {@link InteractionAnswer#response() response}
	 * {@link UserInteractionRequest#SIGNED_IN} once a sign-in is stored, and as
	 * {@link InteractionAnswer#cancelled()} when the person cancels. The caller waits for its end in
	 * {@link #await(String, Duration)}.
	 * </p>
	 *
	 * @param question
	 *        The request as a sentence, for the record of the interaction.
	 * @return The created request, already open for an answer.
	 */
	public UserInteractionRequest createSignInRequest(SignInRequest signIn, String question, String header) {
		return open(UserInteractionRequest.signIn(newId(), signIn, question, header,
			System.currentTimeMillis(), _asker));
	}

	/**
	 * Creates a new pending request that shows the person a question of an MCP server.
	 *
	 * <p>
	 * It ends through {@link ElicitationRequest#accept(Map)} or {@link ElicitationRequest#decline()},
	 * and as {@link InteractionAnswer#cancelled()} when the person cancels. The caller waits for its
	 * end in {@link #await(String, Duration)}.
	 * </p>
	 *
	 * @return The created request, already open for an answer.
	 */
	public UserInteractionRequest createElicitation(ElicitationRequest elicitation, String header) {
		return open(UserInteractionRequest.elicitation(newId(), elicitation, header, System.currentTimeMillis(),
			_asker));
	}

	private String newId() {
		return "interaction-" + _storeId + "-" + _nextId.getAndIncrement();
	}

	private UserInteractionRequest open(UserInteractionRequest request) {
		String id = request.getId();
		_answers.put(id, new CompletableFuture<>());
		_pending.put(id, request);
		notifyListeners(listener -> listener.questionAsked(request), id);
		return request;
	}

	/**
	 * Registers a pending approval the agent thread is about to wait for.
	 *
	 * <p>
	 * Used by the {@link ApprovalCallback} bridge: the agent loop generates the approval request
	 * ID and emits it as an
	 * {@link com.top_logic.ai.core.agent.event.AgentEvent.ApprovalRequired} event, then the
	 * callback registers the approval under that same ID so the UI can answer it when the user
	 * responds. Registering the whole {@link ApprovalRequest} - not just its ID - is what makes
	 * the approval discoverable through {@link #getPendingApprovals()} by a UI that never saw
	 * that event.
	 * </p>
	 *
	 * <p>
	 * The caller waits for its end in {@link #await(String, Duration)}.
	 * </p>
	 *
	 * @param request The approval to register. Its {@link ApprovalRequest#approvalRequestId()} is
	 *                the ID {@link #end(String, InteractionAnswer, Runnable)} expects.
	 * @return The registered approval, already open for an answer.
	 */
	public PendingApproval registerApproval(ApprovalRequest request) {
		String id = request.approvalRequestId();
		PendingApproval approval = new PendingApproval(request, System.currentTimeMillis(), _asker);
		_answers.put(id, new CompletableFuture<>());
		_approvals.put(id, approval);
		notifyListeners(listener -> listener.approvalAsked(approval), id);
		return approval;
	}

	/**
	 * Ends an open request.
	 *
	 * <p>
	 * Takes the request out of the open ones, runs the given action, tells the
	 * {@link InteractionListener listeners}, and then lets the waiting run go. The action and the
	 * listeners therefore come before anything the run does next, and the run is let go also when
	 * one of them fails. Only the first end of a request counts: every later one returns
	 * <code>false</code> and runs nothing.
	 * </p>
	 *
	 * @param requestId
	 *        The ID of the {@link UserInteractionRequest} or {@link PendingApproval} to end.
	 * @param answer
	 *        How the request ended.
	 * @param beforeRelease
	 *        What has to be done before the waiting run goes on, for example an approval for the rest
	 *        of the chat it has to see at its next tool call; <code>null</code> for nothing. Runs only
	 *        if this call ends the request. What it throws is thrown by this method, after the run
	 *        was let go.
	 * @return Whether this call ended the request; <code>false</code> for a request that is not open,
	 *         because it ended before or never existed.
	 */
	public boolean end(String requestId, InteractionAnswer answer, Runnable beforeRelease) {
		if (requestId == null) {
			return false;
		}
		CompletableFuture<InteractionAnswer> future = _answers.get(requestId);
		if (future == null) {
			return false;
		}
		if (_pending.remove(requestId) == null && _approvals.remove(requestId) == null) {
			return false;
		}
		try {
			if (beforeRelease != null) {
				beforeRelease.run();
			}
		} finally {
			try {
				notifyListeners(listener -> listener.ended(requestId, answer), requestId);
			} finally {
				future.complete(answer);
			}
		}
		return true;
	}

	/**
	 * Waits for the end of a request this thread asked.
	 *
	 * <p>
	 * The wait ends with the stop of the asking run, through the cancellation token bound on this
	 * thread ({@link RunCancellationBinding}). A request nobody answered within the timeout ends as
	 * {@link InteractionAnswer#timedOut()}, one whose run was stopped or whose thread was interrupted
	 * as {@link InteractionAnswer#cancelled()}; the interrupt flag is kept. Each of these goes
	 * through {@link #end(String, InteractionAnswer, Runnable)}, so an answer that came at the same
	 * moment wins and is returned.
	 * </p>
	 *
	 * <p>
	 * The asker calls this exactly once for every request it created or registered, also when the
	 * request already ended: only then does the store forget its answer.
	 * </p>
	 *
	 * @param requestId
	 *        The ID of the {@link UserInteractionRequest} or {@link PendingApproval}.
	 * @param timeout
	 *        How long to wait for an answer.
	 * @return How the request ended.
	 * @throws IllegalArgumentException
	 *         If this store has no request with the given ID whose end was not yet taken.
	 */
	public InteractionAnswer await(String requestId, Duration timeout) {
		CompletableFuture<InteractionAnswer> future = _answers.get(requestId);
		if (future == null) {
			throw new IllegalArgumentException("No request to wait for: " + requestId);
		}
		try {
			try {
				return RunCancellationBinding.await(future, timeout.toMillis(), TimeUnit.MILLISECONDS);
			} catch (TimeoutException ex) {
				end(requestId, InteractionAnswer.timedOut(), null);
			} catch (CancellationException ex) {
				end(requestId, InteractionAnswer.cancelled(), null);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				end(requestId, InteractionAnswer.cancelled(), null);
			} catch (ExecutionException ex) {
				throw new IllegalStateException("The answer of request " + requestId + " failed.", ex);
			}
			return future.join();
		} finally {
			_answers.remove(requestId);
		}
	}

	private void notifyListeners(Consumer<InteractionListener> call, String requestId) {
		for (InteractionListener listener : _listeners) {
			try {
				call.accept(listener);
			} catch (RuntimeException ex) {
				Logger.error("An interaction listener failed on request " + requestId + ": " + ex.getMessage(), ex,
					UserInteractionStore.class);
			}
		}
	}

	/**
	 * Whether this store is waiting for an answer to the given request.
	 *
	 * <p>
	 * The non-destructive half of {@link #end(String, InteractionAnswer, Runnable)}: it says whether
	 * this store is the one a given {@code requestId} belongs to, without taking the request. A
	 * surface that holds several runs - the chat servlet, which must find the run a window other
	 * than the one that started it is answering - asks this to pick the right store before
	 * answering.
	 * </p>
	 *
	 * @param requestId
	 *        The ID of a {@link UserInteractionRequest} or a {@link PendingApproval}.
	 */
	public boolean isPending(String requestId) {
		return _pending.containsKey(requestId) || _approvals.containsKey(requestId);
	}

	/**
	 * The approval waiting under the given id, or <code>null</code> if none is.
	 *
	 * <p>
	 * What a caller asks when it needs more about a pending approval than its id: the
	 * {@link ApprovalRequest} carries the tool's {@link com.top_logic.ai.tool.api.ToolMode},
	 * which is what a surface phrases the question from, and which no persisted record of the
	 * request holds.
	 * </p>
	 *
	 * @param approvalRequestId
	 *        The ID the approval was registered under.
	 */
	public PendingApproval pendingApproval(String approvalRequestId) {
		return approvalRequestId == null ? null : _approvals.get(approvalRequestId);
	}

	/**
	 * The question waiting under the given id, or <code>null</code> if none is.
	 *
	 * <p>
	 * The counterpart of {@link #pendingApproval(String)} for a question, and asked for the same
	 * reason: the {@link UserInteractionRequest} carries the shape the card is drawn from - whether
	 * a choice takes one answer or several - and no persisted record of the request holds it. A
	 * surface that has to rebuild the card without having seen the event that first drew it - a
	 * reloaded page - reads the shape from here.
	 * </p>
	 *
	 * @param requestId
	 *        The ID the request was created under.
	 */
	public UserInteractionRequest pendingRequest(String requestId) {
		return requestId == null ? null : _pending.get(requestId);
	}

	/**
	 * Returns all currently pending interaction requests, i.e. the questions the agent asked
	 * through {@link com.top_logic.ai.core.tools.interaction.AskUserTool}.
	 *
	 * <p>
	 * Pending tool approvals are <em>not</em> part of this list; they have their own shape and are
	 * returned by {@link #getPendingApprovals()}.
	 * </p>
	 */
	public List<UserInteractionRequest> getPendingRequests() {
		return List.copyOf(_pending.values());
	}

	/**
	 * Returns all tool approvals currently waiting for a user decision.
	 *
	 * <p>
	 * Each entry can be answered through {@link #end(String, InteractionAnswer, Runnable)} using its
	 * {@link PendingApproval#id()} and a {@link InteractionAnswer#response()} the registering
	 * {@link ApprovalCallback} understands (for the chat UI: {@code "APPROVED"},
	 * {@code "APPROVED_FOR_SESSION"} or {@code "REJECTED"}).
	 * </p>
	 */
	public List<PendingApproval> getPendingApprovals() {
		return List.copyOf(_approvals.values());
	}

	/** Whether any interaction requests are currently pending. */
	public boolean hasPending() {
		return !_pending.isEmpty();
	}

	/** Whether any tool approvals are currently waiting for a user decision. */
	public boolean hasPendingApprovals() {
		return !_approvals.isEmpty();
	}
}
