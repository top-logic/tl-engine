/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.event;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.top_logic.ai.tool.api.ApprovalPreview;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.util.ResKey;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.memory.CompactionResult;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TokenUsage;

/**
 * Sealed hierarchy of lifecycle events emitted by an agent run.
 *
 * <p>Every event carries three correlation fields:</p>
 * <ul>
 *   <li>{@link #runId()} — UUID generated at the top of {@code AgentLoop.run()};
 *       all events from one run share this value.</li>
 *   <li>{@link #turnNumber()} — 1-based loop iteration. {@link RunStarted}
 *       carries {@code 0}; {@link RunCompleted} carries the last turn reached.</li>
 *   <li>{@link #timestamp()} — when the event was emitted.</li>
 * </ul>
 *
 * <h2>Ordering guarantees</h2>
 * <ul>
 *   <li>{@link RunStarted} is the first event; {@link RunCompleted} is the last.</li>
 *   <li>All events between {@link TurnStarted}({@code n}) and
 *       {@link TurnCompleted}({@code n}) carry {@code turnNumber == n}.</li>
 *   <li>Every tool call from the LLM produces exactly one terminal event —
 *       {@link ToolCallCompleted}, {@link ToolCallFailed}, or {@link ToolCallDenied}
 *       — for its {@code toolCallId}. {@link ToolCallStarted} is emitted only once
 *       all security and approval gates have passed and the call is about to run; it
 *       therefore precedes {@link ToolCallCompleted} or {@link ToolCallFailed}, but
 *       is <b>not</b> emitted before {@link ToolCallDenied}.</li>
 *   <li>For each approval, {@link ApprovalRequired} precedes {@link ApprovalResolved},
 *       which precedes {@link ToolCallStarted} or {@link ToolCallDenied} for the same
 *       {@code toolCallId}. When a tool is auto-approved from a previous session grant,
 *       a single {@link ApprovalResolved} with
 *       {@link ApprovalOutcome#APPROVED_FOR_SESSION} is emitted without a preceding
 *       {@link ApprovalRequired}.</li>
 *   <li>If a tool result is truncated before being returned to the LLM,
 *       {@link ToolCallResultTruncated} is emitted immediately before the
 *       corresponding {@link ToolCallCompleted} for the same {@code toolCallId}.</li>
 *   <li>Zero or more {@link ToolProgress} events may be emitted between
 *       {@link ToolCallStarted} and the terminal event ({@link ToolCallCompleted}
 *       or {@link ToolCallFailed}) for the same {@code toolCallId}.</li>
 *   <li>On a turn with writes: {@link TransactionBegan}
 *       &#x2192; write tool's {@link ToolCallCompleted} &#x2192;
 *       {@link TransactionCommitted} / {@link TransactionRolledBack}.
 *       Locking is handled per-object inside individual tools.</li>
 *   <li>Across parallel tool calls in one batch, only per-{@code toolCallId} ordering
 *       is guaranteed; inter-call order is unspecified.</li>
 * </ul>
 *
 * @see AgentEventListener
 */
public sealed interface AgentEvent {

	/** Unique ID of the agent run that emitted this event. */
	String runId();

	/** 1-based turn number. {@code 0} on {@link RunStarted}. */
	int turnNumber();

	/** Wall-clock time when the event was emitted. */
	Instant timestamp();

	// ---------- Run lifecycle ----------

	/**
	 * First event of a run.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param model LLM model name
	 */
	record RunStarted(String runId, int turnNumber, Instant timestamp, String model)
			implements AgentEvent {}

	/**
	 * What this run told the model about the situation it happens in.
	 *
	 * <p>
	 * Emitted immediately after {@link RunStarted}, and only when the run composed a block at all.
	 * It is the one place an administrator can see the filled environment and the instructions by
	 * subject type: both are part of the system prompt, which is not recorded anywhere else.
	 * </p>
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration; {@code 0}, like {@link RunStarted}
	 * @param timestamp when the event occurred
	 * @param environment the instructions by subject type, if any, and the composed
	 *        {@code <environment>} block, as sent
	 */
	record EnvironmentComposed(String runId, int turnNumber, Instant timestamp, String environment)
			implements AgentEvent {}

	/**
	 * What this run told the model about <em>this turn</em> - the facts that change while the
	 * conversation runs.
	 *
	 * <p>
	 * Emitted immediately after {@link EnvironmentComposed}, and only when the run composed a block
	 * at all. The block travels in the turn, beside the user's text, so it is recorded on the turn
	 * rather than on the run: the user's own text must stay exactly what the user wrote.
	 * </p>
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration; {@code 0}, like {@link RunStarted}
	 * @param timestamp when the event occurred
	 * @param turnContext the composed {@code <turn-context>} block, as sent
	 */
	record TurnContextComposed(String runId, int turnNumber, Instant timestamp, String turnContext)
			implements AgentEvent {}

	/**
	 * Final event of a run. {@code turnNumber} is the last turn reached.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param reason why the run stopped
	 * @param totalUsage cumulative token usage for the run
	 * @param totalCost what the run cost, in US dollars like the prices; each request priced with
	 *        the model that answered it. {@code CostConversion} converts it for display
	 */
	record RunCompleted(String runId, int turnNumber, Instant timestamp,
			StopReason reason, TokenUsage totalUsage, Money totalCost) implements AgentEvent {}

	// ---------- Turn lifecycle ----------

	/**
	 * Start of one LLM-call iteration.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 */
	record TurnStarted(String runId, int turnNumber, Instant timestamp)
			implements AgentEvent {}

	/**
	 * End of one LLM-call iteration (after tool execution, if any).
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param turnUsage token usage for this turn
	 * @param contentParts assistant message content parts; empty list if no message produced
	 */
	record TurnCompleted(String runId, int turnNumber, Instant timestamp,
			TokenUsage turnUsage, List<ContentPart> contentParts) implements AgentEvent {}

	/**
	 * The model's answer to a request, complete, as it was added to the conversation.
	 *
	 * <p>
	 * Emitted once per {@link com.top_logic.ai.core.message.AssistantMessage}, after the deltas it
	 * was streamed as and before the first event of a tool call it makes. Unlike the deltas it holds
	 * the {@link com.top_logic.ai.core.message.ThinkingContent#continuityToken() continuity tokens},
	 * a thinking block without any text, and the order of the blocks.
	 * </p>
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param contentParts the content of the message, in its order
	 */
	record AnswerReceived(String runId, int turnNumber, Instant timestamp, List<ContentPart> contentParts)
			implements AgentEvent {

		/** */
		public AnswerReceived {
			contentParts = List.copyOf(contentParts);
		}
	}

	/**
	 * Emitted when a failed run has taken every message it added back out of the conversation.
	 *
	 * <p>
	 * What the run said and did stays in the transcript for the reader; the model is not given it
	 * again.
	 * </p>
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 */
	record RunMessagesWithdrawn(String runId, int turnNumber, Instant timestamp) implements AgentEvent {}

	/**
	 * What the prompt of the request about to be sent is made of.
	 *
	 * <p>
	 * Emitted immediately before every provider call, so a UI can say where the context window
	 * went. The three figures are estimates from the same {@code TokenEstimator} the compaction
	 * budget uses, not provider-reported counts: the provider reports one prompt total and never
	 * breaks it down. Their sum is therefore close to, but not equal to, the
	 * {@link TurnCompleted#turnUsage()} prompt size that follows - a consumer that shows both must
	 * mark these as estimated.
	 * </p>
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param systemPromptTokens estimated tokens of the system prompt
	 * @param toolDefinitionTokens estimated tokens of the tool schemas sent with the request
	 * @param messageTokens estimated tokens of the conversation messages, tool results included
	 * @param toolResultTokens estimated tokens of the tool results within {@code messageTokens} -
	 *        what the agent read back from the tools it ran, which is usually the part of a
	 *        conversation that grows fastest and the part a user least expects
	 * @param toolCount number of tool schemas sent with the request
	 * @param loadedSkills the skills whose tools this request carried, in the order they were
	 *        loaded - the part of {@code toolDefinitionTokens} a {@code loadSkill} added, and the
	 *        only part of the tool array that can still change within the conversation
	 */
	record ContextComposition(String runId, int turnNumber, Instant timestamp,
			int systemPromptTokens, int toolDefinitionTokens, int messageTokens, int toolResultTokens,
			int toolCount, List<String> loadedSkills)
			implements AgentEvent {

		/** */
		public ContextComposition {
			loadedSkills = loadedSkills == null ? List.of() : List.copyOf(loadedSkills);
		}

		/** Shape of a composition recorded before the loaded skills were named. */
		public ContextComposition(String runId, int turnNumber, Instant timestamp,
				int systemPromptTokens, int toolDefinitionTokens, int messageTokens, int toolResultTokens,
				int toolCount) {
			this(runId, turnNumber, timestamp, systemPromptTokens, toolDefinitionTokens, messageTokens,
				toolResultTokens, toolCount, List.of());
		}

		/** Legacy shape of a composition recorded before tool results were counted apart. */
		public ContextComposition(String runId, int turnNumber, Instant timestamp,
				int systemPromptTokens, int toolDefinitionTokens, int messageTokens, int toolCount) {
			this(runId, turnNumber, timestamp, systemPromptTokens, toolDefinitionTokens, messageTokens, 0,
				toolCount, List.of());
		}
	}

	// ---------- LLM streaming ----------

	/**
	 * One chunk of assistant text streamed from the LLM.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param text the text content
	 */
	record TextDelta(String runId, int turnNumber, Instant timestamp, String text)
			implements AgentEvent {}

	/**
	 * One chunk of extended-thinking text streamed from the LLM.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param text the text content
	 */
	record ThinkingDelta(String runId, int turnNumber, Instant timestamp, String text)
			implements AgentEvent {}

	// ---------- Tool lifecycle ----------

	/**
	 * Emitted immediately before a tool is invoked.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param toolCallId tool call identifier
	 * @param toolName name of the tool
	 * @param argsJson tool arguments as JSON
	 * @param mode what kind of state change the tool makes, or {@code null} if the tool could not
	 *        be resolved
	 */
	record ToolCallStarted(String runId, int turnNumber, Instant timestamp,
			String toolCallId, String toolName, String argsJson, ToolMode mode)
			implements AgentEvent {}

	/**
	 * Emitted after a tool completes successfully.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param toolCallId tool call identifier
	 * @param toolName name of the tool
	 * @param result tool execution result
	 * @param toolReferences names of the tools the result makes available, see
	 *        {@link com.top_logic.ai.core.message.ToolReferenceContent}
	 * @param duration execution time
	 */
	record ToolCallCompleted(String runId, int turnNumber, Instant timestamp,
			String toolCallId, String toolName, String result, List<String> toolReferences, Duration duration)
			implements AgentEvent {

		/** */
		public ToolCallCompleted {
			toolReferences = List.copyOf(toolReferences);
		}

		/**
		 * The completion of a call whose result makes no tools available.
		 */
		public ToolCallCompleted(String runId, int turnNumber, Instant timestamp,
				String toolCallId, String toolName, String result, Duration duration) {
			this(runId, turnNumber, timestamp, toolCallId, toolName, result, List.of(), duration);
		}
	}

	/**
	 * Emitted when a tool throws or returns an error result.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param toolCallId tool call identifier
	 * @param toolName name of the tool
	 * @param errorMessage error details
	 * @param duration execution time
	 */
	record ToolCallFailed(String runId, int turnNumber, Instant timestamp,
			String toolCallId, String toolName, String errorMessage, Duration duration)
			implements AgentEvent {}

	/**
	 * Emitted when a tool call is blocked by a security or approval gate.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param toolCallId tool call identifier
	 * @param toolName name of the tool
	 * @param reason why this occurred
	 */
	record ToolCallDenied(String runId, int turnNumber, Instant timestamp,
			String toolCallId, String toolName, String reason) implements AgentEvent {}

	/**
	 * Emitted when a tool result exceeded the configured size limit and was truncated
	 * before being fed back to the LLM. The {@link ToolCallCompleted} event for the
	 * same {@code toolCallId} carries the truncated text; {@code originalLength} lets
	 * listeners surface how much was dropped.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param toolCallId tool call identifier
	 * @param toolName name of the tool
	 * @param originalLength original result length
	 * @param truncatedLength length after truncation
	 */
	record ToolCallResultTruncated(String runId, int turnNumber, Instant timestamp,
			String toolCallId, String toolName, int originalLength, int truncatedLength)
			implements AgentEvent {}

	/**
	 * Emitted when a tool reports progress during execution.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param toolCallId tool call identifier
	 * @param toolName name of the tool
	 * @param message detail message
	 */
	record ToolProgress(String runId, int turnNumber, Instant timestamp,
			String toolCallId, String toolName, String message) implements AgentEvent {}

	// ---------- Approval (notification; decisions flow via ApprovalCallback) ----------

	/**
	 * Emitted when a tool call is about to block on user approval.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param toolCallId tool call identifier
	 * @param approvalRequestId approval request identifier
	 * @param toolName name of the tool
	 * @param argsJson the tool call's raw argument JSON, exactly as the model emitted it
	 * @param displayReason human-readable reason shown to user
	 * @param toolMode what kind of change the tool makes, which is why approval is being asked. A UI
	 *        that speaks the user's language phrases the question from this rather than from
	 *        {@link #displayReason()}, which is written once, in English, by the security context
	 * @param summary what the call changes, in the user's language and named by labels, or
	 *        <code>null</code> when the tool's commit message is the same for every call; a UI shows it in
	 *        place of the raw arguments, whose object ids say nothing to a person
	 * @param timeout how long the request waits for the user's decision, counted from
	 *        {@link #timestamp()}; a UI shows the remaining time and the request resolves as
	 *        {@link ApprovalOutcome#TIMED_OUT} when it elapses
	 * @param confirmEveryCall whether the decision holds for this one call only, see
	 *        {@link com.top_logic.ai.core.agent.approval.ApprovalRequest#confirmEveryCall()}; a UI
	 *        then offers no approval for the whole chat
	 * @param preview what the call will send, which a UI shows in addition to the arguments, or
	 *        <code>null</code>; see
	 *        {@link com.top_logic.ai.core.agent.approval.ApprovalRequest#preview()}
	 */
	record ApprovalRequired(String runId, int turnNumber, Instant timestamp,
			String toolCallId, String approvalRequestId, String toolName,
			String argsJson, String displayReason, ToolMode toolMode, String summary, Duration timeout,
			boolean confirmEveryCall, ApprovalPreview preview)
			implements AgentEvent {

		/** Approval events without a {@link #preview()}. */
		public ApprovalRequired(String runId, int turnNumber, Instant timestamp, String toolCallId,
				String approvalRequestId, String toolName, String argsJson, String displayReason,
				ToolMode toolMode, String summary, Duration timeout, boolean confirmEveryCall) {
			this(runId, turnNumber, timestamp, toolCallId, approvalRequestId, toolName, argsJson,
				displayReason, toolMode, summary, timeout, confirmEveryCall, null);
		}

		/** Approval events of a tool that does not demand a confirmation of every call. */
		public ApprovalRequired(String runId, int turnNumber, Instant timestamp, String toolCallId,
				String approvalRequestId, String toolName, String argsJson, String displayReason,
				ToolMode toolMode, String summary, Duration timeout) {
			this(runId, turnNumber, timestamp, toolCallId, approvalRequestId, toolName, argsJson,
				displayReason, toolMode, summary, timeout, false);
		}

		/** Approval events without a {@link #summary()}. */
		public ApprovalRequired(String runId, int turnNumber, Instant timestamp, String toolCallId,
				String approvalRequestId, String toolName, String argsJson, String displayReason,
				ToolMode toolMode, Duration timeout) {
			this(runId, turnNumber, timestamp, toolCallId, approvalRequestId, toolName, argsJson,
				displayReason, toolMode, null, timeout);
		}

		/** Approval events from before the mode was carried; the reason then has to speak for itself. */
		public ApprovalRequired(String runId, int turnNumber, Instant timestamp, String toolCallId,
				String approvalRequestId, String toolName, String argsJson, String displayReason,
				Duration timeout) {
			this(runId, turnNumber, timestamp, toolCallId, approvalRequestId, toolName, argsJson,
				displayReason, null, null, timeout);
		}
	}

	/**
	 * Emitted after the approval channel returns with a decision.
	 *
	 * <p>Note: for tools already approved for the session, the loop emits a synthetic
	 * {@code ApprovalResolved} with outcome
	 * {@link com.top_logic.ai.core.agent.approval.ApprovalOutcome#APPROVED_FOR_SESSION}
	 * and a fresh {@code approvalRequestId} <em>without</em> a preceding
	 * {@link ApprovalRequired}. Listeners must not assume a request/resolve pairing.</p>
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param toolCallId tool call identifier
	 * @param approvalRequestId approval request identifier
	 * @param outcome the approval outcome
	 * @param comment why the user rejected the call; <code>null</code> for every other outcome and
	 *        for a rejection without a reason
	 * @param answeredVia the way the decision came, for example a chat window; <code>null</code>
	 *        when nobody answered or the approval callback knows no such way
	 */
	record ApprovalResolved(String runId, int turnNumber, Instant timestamp,
			String toolCallId, String approvalRequestId, ApprovalOutcome outcome, String comment,
			String answeredVia)
			implements AgentEvent {}

	// ---------- Transactions ----------

	/**
	 * Emitted when a KB transaction begins (first write tool of a turn).
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 */
	record TransactionBegan(String runId, int turnNumber, Instant timestamp)
			implements AgentEvent {}

	/**
	 * Emitted after a KB transaction commits. {@code revisionNumber} is {@code -1} if
	 * no changes were made.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param revisionNumber KB revision number
	 */
	record TransactionCommitted(String runId, int turnNumber, Instant timestamp,
			long revisionNumber) implements AgentEvent {}

	/**
	 * Emitted after a KB transaction rolls back.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param reason why this occurred
	 * @param notice verbatim the user message that tells the model its changes are void, which
	 *        follows the results of the turn's tool calls; {@code null} when the model is told nothing
	 */
	record TransactionRolledBack(String runId, int turnNumber, Instant timestamp,
			String reason, String notice) implements AgentEvent {

		/** A rollback the model is told nothing about. */
		public TransactionRolledBack(String runId, int turnNumber, Instant timestamp, String reason) {
			this(runId, turnNumber, timestamp, reason, null);
		}
	}

	// ---------- Context management ----------

	/**
	 * Emitted immediately before conversation compaction runs.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param tokensBefore token count before compaction
	 * @param trigger {@code "reactive"} (context-window exceeded) or
	 *                {@code "proactive"} (end-of-turn threshold)
	 */
	record CompactionStarted(String runId, int turnNumber, Instant timestamp,
			int tokensBefore, String trigger) implements AgentEvent {}

	/**
	 * Emitted after compaction completes.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param result compaction outcome
	 */
	record CompactionCompleted(String runId, int turnNumber, Instant timestamp,
			CompactionResult result) implements AgentEvent {}

	// ---------- Delegation ----------

	/**
	 * Wrapper for child-agent events forwarded to the parent's listener chain.
	 *
	 * <p>
	 * The {@code delegationToolCallId} is the parent agent's tool call ID for the
	 * {@code delegate_to_*} tool, enabling the SSE handler and browser to route child events to
	 * the correct delegation container.
	 * </p>
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param subagentId the async subagent job id, or {@code ""} for synchronous delegation
	 * @param delegationToolCallId parent tool call identifier
	 * @param childEvent the delegated child event
	 */
	record DelegatedEvent(String runId, int turnNumber, Instant timestamp,
			String subagentId, String delegationToolCallId, AgentEvent childEvent) implements AgentEvent {}

	// ---------- Task updates ----------

	/**
	 * Emitted when the task list changes (create, update, or delete).
	 * Carries the full task list as a JSON snapshot ({@code PersistedTaskStore} format).
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param tasksJson task list as JSON
	 */
	record TaskUpdated(String runId, int turnNumber, Instant timestamp,
			String tasksJson) implements AgentEvent {}

	// ---------- Errors ----------

	/**
	 * Emitted when a transient provider error triggers an automatic retry.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param kind    short machine-readable error kind (e.g., {@code "RATE_LIMITED"})
	 * @param attempt retry attempt number (1-based)
	 * @param waitMs  milliseconds the loop will sleep before retrying
	 */
	record RetryScheduled(String runId, int turnNumber, Instant timestamp,
			String kind, int attempt, long waitMs) implements AgentEvent {}

	/**
	 * Emitted on an unrecoverable provider error. The loop stops after this event.
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param kind    short machine-readable error kind (e.g., {@code "RATE_LIMITED"})
	 * @param message human-readable error message: the provider's words, or the text of
	 *                {@code messageKey} in the language of the log
	 * @param messageKey the message for the user, which a display shows in the user's language;
	 *                {@code null} for a failure the provider reported in its own words, see
	 *                {@link com.top_logic.ai.core.provider.ProviderException#errorKey()}
	 */
	record ProviderError(String runId, int turnNumber, Instant timestamp,
			String kind, String message, ResKey messageKey) implements AgentEvent {

		/** A provider error in the provider's own words. */
		public ProviderError(String runId, int turnNumber, Instant timestamp, String kind, String message) {
			this(runId, turnNumber, timestamp, kind, message, null);
		}
	}

	/**
	 * Emitted when the run moved on to another model, because the one it was using is marked
	 * unavailable or just failed.
	 *
	 * <p>
	 * The run continues; the new model serves the rest of it. Everything before this event was
	 * produced by {@code fromModel}, everything after by {@code toModel}, which is what makes the
	 * pair worth recording rather than only the model the run ended on.
	 * </p>
	 *
	 * @param runId agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp when the event occurred
	 * @param fromModel the model the run was using, qualified by its provider where one was named
	 * @param toModel the model the run continues with, qualified the same way
	 * @param reason why {@code fromModel} was left, in one line (the error kind and the provider's
	 *        own words, or the mark that was already held against it)
	 */
	record ModelSwitched(String runId, int turnNumber, Instant timestamp,
			String fromModel, String toModel, String reason) implements AgentEvent {}

	// ---------- Subagents ----------

	/**
	 * Emitted when an asynchronous subagent job is registered and dispatched.
	 *
	 * @param runId           agent run identifier
	 * @param turnNumber      1-based loop iteration
	 * @param timestamp       when the event occurred
	 * @param subagentId      the job id within the session
	 * @param targetAgentName the delegated-to agent definition name
	 * @param taskBrief       the task the subagent was given
	 * @param parentToolCallId the id of the parent's tool call that started it, so a UI can show the
	 *                        subagent at that call; empty if unknown
	 * @param queued          whether it waits in the queue for a free slot rather than starting at
	 *                        once; a {@link SubagentRunning} says when it has started
	 */
	record SubagentStarted(String runId, int turnNumber, Instant timestamp,
			String subagentId, String targetAgentName, String taskBrief, String parentToolCallId,
			boolean queued)
			implements AgentEvent {}

	/**
	 * Emitted when a subagent that {@link SubagentStarted#queued() waited in the queue} gets a slot
	 * and starts its run.
	 *
	 * <p>
	 * Its own steps are no evidence of that: the first may be a request for approval, which a chat
	 * shows elsewhere than on the subagent's card, and a window that shows the chat but receives none
	 * of its steps would never learn of it. A subagent that started at once has no such event.
	 * </p>
	 *
	 * @param runId            agent run identifier
	 * @param turnNumber       1-based loop iteration
	 * @param timestamp        when the event occurred
	 * @param subagentId       the job id
	 * @param parentToolCallId see {@link SubagentCompleted#parentToolCallId()}
	 */
	record SubagentRunning(String runId, int turnNumber, Instant timestamp,
			String subagentId, String parentToolCallId) implements AgentEvent {}

	/**
	 * Emitted when a lead turn starts without a user message, because subagents it started finished or
	 * asked it something while no turn of it ran.
	 *
	 * <p>
	 * What a chat draws in place of the user's bubble for such a turn.
	 * </p>
	 *
	 * @param runId      the lead's run identifier, empty before the run has one
	 * @param turnNumber 0: it precedes the run's turns
	 * @param timestamp  when the lead was woken
	 * @param finished   how many subagents' results the turn opens with
	 * @param asking     how many subagents' questions it opens with
	 * @param news       which subagents reported back, and why
	 */
	record LeadWoken(String runId, int turnNumber, Instant timestamp, int finished, int asking,
			java.util.List<com.top_logic.ai.core.agent.subagent.SubagentNews> news)
			implements AgentEvent {}

	/**
	 * Emitted when a background subagent reads what the agent that started it sent it, at the start of
	 * one of its turns.
	 *
	 * <p>
	 * The text is verbatim what the subagent's model is shown, as a user message; a log recording the
	 * subagent's run keeps it, so that its replayed transcript holds the message at the same place.
	 * </p>
	 *
	 * @param runId      the subagent's run identifier
	 * @param turnNumber the turn that read it
	 * @param timestamp  when it was read
	 * @param text       the text the model is shown
	 */
	record LeadMessageDelivered(String runId, int turnNumber, Instant timestamp, String text)
			implements AgentEvent {}

	/**
	 * Emitted when a run reached its turn limit, before its last turn:
	 * the model is told, in a user message, that it can call no tool any more and has to answer with
	 * what it has (#775).
	 *
	 * <p>
	 * The text is verbatim what the model is shown; a log recording the run keeps it, so that its
	 * replayed transcript holds the message at the same place. An event rather than a write to the
	 * thread's log, because on a subagent's thread that log is the lead's.
	 * </p>
	 *
	 * @param runId      the run identifier
	 * @param turnNumber the turn that is the run's last
	 * @param timestamp  when the run reached the limit
	 * @param text       the text the model is shown
	 */
	record FinalTurnRequested(String runId, int turnNumber, Instant timestamp, String text)
			implements AgentEvent {}

	/**
	 * Emitted when the model is told, in a user message, that skills it loaded are not loaded any
	 * more, because the conversation does not contain their tools any more - e.g. after a compaction.
	 *
	 * <p>
	 * The text is verbatim what the model is shown; a log recording the run keeps it, like the one of
	 * {@link FinalTurnRequested}.
	 * </p>
	 *
	 * @param runId      the run identifier
	 * @param turnNumber the turn whose request carries the message
	 * @param timestamp  when the message was added
	 * @param text       the text the model is shown
	 */
	record SkillsUnloaded(String runId, int turnNumber, Instant timestamp, String text)
			implements AgentEvent {}

	/**
	 * Emitted when a background subagent reads what the user wrote to it from its card, at the start
	 * of one of its turns.
	 *
	 * <p>
	 * The text is verbatim what the subagent's model is shown, as a user message; a log recording the
	 * subagent's run keeps it, as {@link LeadMessageDelivered} does. The ids tell the chat which of
	 * the user's messages have been read.
	 * </p>
	 *
	 * @param runId      the subagent's run identifier
	 * @param turnNumber the turn that read it
	 * @param timestamp  when it was read
	 * @param text       the text the model is shown
	 * @param messages   the user's messages it holds, in the order they were sent
	 */
	record UserMessageDelivered(String runId, int turnNumber, Instant timestamp, String text,
			java.util.List<com.top_logic.ai.core.agent.subagent.SubagentInbox.Message> messages)
			implements AgentEvent {}

	/**
	 * Emitted when a subagent job finishes successfully.
	 *
	 * @param runId      agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp  when the event occurred
	 * @param subagentId the job id
	 * @param result     the structured result envelope
	 * @param parentToolCallId the id of the lead's tool call that started it, as on
	 *                   {@link SubagentStarted}, so that a window which did not see the start finds
	 *                   its card; empty if unknown
	 * @param childRunId the subagent's own run id, its transcript's key; empty if unknown
	 */
	record SubagentCompleted(String runId, int turnNumber, Instant timestamp,
			String subagentId,
			com.top_logic.ai.core.agent.subagent.SubagentResult result, String parentToolCallId,
			String childRunId) implements AgentEvent {}

	/**
	 * Emitted when a subagent job fails.
	 *
	 * @param runId        agent run identifier
	 * @param turnNumber   1-based loop iteration
	 * @param timestamp    when the event occurred
	 * @param subagentId   the job id
	 * @param errorSummary a short human-readable error summary
	 * @param parentToolCallId see {@link SubagentCompleted#parentToolCallId()}
	 * @param childRunId   see {@link SubagentCompleted#childRunId()}
	 */
	record SubagentFailed(String runId, int turnNumber, Instant timestamp,
			String subagentId, String errorSummary, String parentToolCallId, String childRunId)
			implements AgentEvent {}

	/**
	 * Emitted when a subagent job is cooperatively cancelled.
	 *
	 * @param runId      agent run identifier
	 * @param turnNumber 1-based loop iteration
	 * @param timestamp  when the event occurred
	 * @param subagentId the job id
	 * @param parentToolCallId see {@link SubagentCompleted#parentToolCallId()}
	 * @param childRunId see {@link SubagentCompleted#childRunId()}
	 */
	record SubagentCancelled(String runId, int turnNumber, Instant timestamp,
			String subagentId, String parentToolCallId, String childRunId) implements AgentEvent {}
}
