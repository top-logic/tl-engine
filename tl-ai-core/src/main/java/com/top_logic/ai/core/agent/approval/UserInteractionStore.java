/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionResponderKind;
import com.top_logic.basic.annotation.FrameworkInternal;

/**
 * Session-scoped store for the interactions an agent run is waiting on.
 *
 * <p>
 * Holds two kinds, both discoverable: questions the agent asked ({@link #getPendingRequests()}) and
 * tool approvals it needs ({@link #getPendingApprovals()}).
 * </p>
 *
 * <p>
 * A channel does not answer through this store. A run waits only on a request that is stored as a
 * {@link com.top_logic.ai.core.execution.model.InteractionRequest} and addressed to an account, and
 * the one way to answer it is {@link com.top_logic.ai.core.interaction.Interactions}: it takes only
 * the answer of the addressed account and reaches the wait on each node. This store holds the waits
 * of this process; every wait of every store is in one register of the process, through which the
 * answer reaches it ({@link #completeWait(String, String, String)}).
 * </p>
 *
 * <p>
 * Thread-safe: the agent thread creates requests, another thread completes them.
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

	/** The store of each wait of this process, by the id of its request. */
	private static final Map<String, UserInteractionStore> WAITS = new ConcurrentHashMap<>();

	private final Map<String, UserInteractionRequest> _pending = new ConcurrentHashMap<>();
	private final Map<String, PendingApproval> _approvals = new ConcurrentHashMap<>();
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
	 * Who answers what is asked through this store.
	 *
	 * <p>
	 * Stored with each request, so that the one way to answer
	 * ({@link com.top_logic.ai.core.interaction.Interactions}) takes the answer only from the kind of
	 * responder the request is meant for.
	 * </p>
	 */
	public InteractionResponderKind responderKind() {
		return InteractionResponderKind.PERSON;
	}

	/**
	 * Creates a new pending interaction request.
	 *
	 * <p>
	 * The caller has stored the request under the given id before, so that an answer that comes as
	 * soon as the request can be seen finds the stored request.
	 * </p>
	 *
	 * @param requestId   The id the request is stored under.
	 * @param question    The question to present.
	 * @param header      Short label.
	 * @param type        Interaction type: "text" or "choice".
	 * @param options     For "choice": JSON array of options. Null for other types.
	 * @param multiSelect For "choice": whether multiple selections are allowed.
	 * @return The created request with a fresh {@link CompletableFuture}.
	 */
	public UserInteractionRequest createRequest(String requestId, String question, String header, String type,
			String options, boolean multiSelect) {
		CompletableFuture<String> future = new CompletableFuture<>();
		UserInteractionRequest request = new UserInteractionRequest(
			requestId, question, header, type, options, multiSelect, System.currentTimeMillis(), future, _asker);
		_pending.put(requestId, request);
		WAITS.put(requestId, this);
		return request;
	}

	/**
	 * Registers a pending approval the agent thread is about to block on.
	 *
	 * <p>
	 * Used by the {@link ApprovalCallback} bridge: the agent loop generates the approval request
	 * ID, and the callback registers a future under that same ID before the request is stored and
	 * announced. The answer reaches the future through
	 * {@link com.top_logic.ai.core.interaction.Interactions}, also when it is given at once.
	 * Registering the whole {@link ApprovalRequest} - not just its ID - is what makes the approval
	 * discoverable through {@link #getPendingApprovals()}.
	 * </p>
	 *
	 * <p>
	 * The caller must drop the registration through {@link #discardApproval(String)} when its
	 * wait ends without a user response (timeout, interruption), so that a dead approval does not
	 * linger in {@link #getPendingApprovals()}.
	 * </p>
	 *
	 * @param request The approval to register. Its {@link ApprovalRequest#approvalRequestId()} is
	 *                the id of its stored request.
	 * @return A future that completes with the user's response string.
	 */
	public CompletableFuture<String> registerApproval(ApprovalRequest request) {
		CompletableFuture<String> future = new CompletableFuture<>();
		_approvals.put(request.approvalRequestId(),
			new PendingApproval(request, System.currentTimeMillis(), future));
		WAITS.put(request.approvalRequestId(), this);
		return future;
	}

	/**
	 * Drops a registered approval without completing its future.
	 *
	 * <p>
	 * For the caller of {@link #registerApproval(ApprovalRequest)} to call when it stops waiting
	 * on its own (timeout, interruption). An answer that reached the wait has removed it already
	 * ({@link #completeWait(String, String, String)}), so this is a no-op then.
	 * </p>
	 *
	 * @param approvalRequestId The ID the approval was registered under.
	 */
	public void discardApproval(String approvalRequestId) {
		_approvals.remove(approvalRequestId);
		WAITS.remove(approvalRequestId, this);
	}

	/**
	 * Drops a question without completing its future.
	 *
	 * <p>
	 * For the caller of {@link #createRequest(String, String, String, String, String, boolean)} to
	 * call when it stops waiting, on every path. An answer that reached the wait has removed it
	 * already ({@link #completeWait(String, String, String)}), so this is a no-op then.
	 * </p>
	 *
	 * @param requestId The ID the question was created under.
	 */
	public void discardRequest(String requestId) {
		_pending.remove(requestId);
		WAITS.remove(requestId, this);
	}

	/**
	 * Resolves a pending interaction request or approval with the given response.
	 *
	 * <p>
	 * Not the way for a channel to answer: see the class comment. For the run's own end of a wait,
	 * and for a store whose responder is not a person, such as the calling agent of an A2A run.
	 * </p>
	 *
	 * @param requestId The ID of the {@link UserInteractionRequest} or {@link PendingApproval} to
	 *                  resolve.
	 * @param response  The response string.
	 */
	protected void resolve(String requestId, String response) {
		resolve(requestId, response, null);
	}

	/**
	 * Resolves a pending interaction request with the options the user picked and what the user
	 * wrote in their own words.
	 *
	 * <p>
	 * For a choice question that the user answered outside its options, or beside them. An approval
	 * has no own words, and they are ignored for one.
	 * </p>
	 *
	 * @param requestId The ID of the {@link UserInteractionRequest} or {@link PendingApproval} to
	 *                  resolve.
	 * @param response  The user's response string: for a choice, the picked labels; may be empty
	 *                  when the user only wrote in their own words.
	 * @param ownWords  What the user typed, or <code>null</code>.
	 *
	 * @see UserInteractionRequest#getOwnWords()
	 */
	protected void resolve(String requestId, String response, String ownWords) {
		take(requestId, response, ownWords);
	}

	/**
	 * Completes the wait for the given request, if this store holds it.
	 *
	 * @return Whether this store held the wait.
	 */
	private boolean take(String requestId, String response, String ownWords) {
		WAITS.remove(requestId, this);
		UserInteractionRequest request = _pending.remove(requestId);
		if (request != null) {
			request.setOwnWords(ownWords);
			request.getFuture().complete(response);
			return true;
		}
		PendingApproval approval = _approvals.remove(requestId);
		if (approval != null) {
			approval.future().complete(response);
			return true;
		}
		return false;
	}

	/**
	 * Whether a store of this process waits for the given request.
	 *
	 * <p>
	 * Internal to the engine: the agent loop asks it to tell a wait that an answer from outside ends
	 * from a callback that decides on the calling thread, and the observer of a run asks it to find
	 * the answers that were stored on another node.
	 * </p>
	 *
	 * @param requestId
	 *        The id of a request; <code>null</code> is never waited for.
	 */
	@FrameworkInternal
	public static boolean isWaiting(String requestId) {
		return requestId != null && WAITS.containsKey(requestId);
	}

	/**
	 * Whether any store of this process waits for a request.
	 *
	 * <p>
	 * Internal to the engine: lets the observer of a run skip the read of the stored requests while
	 * nothing waits.
	 * </p>
	 */
	@FrameworkInternal
	public static boolean hasWaits() {
		return !WAITS.isEmpty();
	}

	/**
	 * Completes the wait of this process for the given request with the given response.
	 *
	 * <p>
	 * Internal to the engine: called after the answer is stored
	 * ({@link com.top_logic.ai.core.interaction.Interactions}), by the observer of a run that finds
	 * an answer stored on another node, and by the run itself when its wait ends without an answer.
	 * </p>
	 *
	 * @param requestId
	 *        The id of the request.
	 * @param response
	 *        What the waiting thread receives.
	 * @param ownWords
	 *        What the person wrote in their own words for a choice, or <code>null</code>.
	 * @return Whether a wait of this process took the response.
	 */
	@FrameworkInternal
	public static boolean completeWait(String requestId, String response, String ownWords) {
		UserInteractionStore store = requestId == null ? null : WAITS.get(requestId);
		return store != null && store.take(requestId, response, ownWords);
	}

	/**
	 * Whether this store is waiting for an answer to the given request.
	 *
	 * <p>
	 * It says whether this store is the one a given {@code requestId} belongs to, without taking the
	 * request.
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
	 * What a caller asks when it needs more about a pending approval than its id, while the run
	 * waits in this process: the {@link ApprovalRequest} carries the tool's
	 * {@link com.top_logic.ai.tool.api.ToolMode}, which is what a surface phrases the question from.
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
	 * The counterpart of {@link #pendingApproval(String)} for a question: the
	 * {@link UserInteractionRequest} carries the shape the card is drawn from - whether a choice
	 * takes one answer or several. The stored request holds the same shape for a channel that does
	 * not hold the waiting run.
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
	 * Each entry is answered through {@link com.top_logic.ai.core.interaction.Interactions} with
	 * its {@link PendingApproval#id()}.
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
