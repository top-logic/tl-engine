/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.messages.AttachmentDto;
import com.top_logic.ai.chat.api.messages.CitationDto;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.api.messages.RunWaitingEvent;
import com.top_logic.ai.chat.backend.BackendRun;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.environment.EnvironmentFact;
import com.top_logic.ai.core.agent.environment.RunFactsBinding;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.agent.event.CompositeAgentEventListener;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentNews;
import com.top_logic.ai.core.agent.subagent.SubagentRegistryBinding;
import com.top_logic.ai.core.cost.RunCosts;
import com.top_logic.ai.core.execution.AgentEnvironment;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.AgentExecutionStore.WaitingMessage;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.AgentTaskMirror;
import com.top_logic.ai.core.execution.CancelSignalObserver;
import com.top_logic.ai.core.execution.ExecutionHandle;
import com.top_logic.ai.core.execution.RunFailure;
import com.top_logic.ai.core.execution.RunRecording;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.limits.I18NConstants;
import com.top_logic.ai.core.limits.RunLimitExceededException;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.core.limits.RunLimits;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.scripting.Converters;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.session.Citation;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.ConversationLogListenerBinding;
import com.top_logic.ai.core.session.ConversationLogReplay;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.InterruptedTranscript;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.tools.ToolRegistry;
import com.top_logic.ai.core.tools.interaction.ToolRegistryReloadFlag;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;

/**
 * Background processing logic for the chat component.
 *
 * <p>
 * Manages AI task execution, polling, and state synchronization between background threads
 * and the chat UIs observing the conversation, apart from rendering.
 * </p>
 */
public class ChatProcessor {

	/**
	 * Per-turn chat UI choices: which agent to run, which model to use, and which MCP servers to
	 * attach - and, for a sender without a chat page, which object the run is about.
	 *
	 * @param agent
	 *        Agent name, or {@code null}/{@code blank} for the configured entry-point.
	 * @param model
	 *        Model override, or {@code null}/{@code blank} to keep the agent's assignment.
	 * @param mcpOverride
	 *        When {@code true}, {@code mcpServers} replaces the agent's configured MCP list.
	 * @param mcpServers
	 *        MCP server names used when {@code mcpOverride} is {@code true}; never {@code null}.
	 * @param effort
	 *        Reasoning effort chosen for this turn, or {@code null} to keep the agent's assignment.
	 * @param subject
	 *        The object the run is about, or {@code null} for the subject of the chat session. A chat
	 *        page states its subject on the session when it creates it; a sender that may have no
	 *        session - a scheduled {@link com.top_logic.ai.chat.sched.AgentTask} that records none -
	 *        states it here. The run has the subject only if its account may read it.
	 */
	public record ChatRunOptions(String agent, String model, boolean mcpOverride, List<String> mcpServers,
			String effort, TLObject subject) {

		/** No UI overrides. */
		public static final ChatRunOptions DEFAULT = new ChatRunOptions(null, null, false, List.of(), null, null);

		/**
		 * Canonicalizes null lists so callers never have to null-check {@link #mcpServers()}.
		 */
		public ChatRunOptions {
			mcpServers = mcpServers != null ? List.copyOf(mcpServers) : List.of();
		}

		/** Options about the subject of the chat session, for the chat UI. */
		public ChatRunOptions(String agent, String model, boolean mcpOverride, List<String> mcpServers,
				String effort) {
			this(agent, model, mcpOverride, mcpServers, effort, null);
		}

		/** Options without an effort level, for callers that do not offer the setting. */
		public ChatRunOptions(String agent, String model, boolean mcpOverride, List<String> mcpServers) {
			this(agent, model, mcpOverride, mcpServers, null, null);
		}
	}

	/**
	 * What a lead turn started without a user message runs with: the window, the account, the
	 * choices and the page's facts of the user's last message in the conversation.
	 *
	 * @param userSession
	 *        The application-window sub-session the turn runs for, in a sub-session derived from it.
	 *        Held weakly: a closed
	 *        window is not kept alive for a turn nobody would see.
	 * @param account
	 *        The account the message was sent as, which the turn acts as.
	 * @param options
	 *        Agent, model and MCP choices.
	 * @param facts
	 *        What the page stated.
	 * @param sessionId
	 *        The chat the message was sent in.
	 * @param subject
	 *        What the run of the message was about, as the send read it; <code>null</code> for
	 *        nothing.
	 */
	record LastSend(WeakReference<TLSubSessionContext> userSession, Person account, ChatRunOptions options, List<EnvironmentFact> facts, String sessionId, TLObject subject) {
		// Plain data.
	}

	/**
	 * The agent a request that names none runs as.
	 *
	 * @see AgentFactory#defaultAgentFor(com.top_logic.ai.core.security.RunAuthorization,
	 *      com.top_logic.ai.core.security.ModelSecurity)
	 */
	private static String defaultAgent(ToolContext context, AgentFactory agentFactory) {
		String resolved = AgentFactory.defaultAgentFor(context.security().runAuthorization(),
			context.security().modelSecurity());
		return resolved != null ? resolved : agentFactory.getEntryPointAgentName();
	}

	/**
	 * What the user is told a provider error of a run said: the message the run has for the user
	 * ({@link AgentEvent.ProviderError#messageKey()}) in the language of the current thread,
	 * otherwise the provider's own words.
	 *
	 * <p>
	 * Called on the thread of the run, which works in the context of the window the message was
	 * sent in, so that the text is in the language of the conversation's user.
	 * </p>
	 */
	public static String providerErrorMessage(AgentEvent.ProviderError error) {
		return RunFailure.userMessage(error.message(), error.messageKey());
	}

	private ChatProcessor() {
		// Static utility class
	}

	/**
	 * Runs one turn of the chat the state was sent in: the frame every run gets, and in it the
	 * answer of the conversation's {@link ConversationBackend} or of the framework's own agent.
	 *
	 * <p>
	 * The frame is the same for both: the run's log listener, its registration with the account
	 * ({@link PendingInteractionRegistry}), the delivery of its events to every window showing the
	 * conversation, and the wrap-up that hands the answer to the windows and persists the chat.
	 * {@code taskId} must already be set on state.
	 * </p>
	 *
	 * @return The first message of the chat with its answer, when this run answered it and the chat is
	 *         to be given a title; <code>null</code> otherwise.
	 */
	static ChatTitleService.FirstExchange executeOrchestrator(RunOrigin origin, AIProcessingState state,
			String userMessage) throws Exception {
		if (state == null) {
			return null;
		}
		String taskId = state.getCurrentTaskId();
		if (taskId == null) {
			return null;
		}
		// The chat the run was sent in, captured with the send: everything the run reads and writes
		// of its chat is this, whatever chat the window shows by now (#844).
		ChatState chatState = state.getChatState();
		ConversationRuntime runtime = state.getRuntime();
		Person account = state.getAccount();

		ConversationLog convLog = state.getConversationLog();
		if (convLog == null) {
			convLog = new ConversationLog();
			state.setConversationLog(convLog);
		}
		ConversationLogListener logListener = new ConversationLogListener(convLog);
		state.setLogListener(logListener);

		UserInteractionStore interactionStore = new UserInteractionStore();
		Person responder = TLContext.currentUser();
		if (responder != null) {
			interactionStore.addListener(new ChatWindowsInteractionListener(responder, runtime));
		}
		InteractionListener applicationListener = origin.interactionListener();
		if (applicationListener != null) {
			interactionStore.addListener(applicationListener);
		}
		state.setUserInteractionStore(interactionStore);

		try {
			// This run belongs to the account, not to the window it was started in: any window of
			// theirs - a second tab, a reloaded page, a new login - may answer what it asks and may
			// stop it, and both have to reach this state wherever the run is parked. Registered
			// inside the scope whose finally drops it again, so a run that dies leaves nothing
			// behind. See PendingInteractionRegistry.
			PendingInteractionRegistry.register(taskId, responder, runtime, state);

			if (!state.isWake()) {
				boolean hasText = userMessage != null && !userMessage.trim().isEmpty();
				if (!hasText && filesOf(convLog.currentTurn()).isEmpty()) {
					String request = "Please provide a message.";
					state.addPendingMessage(new ChatMessage("Agent", request));
					recordRefused(state, chatState, convLog.currentTurn(), request);
					return null;
				}
			}

			// The chat UIs observing the conversation receive the raw AgentEvents for streaming.
			// ConversationLogListener handles structured recording via ConversationLog, and comes
			// first: the forwarder reads from it where each delta ends.
			AgentEventListener sseForwarder = streamForwarder(runtime, chatState, account, logListener);
			AgentEventListener runWatch = event -> {
				if (event instanceof AgentEvent.ProviderError providerError) {
					state.setErrorStreamed();
					state.setProviderErrorKey(providerError.messageKey());
				} else if (event instanceof AgentEvent.RunCompleted completed) {
					// The last one is the one of the run itself, whoever answers the conversation.
					state.setEndReason(completed.reason());
				}
			};
			AgentEventListener listener =
				new CompositeAgentEventListener(List.of(logListener, sseForwarder, runWatch));
			// Allow sub-agent approval events to bubble up to the chat UIs
			logListener.setParentListener(listener);

			if (AgentExecutionStore.Module.INSTANCE.isActive()
				&& AgentExecutionStore.getInstance().forgetIfDeleted(state.getSessionId())) {
				// The conversation was deleted before the run started: there is nothing to answer.
				Logger.info("No run in chat " + state.getSessionId() + ": it is deleted.", ChatProcessor.class);
				state.getCancellationToken().cancel();
				discardCurrentTurn(convLog);
				return null;
			}

			// Record the run against the session captured at send time (not the currently
			// active one), so a completed run is never written under the wrong session.
			AgentSession agentSession = resolveAgentSession(state.getSessionId(), account);

			AgentExecution waiting = state.getWaitingRun();
			if (waiting != null) {
				AgentExecutionStore store = AgentExecutionStore.getInstance();
				if (!store.isWaiting(waiting)) {
					// Its record was closed while the message waited: there is nothing to answer.
					state.getCancellationToken().cancel();
					return null;
				}
				if (agentSession == null) {
					throw new IllegalStateException(
						"The conversation can no longer be written by '" + account.getName() + "'.");
				}
				if (store.isCancelRequested(waiting)) {
					state.getCancellationToken().cancel();
				}
			}

			ConversationBackend backend =
				agentSession == null ? null : ConversationBackendService.backendFor(agentSession.getSubject());
			// The turn as the send opened it: what must be on record however the run ends.
			Turn message = state.isWake() ? null : convLog.currentTurn();
			String result;
			if (waiting != null && state.getCancellationToken().isCancelled()) {
				// Stopped while it waited. Ended here, before a limit could refuse it or a backend receive
				// the message.
				endStopped(state, backend == null ? requestedAgent(state) : backend.agentName(), agentSession,
					chatState, logListener, listener);
				result = null;
			} else if (backend != null && state.isWake()) {
				// A lead turn for subagents' news is a turn of the framework's own agent, which does
				// not answer a conversation of a backend - not even when subagents it started before
				// the conversation went to the backend report back.
				Logger.info("No lead turn for subagent news in chat " + state.getSessionId()
					+ ": it is answered by the backend '" + backend.agentName() + "'.", ChatProcessor.class);
				discardCurrentTurn(convLog);
				return null;
			} else if (backend != null) {
				BackendTurn turn = new BackendTurn(state.getSessionId(), agentSession,
					account, userMessage != null ? userMessage.trim() : "", attachmentsOf(convLog, message));
				result = BackendRun.run(backend, turn, convLog, logListener, listener,
					state.getCancellationToken(), waiting);
			} else {
				Answer answer = runInternal(origin, state, chatState, convLog, logListener, interactionStore,
					listener, agentSession);
				if (answer == null) {
					// A lead turn that found no news: nothing ran.
					return null;
				}
				result = answer.text();
				if (state.getRefusal() != null) {
					recordRefused(state, chatState, message, result);
				}
			}
			state.setLastAgentResponse(result);
			state.setLastCitations(lastCitations(convLog));
			state.setLastAnswerTime(lastAnswerTime(convLog));

			state.addPendingMessage(new ChatMessage("Agent", result));

			// Flush pending messages (including agent response) into Chat before persisting,
			// so the persisted data includes the agent's response.
			applyPollUpdates(state, chatState.chat());

			// The run's chat, not the one the window shows by now.
			runtime.persistSettings(account);

			return firstExchange(origin, state, convLog, agentSession, userMessage, message);
		} finally {
			PendingInteractionRegistry.unregister(taskId);
			state.setLogListener(null);
			chatState.taskStore().setListener(null);
			state.setUserInteractionStore(null);
		}
	}

	/** The files of the user's message in the given turn; empty for no turn. */
	private static List<Part.FilePart> filesOf(Turn turn) {
		return turn == null ? List.of()
			: turn.userParts().stream().filter(Part.FilePart.class::isInstance).map(Part.FilePart.class::cast).toList();
	}

	/**
	 * The files of the user's message in the given turn with their content, as a
	 * {@link ConversationBackend} receives them.
	 *
	 * @throws IOException
	 *         If a file of the message cannot be read.
	 */
	private static List<AttachmentDto> attachmentsOf(ConversationLog log, Turn turn) throws IOException {
		List<AttachmentDto> result = new ArrayList<>();
		for (Part.FilePart file : filesOf(turn)) {
			BinaryData content = log.files().file(file.fileId());
			if (content == null) {
				throw new IOException("The file '" + file.name() + "' of the message is not available.");
			}
			result.add(AttachmentDto.create()
				.setFileName(file.name())
				.setMimeType(file.mediaType())
				.setSize(Math.toIntExact(file.size()))
				.setBase64Data(Base64.getEncoder().encodeToString(StreamUtilities.readStreamContents(content))));
		}
		return result;
	}

	/** The agent the message of the given run is sent to, for its record until the run starts. */
	private static String requestedAgent(AIProcessingState state) {
		String agent = state.getRunOptions() == null ? null : state.getRunOptions().agent();
		return agent != null && !agent.isBlank() ? agent.trim()
			: AgentFactory.getInstance().getEntryPointAgentName();
	}

	/**
	 * Ends a run that was stopped while it waited for a worker, like one that is stopped at work: the
	 * windows and the record are told that it started and was stopped.
	 */
	private static void endStopped(AIProcessingState state, String agentName, AgentSession session, ChatState chat,
			ConversationLogListener logListener, AgentEventListener listener) {
		ConversationLog log = logListener.log();
		ExecutionHandle handle = new ExecutionHandle();
		handle.setWaiting(state.getWaitingRun());
		try (ConversationLogListenerBinding.Binding binding = ConversationLogListenerBinding.bind(logListener)) {
			RunRecording recording = RunRecording.open(agentName, session, null, handle, log, listener);
			String runId = UUID.randomUUID().toString();
			recording.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), null));
			recording.onEvent(new AgentEvent.RunCompleted(runId, 0, Instant.now(), StopReason.ABORTED,
				TokenUsage.EMPTY, RunCosts.zero()));
			recording.finish(null);
		}
		state.setStopReason(StopReason.ABORTED);
		// The model goes on from the conversation the chat shows.
		ConversationLogReplay.rebuildMemory(log, chat.memory());
	}

	/**
	 * Ends the record of a run that was refused where it wanted to start, with the refusal as the
	 * answer to its message, so that the reloaded conversation shows what the user saw.
	 */
	private static void recordRefused(AIProcessingState state, ChatState chat, Turn message, String refusal) {
		if (message == null) {
			return;
		}
		ConversationLog log = state.getConversationLog();
		message.addAssistantPart(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), refusal));
		log.completeTurn();
		// The model goes on from the conversation the chat shows.
		ConversationLogReplay.rebuildMemory(log, chat.memory());
		endWaiting(state, message, ExecutionStatus.REJECTED, state.getStopReason(), refusal);
	}

	/**
	 * Ends the record of a run that ended before it started, with the error; does nothing for a run
	 * that started, whose recording has ended it.
	 *
	 * @param failure
	 *        Why the run did not start.
	 */
	private static void recordUnstarted(AIProcessingState state, Throwable failure) {
		Turn message = state.getMessage();
		AgentExecution waiting = state.getWaitingRun();
		if (message == null || waiting != null && !AgentExecutionStore.getInstance().isWaiting(waiting)) {
			return;
		}
		if (message.assistantParts().isEmpty()) {
			message.addAssistantPart(new Part.ErrorPart(UUID.randomUUID().toString(), Instant.now(),
				RunFailure.kind(failure), RunFailure.message(failure)));
		}
		ConversationLog log = state.getConversationLog();
		if (log.currentTurn() == message) {
			log.completeTurn();
		}
		endWaiting(state, message, ExecutionStatus.ERROR, StopReason.ERROR, RunFailure.message(failure));
	}

	/**
	 * Ends a run whose worker is not coming any more, because the chat threads are shut down: the
	 * message stays with the notice that it was interrupted, as after a restart of the application, and
	 * the conversation takes the next one.
	 *
	 * <p>
	 * A record that cannot be ended now is closed the same way when the {@link AgentExecutionStore}
	 * starts again.
	 * </p>
	 */
	private static void endInterrupted(AIProcessingState state) {
		try {
			state.setStopReason(StopReason.ERROR);
			ConversationLog log = state.getConversationLog();
			Turn message = state.getMessage();
			if (message == null) {
				discardCurrentTurn(log);
				return;
			}
			message.addAssistantPart(new Part.SystemPart(UUID.randomUUID().toString(), Instant.now(),
				Part.SystemEventType.INTERRUPTED, InterruptedTranscript.INTERRUPTED_DETAILS));
			if (log.currentTurn() == message) {
				log.completeTurn();
			}
			ConversationLogReplay.rebuildMemory(log, state.getChatState().memory());
			if (AgentExecutionStore.Module.INSTANCE.isActive()) {
				endWaiting(state, message, ExecutionStatus.ERROR, StopReason.ERROR,
					InterruptedTranscript.INTERRUPTED_DETAILS);
			}
		} finally {
			state.completeSuccessfully();
			state.markEnded();
		}
	}

	private static void endWaiting(AIProcessingState state, Turn message, ExecutionStatus status, StopReason reason,
			String text) {
		AgentExecution waiting = state.getWaitingRun();
		if (waiting == null) {
			return;
		}
		try {
			AgentExecutionStore.getInstance().endWaitingRun(waiting, status, reason, text,
				ConversationLogSerializer.toDtos(List.of(message)).get(0));
		} catch (RuntimeException ex) {
			Logger.error("The end of a run that did not start was not recorded: " + ex.getMessage(), ex,
				ChatProcessor.class);
		}
	}

	/**
	 * The first message of the chat with its answer, or <code>null</code> when the chat gets no title
	 * from this run: it did not answer the first message, it ended without an answer, or the chat has
	 * a title of its own.
	 *
	 * <p>
	 * A run without a window belongs to a program that has named its chat.
	 * </p>
	 */
	private static ChatTitleService.FirstExchange firstExchange(RunOrigin origin, AIProcessingState state,
			ConversationLog convLog, AgentSession session, String userMessage, Turn message) {
		String answer = state.getLastAgentResponse();
		String provisional = state.getProvisionalTitle();
		if (ChatTitleService.agent() == null || session == null || provisional == null
			|| state.isWake() || origin.windowless() || convLog.turnCount() != 1
			|| state.getRefusal() != null || state.getCancellationToken().isCancelled()
			|| !answered(state.getEndReason()) || answer == null || answer.isBlank()
			// Saves the call of the model; what decides is the title at the time of the write.
			|| !provisional.equals(session.getTitle())) {
			return null;
		}
		List<String> files = filesOf(message).stream().map(Part.FilePart::name).filter(Objects::nonNull).toList();
		return new ChatTitleService.FirstExchange(session, provisional, userMessage == null ? "" : userMessage,
			files, answer);
	}

	/** Whether a run that ended for the given reason has answered its message. */
	private static boolean answered(StopReason reason) {
		return reason == StopReason.COMPLETE || reason == StopReason.MAX_TURNS || reason == StopReason.OUTPUT_LIMIT;
	}

	/**
	 * What a run of the framework's own agent answered.
	 *
	 * @param text
	 *        The answer text; may be <code>null</code>, e.g. for a stopped run.
	 */
	private record Answer(String text) {
		// Plain data.
	}

	/**
	 * Answers the run's message with the framework's own agent - the agent, model and MCP servers
	 * chosen in the chat, with the chat's plan, skills, tool catalog and subagents.
	 *
	 * @return The answer, or <code>null</code> when the run is a lead turn that found no news and
	 *         nothing ran.
	 */
	private static Answer runInternal(RunOrigin origin, AIProcessingState state,
			ChatState chatState, ConversationLog convLog, ConversationLogListener logListener,
			UserInteractionStore interactionStore, AgentEventListener listener, AgentSession agentSession)
			throws Exception {
		ConversationMemory conversationMemory = chatState.memory();
		TaskStore taskStore = chatState.taskStore();

		// Ordered, because the order is what the next run restores the tool catalog in: a catalog
		// restored in another order sends the same tools as different bytes (Gitea #346).
		Set<String> loadedSkills = Collections.synchronizedSet(new LinkedHashSet<>());
		loadedSkills.addAll(chatState.loadedSkills());

		// One token per run, shared by the tool context, the transaction scope and the run's
		// thread-local environment. The state owns it from the moment the run is registered, so a
		// stop that comes before this thread got here - the run still queued, or just starting -
		// is not lost: the loop finds the token cancelled before its first turn.
		CancellationToken cancellationToken = state.getCancellationToken();

		// The turn this run answers, for the per-turn context block: the framework states it beside
		// the page's facts, and nothing between here and AgentFactory.buildConfig would carry it.
		Turn currentTurn = convLog.currentTurn();
		int turnNumber = currentTurn == null ? 0 : currentTurn.turnNumber();

		try (AgentEnvironment env = AgentEnvironment.open(logListener, taskStore, interactionStore,
				loadedSkills, cancellationToken);
				RunFactsBinding.Binding factsBinding =
					RunFactsBinding.bind(state.getFacts(), turnNumber);
				RunLimits.Reuse spendReading = RunLimits.reuse(state.getSpendReading())) {

			AgentFactory agentFactory = AgentFactory.getInstance();
			Conversation conversation = conversationMemory.conversation();

			if (!state.isWake()) {
				// What a replay of the recorded turn gives the model, so that a reloaded conversation
				// says the same.
				for (Message message : ConversationLogReplay.userMessages(convLog, currentTurn)) {
					conversation.add(message);
				}
			}

			// Build ToolContext with real security, approval, and transaction scope
			ToolContext toolContext =
				buildToolContext(interactionStore, origin, chatState, state.getSubject(), cancellationToken);
			// The message is on record since it was sent; the run continues that record.
			toolContext.executionHandle().setWaiting(state.getWaitingRun());

			// Run the agent chosen in the chat UI, or - when the request names none - the one this
			// account may run. Resolved exactly as the chat's capabilities report it and as the pre-check
			// of the send asks about it: a client that is told one entry point and runs another is
			// refused for an agent nobody chose. Falls back to the configured entry point when this
			// account may run nothing, so that the refusal below is the ordinary one.
			ChatRunOptions options = state.getRunOptions();
			if (options == null) {
				options = ChatRunOptions.DEFAULT;
			}
			String entryPointAgent = options.agent() != null && !options.agent().isBlank()
				? options.agent().trim()
				: defaultAgent(toolContext, agentFactory);
			List<String> mcpOverride = options.mcpOverride() ? options.mcpServers() : null;
			AgentFactory.RunOverrides runOverrides =
				new AgentFactory.RunOverrides(options.model(), mcpOverride, options.effort());

			taskStore.setListener(listener);
			// The run's own chat, not whatever the window shows by now: a lead turn reads its news
			// from here, and must not be handed another chat's.
			SubagentJobRegistry subagentRegistry = state.getRuntime().subagentRegistry(state.getAccount());
			ToolRegistry sessionRegistry = chatState.toolRegistry();

			// The agent's plan is in-memory state of the run; mirroring it onto AgentTask rows is
			// what makes it survive a reload and lets a model-bound view show it while the run is
			// still going.
			try (SubagentRegistryBinding.Binding saBind = SubagentRegistryBinding.bind(subagentRegistry);
					AgentTaskMirror taskMirror =
						AgentTaskMirror.attach(taskStore, agentSession, toolContext.executionHandle())) {
				if (state.isWake() && !openWithNews(convLog, conversation, toolContext, listener)) {
					return null;
				}
				try {
					AgentRunner.RecordedRun runResult = AgentRunner.runTurn(entryPointAgent, conversation,
						conversationMemory, toolContext, listener, sessionRegistry, convLog, agentSession,
						runOverrides);
					if (ToolRegistryReloadFlag.consume()) {
						// A tool modified a service that affects the tool catalog (e.g. FrameworkWiringTool
						// or ScriptToolAuthoringTool). Discard the cached registry so the next turn
						// rebuilds it from the updated service configuration.
						chatState.setToolRegistry(null);
					} else {
						chatState.setToolRegistry(runResult.registry());
					}
					// Replaced rather than merged: the run's set is authoritative, and a skill the
					// catalog evicted has to disappear from the session too, or the next run restores
					// tools that are no longer loaded.
					chatState.loadLoadedSkills(loadedSkills);
					AgentResult agentResult = runResult.result();
					state.setStopReason(agentResult == null ? null : agentResult.stopReason());
					if (agentResult != null && agentResult.stopReason() == StopReason.ERROR) {
						state.setFailure(
							RunFailure.userMessageKey(agentResult.errorMessage(), state.getProviderErrorKey()));
					}
					return new Answer(withStopNotice(runResult.response(), agentResult, toolContext));
				} catch (RunLimitExceededException ex) {
					// A ceiling of this installation, not a failure: the account's budget was already
					// spent when the run wanted to start, or the last free slot went to another request
					// between the pre-check and here. Said as the agent's own answer, because that is
					// where the user is looking - notifyError would report it as a broken application.
					Logger.info("Chat run not started: " + ex.getMessage(), ChatProcessor.class);
					// A spent budget is the same limit a run reaches while it works; a ceiling of
					// concurrent runs is a passing state of the installation and no stop of an agent loop.
					state.setStopReason(ex.isTemporary() ? null : StopReason.BUDGET_EXHAUSTED);
					state.setRefusal(ex.reason());
					return new Answer(Resources.getInstance().getString(ex.reason()));
				}
			}
		}
	}

	/**
	 * Opens a lead turn that was started without a user message with the subagents' news, and tells
	 * the windows why the turn started.
	 *
	 * @return Whether there was news. When there was none - a turn of the user's read it in between -
	 *         the empty turn is taken out of the log again and nothing runs.
	 */
	private static boolean openWithNews(ConversationLog convLog, Conversation conversation,
			ToolContext toolContext, AgentEventListener listener) {
		List<SubagentNews> news = AgentLoop.injectSubagentNews(conversation, toolContext);
		if (news.isEmpty()) {
			discardCurrentTurn(convLog);
			return false;
		}
		int asking = (int) news.stream().filter(item -> item.reason() == SubagentNews.Reason.ASKS).count();
		listener.onEvent(new AgentEvent.LeadWoken("", 0, Instant.now(), news.size() - asking, asking, news));
		return true;
	}

	/**
	 * Applies poll updates for the given state to the chat. Forgets the run in its conversation when
	 * processing is done.
	 *
	 * <p>
	 * Called by the run when it has produced its answer, and whenever the {@code run_state} frame of a
	 * window is built ({@link com.top_logic.ai.chat.api.RunStateFrame}), so that a run that ended
	 * without reaching its end - an error - is forgotten too.
	 * </p>
	 */
	public static boolean applyPollUpdates(AIProcessingState state, Chat chat) {
		if (state == null) {
			return false;
		}

		// Synchronize on the state to prevent concurrent calls (from the run itself, from building
		// the run_state frame of a window, or from overlapping attaches) from double-processing.
		synchronized (state) {
			boolean hasUpdates = false;
			String currentTaskId = state.getCurrentTaskId();

			// Check for new messages (agent response when task completes)
			List<ChatMessage> newMessages = state.consumePendingMessages();
			if (!newMessages.isEmpty()) {
				for (ChatMessage msg : newMessages) {
					chat.addMessage(msg);
				}
				hasUpdates = true;
			}

			// Check for completion
			if (!state.isProcessing()) {
				Throwable error = state.getError();
				if (error != null) {
					String errorMsg = "Error: " + ExceptionUtil.reason(error);
					if (error instanceof InterruptedException) {
						errorMsg = "Processing was cancelled";
					}
					chat.addMessage(new ChatMessage("AI", errorMsg));
					hasUpdates = true;
				}
				if (state.getRuntime() != null) {
					state.getRuntime().removeRun(currentTaskId);
				}
			}
			return hasUpdates;
		}
	}

	/**
	 * Shared send logic: adds user message, starts task, submits background orchestrator.
	 * Real-time updates are delivered to the chat UIs observing the conversation (see
	 * {@link ConversationRuntime#addHandler(ChatEventHandler)}).
	 *
	 * <p>
	 * The run acts as the account of its origin ({@link RunOrigin#account()}), never as the person of
	 * the window it is sent in.
	 * </p>
	 *
	 * @param runtime
	 *        The conversation the message is sent in.
	 * @param origin
	 *        Who sends the message, and from where. With a window
	 *        ({@link RunOrigin#userSession()}), the run works in a sub-session derived from it, so
	 *        that its tools operate on the window's UI. Without one, it runs in a session of its own
	 *        with the account's language and time zone, and its tools reach no window.
	 * @param userName
	 *        Display name of the user sending the message.
	 * @param userMessage
	 *        The message text.
	 * @param attachments
	 *        File attachments sent with the message; may be null or empty.
	 * @return The send result (task ID, or busy/error); never null.
	 */
	public static SendResult sendMessage(ConversationRuntime runtime, RunOrigin origin,
			String userName, String userMessage, List<AttachmentDto> attachments) {
		return sendMessage(runtime, origin, userName, userMessage, attachments, ChatRunOptions.DEFAULT);
	}

	/**
	 * Sends a user message with optional agent / model / MCP overrides from the chat UI.
	 */
	public static SendResult sendMessage(ConversationRuntime runtime, RunOrigin origin,
			String userName, String userMessage, List<AttachmentDto> attachments, ChatRunOptions options) {
		return sendMessage(runtime, origin, userName, userMessage, attachments, options, List.of());
	}

	/**
	 * Sends a user message, together with what the page states about the situation it is asked in.
	 *
	 * <p>
	 * The facts were computed on the server, from the chat element's {@code <context>} configuration
	 * and this page's channels. They are the seam between the application and the model: the harness
	 * renders the stable ones into the system prompt, and the message text stays exactly what the
	 * user wrote - in the bubble, in the log and in the request.
	 * </p>
	 *
	 * @param facts
	 *        What the page states; never {@code null}, may be empty.
	 */
	public static SendResult sendMessage(ConversationRuntime runtime, RunOrigin origin,
			String userName, String userMessage, List<AttachmentDto> attachments, ChatRunOptions options,
			List<EnvironmentFact> facts) {
		return sendMessage(runtime, origin, userName, userMessage, attachments, options, facts,
			RunLimits.spendReading(origin.account()));
	}

	/**
	 * {@link #sendMessage(ConversationRuntime, RunOrigin, String, String, List, ChatRunOptions, List)}
	 * for a caller that asked {@link #noRoomReason(Person, RunLimits.SpendReading, ChatRunOptions)}
	 * itself: the send and its run go on with the caller's reading of the account's spend.
	 *
	 * <p>
	 * The message is stored with its files, as files of the sender, before this returns, also when its run
	 * waits for a free worker ({@link AgentExecutionStore#recordWaitingRun}). A send that is refused leaves
	 * neither a file nor a message in the conversation.
	 * </p>
	 *
	 * @param spendReading
	 *        The reading the caller's pre-check took, see {@link RunLimits#spendReading}.
	 */
	public static SendResult sendMessage(ConversationRuntime runtime, RunOrigin origin,
			String userName, String userMessage, List<AttachmentDto> attachments, ChatRunOptions options,
			List<EnvironmentFact> facts, RunLimits.SpendReading spendReading) {
		return send(runtime, origin, userName, userMessage, attachments == null ? List.of() : attachments, null,
			options, facts, spendReading);
	}

	/**
	 * Which turn of a conversation a message takes the place of.
	 *
	 * @param turn
	 *        The turn that is removed with everything after it when the message is sent;
	 *        <code>null</code> to remove nothing.
	 * @param files
	 *        The files of the removed message the new one takes over; the others are deleted.
	 * @param edited
	 *        Whether the user changed the message, see {@link Turn#edited()}.
	 */
	public record Replacement(Turn turn, List<Part.FilePart> files, boolean edited) {

		/** Creates a {@link Replacement}. */
		public Replacement {
			files = List.copyOf(files);
		}
	}

	/**
	 * Sends a message in the place of an earlier one.
	 *
	 * <p>
	 * The earlier turn and everything after it are removed only when the run is sure to start: a send
	 * that does not start one leaves the conversation as it was.
	 * </p>
	 *
	 * @return The result, with the number of {@link SendResult#getRemovedTurns() removed turns}.
	 * @see #sendMessage(ConversationRuntime, RunOrigin, String, String, List, ChatRunOptions, List,
	 *      RunLimits.SpendReading)
	 */
	public static SendResult resendMessage(ConversationRuntime runtime, RunOrigin origin,
			String userName, String userMessage, Replacement replacement, ChatRunOptions options,
			List<EnvironmentFact> facts, RunLimits.SpendReading spendReading) {
		return send(runtime, origin, userName, userMessage, List.of(), replacement, options, facts, spendReading);
	}

	/**
	 * @param attachments
	 *        The files to store; empty for a message that replaces another one.
	 * @param replacement
	 *        What the message replaces, <code>null</code> for a further message.
	 */
	private static SendResult send(ConversationRuntime runtime, RunOrigin origin,
			String userName, String userMessage, List<AttachmentDto> attachments, Replacement replacement,
			ChatRunOptions options, List<EnvironmentFact> facts, RunLimits.SpendReading spendReading) {
		Person account = origin.account();
		TLSubSessionContext userSession = origin.userSession();
		// The window the message is sent in. A chat started by background work for the window - a
		// run of its chat, a tool of that run - names the window by a sub-session derived from it.
		TLSubSessionContext window = userSession == null ? null : ReactWindowRegistry.windowSubSession(userSession);
		AIProcessingState state;
		ChatState chat;
		String sessionId;
		ChatRunOptions runOptions = options != null ? options : ChatRunOptions.DEFAULT;
		ChatRunOptions agentOptions = answeredByBackend(runtime.sessionId(), account) ? null : runOptions;
		readSpendOutsideTheLock(account, spendReading, agentOptions);
		// Everything below and the whole run go to the given conversation, also when the window
		// switches to another one meanwhile (#844).
		// Taken with every other send into the conversation, from whatever window, and with the lead
		// turn a subagent's news starts, so that no two of them find the conversation idle and start a
		// turn each.
		synchronized (runtime.sendLock()) {
			chat = runtime.chatState(account);
			sessionId = chat.sessionId();
			// Busy is per conversation: a run in another conversation does not block this one, a run
			// of this one blocks every window.
			if (runtime.isBusy()) {
				chat.chat().addMessage(new ChatMessage("System", "Please wait for the current response to complete."));
				return SendResult.busy();
			}

			ResKey noRoom = noRoomKey(account, spendReading, agentOptions);
			if (noRoom != null) {
				return SendResult.rejected(noRoom);
			}

			runtime.persistSettings(account);

			// Evict any dead state left over from a prior run of this conversation so it cannot shadow
			// the new run (which would swallow the new run's ask-user questions). Prior runs' final
			// events have already been flushed by this point.
			runtime.evictEndedRuns();

			state = registerRun(runtime, chat, account, false);
		}

		// From here on the conversation is busy: nobody else changes its turns until the run has ended
		// or the send has given up.
		String taskId = state.getCurrentTaskId();
		CompletableFuture<Boolean> prepared = new CompletableFuture<>();
		Future<?> future = null;
		boolean started = false;
		try {
			// Read here, on the thread of the send, and handed to the run as a value: the run's thread may
			// see an older state of a session that was created just before the send.
			TLObject subject = runOptions.subject() != null ? runOptions.subject()
				: sessionSubject(sessionId, account);
			prepareRun(state, runOptions, facts, subject, spendReading);
			state.setConversationLog(chat.log());
			String messageText = userMessage != null ? userMessage.trim() : "";
			state.setProvisionalTitle(ChatTitles.provisional(messageText));

			// The observers of the conversation are looked up by the background task
			// (executeOrchestrator), not here: a chat control may start observing the conversation
			// between the send and the start of the run.

			// The worker is asked for before the conversation changes, because it can be refused. The
			// run itself begins when the message is in the conversation.
			AIBackgroundTask task = new AIBackgroundTask(origin, state, userMessage, window);
			Runnable run = () -> {
				if (prepared.join().booleanValue()) {
					state.closeMarkerWatch();
					task.run();
				}
			};
			future = ChatRunExecutor.submit(run,
				position -> announceWaiting(runtime, state, sessionId, position),
				() -> prepared.thenAccept(sent -> {
					if (sent.booleanValue()) {
						state.closeMarkerWatch();
						endInterrupted(state);
					}
				}));
			state._backgroundTask = future;

			int removedTurns = recordMessage(state, chat, account, userName, messageText, attachments, replacement);
			// From here on the message is in the conversation, and its run answers it.
			started = true;

			ChatEventHandler.AnsweredTurn sent = answeredTurn(state.getMessage());
			for (ChatEventHandler handler : runtime.handlers()) {
				handler.sendMessageSent(sent);
			}

			// A stop while the run waits ends it at once, also one requested with the cancel marker.
			Future<?> waiting = future;
			state.getCancellationToken().onCancel(() -> ChatRunExecutor.stopWaiting(waiting, run));
			state.watchMarker();

			runtime.setLastSend(new LastSend(new WeakReference<>(window), account,
				state.getRunOptions(), state.getFacts(), sessionId, state.getSubject()));
			SubagentWaker waker = runtime.subagentWaker();
			if (waker != null) {
				waker.userSent();
			}
			return SendResult.ok(taskId, removedTurns, sent.files());
		} catch (ChatRunExecutor.NoRoom ex) {
			// The pre-check above said there was room and another request took it in between.
			Logger.info("Chat run refused for '" + userName + "': " + ex.getMessage(), ChatProcessor.class);
			return SendResult.rejected(I18NConstants.TOO_MANY_RUNS_IN_PROGRESS);
		} catch (RuntimeException ex) {
			Logger.error("The message of '" + userName + "' was not sent: " + ex.getMessage(), ex,
				ChatProcessor.class);
			if (!started && state.getWaitingRun() != null) {
				// The message is on record already, and no run is going to answer it.
				recordUnstarted(state, ex);
			}
			return SendResult.failed();
		} finally {
			if (!started) {
				if (future != null) {
					ChatRunExecutor.withdraw(future);
				}
				state.completeSuccessfully();
				state.markEnded();
				runtime.removeRun(taskId);
			}
			prepared.complete(Boolean.valueOf(started));
		}
	}

	/**
	 * Puts the message into the conversation, on record first and then into the live conversation, as
	 * the turn its run answers.
	 *
	 * <p>
	 * One transaction stores the message with its files as a run that waits, and removes what the
	 * message replaces ({@link AgentExecutionStore#recordWaitingRun}). When it fails, nothing has
	 * changed. A message with neither files nor a replacement in a conversation that is not stored, or
	 * that the account may not write, goes to its run without a record.
	 * </p>
	 *
	 * <p>
	 * Three things hold a copy of a conversation, and all three have to forget a replaced turn and
	 * everything after it: the recorded turns in the knowledge base, the conversation log the UI is
	 * rebuilt from, and the conversation memory the model is given. Ratings of removed turns go with
	 * them - they describe answers that no longer exist - and the chat's token total drops by the runs
	 * that went.
	 * </p>
	 *
	 * @return How many turns were removed.
	 */
	private static int recordMessage(AIProcessingState state, ChatState chat, Person account, String userName,
			String text, List<AttachmentDto> attachments, Replacement replacement) {
		ConversationLog log = chat.log();
		String sessionId = chat.sessionId();
		List<Turn> turns = log.turns();
		boolean replaces = replacement != null && replacement.turn() != null;
		int index = replaces ? turns.indexOf(replacement.turn()) : turns.size();
		if (index < 0) {
			throw new IllegalStateException("The message to replace is no longer part of the conversation.");
		}

		Part.TextPart textPart = new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), text);
		boolean edited = replacement != null && replacement.edited();
		Turn sent = new Turn(UUID.randomUUID().toString(), index == 0 ? 1 : turns.get(index - 1).turnNumber() + 1);
		sent.setEdited(edited);
		state.setMessage(sent);
		Function<List<Part.FilePart>, PersistedTurn> message = stored -> {
			List<Part> parts = new ArrayList<>();
			parts.add(textPart);
			parts.addAll(stored);
			if (replacement != null) {
				parts.addAll(replacement.files());
			}
			sent.setUserParts(parts);
			return ConversationLogSerializer.toDtos(List.of(sent)).get(0);
		};

		boolean needsRecord = !attachments.isEmpty() || replaces && sessionId != null;
		AgentSession session =
			needsRecord ? writableSession(sessionId, account) : resolveAgentSession(sessionId, account);
		if (session == null && AgentExecutionStore.Module.INSTANCE.isActive()
			&& AgentExecutionStore.getInstance().forgetIfDeleted(sessionId)) {
			throw new IllegalStateException("The conversation is deleted.");
		}
		if (session == null) {
			message.apply(List.of());
		} else {
			ConversationBackend backend = ConversationBackendService.backendFor(session.getSubject());
			if (replaces && backend != null) {
				// A backend gets the files themselves. One that is gone cannot be sent again.
				requireAvailable(log, replacement.files());
			}
			state.setWaitingRun(AgentExecutionStore.getInstance().recordWaitingRun(session,
				backend == null ? requestedAgent(state) : backend.agentName(),
				new WaitingMessage(account, contents(attachments), message,
					replaces ? index : WaitingMessage.KEEP_ALL, replacement == null ? Set.of()
						: replacement.files().stream().map(Part.FilePart::fileId).collect(Collectors.toSet()))));
			// The message was committed on the store's writer thread.
			HistoryUtils.updateSessionRevision();
		}

		int removed = 0;
		if (replaces) {
			removed = chat.removeTurnsFrom(index);
			if (session != null) {
				chat.setTokenUsage(ChatHistoryService.tokenUsage(session));
			}
		}
		openTurn(state, chat, userName, text, sent);
		return removed;
	}

	/** The content of the given attachments, each with its name and media type. */
	private static List<BinaryData> contents(List<AttachmentDto> attachments) {
		List<BinaryData> result = new ArrayList<>(attachments.size());
		for (AttachmentDto attachment : attachments) {
			result.add(BinaryDataFactory.createBinaryData(Base64.getDecoder().decode(attachment.getBase64Data()),
				ImageContent.normalizeMediaType(attachment.getMimeType()), attachment.getFileName()));
		}
		return result;
	}

	private static void requireAvailable(ConversationLog log, List<Part.FilePart> files) {
		for (Part.FilePart file : files) {
			if (log.files().file(file.fileId()) == null) {
				throw new IllegalStateException("The file '" + file.name() + "' of the message is not available.");
			}
		}
	}

	private static AgentSession writableSession(String sessionId, Person account) {
		AgentSession session = resolveAgentSession(sessionId, account);
		if (session == null) {
			throw new IllegalStateException("The conversation cannot be written by '" + account.getName() + "'.");
		}
		return session;
	}

	/** Puts the message into the live conversation, as the turn its run answers. */
	private static void openTurn(AIProcessingState state, ChatState chat, String userName, String text, Turn sent) {
		List<Part.FilePart> files = filesOf(sent);
		List<ChatMessage.AttachmentMetadata> metadata = new ArrayList<>(files.size());
		for (Part.FilePart file : files) {
			metadata.add(new ChatMessage.AttachmentMetadata(file.name(), file.mediaType(),
				Math.toIntExact(file.size())));
		}
		chat.chat().addMessage(new ChatMessage(userName, text, sent.timestamp(), metadata));

		Turn turn = chat.log().startTurn(sent.id(), sent.timestamp());
		turn.setUserParts(sent.userParts());
		turn.setEdited(sent.edited());
		state.setMessage(turn);
	}

	/**
	 * The notice that a run waits at the given place of the queue; empty for {@code 0}, no place.
	 *
	 * @param resources
	 *        The language of the window that shows the notice.
	 */
	public static String waitingText(Resources resources, int position) {
		return position <= 0 ? "" : resources.getString(
			com.top_logic.ai.chat.layout.I18NConstants.WAITING_FOR_WORKER__POSITION.fill(Integer.valueOf(position)));
	}

	/**
	 * Tells the windows of the conversation where the run of a send waits for a free worker, or that it
	 * waits no longer. Every window words the notice in its own language
	 * ({@link #waitingText(Resources, int)}).
	 *
	 * <p>
	 * Kept on the run's state as well, so that a window that connects while the run waits finds the
	 * notice in its {@code run_state} frame.
	 * </p>
	 *
	 * @param position
	 *        The run's place in the queue, counted from {@code 1}; {@code 0} when it no longer waits.
	 */
	private static void announceWaiting(ConversationRuntime runtime, AIProcessingState state, String sessionId,
			int position) {
		RunWaitingEvent event = RunWaitingEvent.create()
			.setSessionId(sessionId == null ? "" : sessionId)
			.setPosition(position);
		state.setWaiting(position > 0 ? event : null);
		for (ChatEventHandler handler : runtime.handlers()) {
			handler.sendRunWaiting(event);
		}
	}

	/**
	 * Starts a turn of the lead in the given conversation that opens with its subagents' news rather
	 * than with a message of the user.
	 *
	 * <p>
	 * The turn runs as the user's last message in the conversation did: as that account, in that
	 * window, with the agent, model and facts it was sent with. It is recorded as a turn without user
	 * text, and the windows draw it with a line saying that subagents reported back.
	 * </p>
	 *
	 * @return Whether the turn was started; <code>false</code> when no window of that account shows
	 *         the conversation, the window of the last message is gone, a turn of it runs already, or
	 *         the installation has no room.
	 */
	static boolean sendWake(ConversationRuntime runtime) {
		LastSend last = runtime.lastSend();
		String sessionId = runtime.sessionId();
		if (last == null || sessionId == null) {
			return false;
		}
		TLSubSessionContext userSession = last.userSession().get();
		Person account = last.account();
		if (userSession == null || account == null) {
			return false;
		}
		if (!runtime.isShownTo(account)) {
			// Nobody would see the turn.
			return false;
		}
		AIProcessingState state;
		String taskId;
		RunLimits.SpendReading spendReading = RunLimits.spendReading(account);
		readSpendOutsideTheLock(account, spendReading, last.options());
		ChatState chat;
		synchronized (runtime.sendLock()) {
			if (runtime.isBusy() || noRoomReason(account, spendReading, last.options()) != null) {
				return false;
			}
			chat = runtime.chatState(account);
			runtime.evictEndedRuns();
			state = registerRun(runtime, chat, account, true);
			taskId = state.getCurrentTaskId();
		}
		prepareRun(state, last.options(), last.facts(), last.subject(), spendReading);

		ConversationLog convLog = chat.log();
		convLog.startTurn().setUserParts(List.of());
		state.setConversationLog(convLog);

		try {
			AIBackgroundTask run =
				new AIBackgroundTask(RunOrigin.window(userSession, account), state, null, userSession);
			Future<?> waiting = ChatRunExecutor.submit(run, position -> {
				// Nobody sent a message that waits.
			}, () -> endInterrupted(state));
			state._backgroundTask = waiting;
			state.getCancellationToken().onCancel(() -> ChatRunExecutor.stopWaiting(waiting, run));
		} catch (ChatRunExecutor.NoRoom ex) {
			discardCurrentTurn(convLog);
			state.completeSuccessfully();
			state.markEnded();
			runtime.removeRun(taskId);
			return false;
		}
		Logger.info("Started a lead turn for subagent news in chat " + sessionId + ".", ChatProcessor.class);
		return true;
	}

	/**
	 * Reads the account's spend into the given reading now, before the caller takes
	 * {@link ConversationRuntime#sendLock()}.
	 *
	 * <p>
	 * The reading sums usage records on the store's writer thread, and
	 * {@link #noRoomReason(Person, RunLimits.SpendReading, ChatRunOptions)} asks it under the lock. The
	 * lock orders a send against a wake of the same chat; it does not guard the spend, which runs
	 * change without it. Read here, the check under the lock finds the reading taken and the other
	 * side of the lock does not wait on the writer thread. Reads nothing where no budget applies.
	 * </p>
	 */
	private static void readSpendOutsideTheLock(Person account, RunLimits.SpendReading reading,
			ChatRunOptions options) {
		budgetRefusal(account, reading, options);
	}

	/**
	 * Why a budget or a usage limit refuses the run, or <code>null</code>.
	 *
	 * @param options
	 *        The agent and the model of the run, or <code>null</code> when a {@link ConversationBackend}
	 *        answers instead of an agent.
	 */
	private static ResKey budgetRefusal(Person account, RunLimits.SpendReading reading, ChatRunOptions options) {
		return options == null ? RunLimits.budgetRefusal(account, reading)
			: AgentFactory.budgetRefusal(account, reading, options.agent(), options.model());
	}

	/**
	 * Whether a {@link ConversationBackend} answers the given conversation; <code>false</code> without
	 * looking while no limit is configured, which is all that depends on it.
	 */
	private static boolean answeredByBackend(String sessionId, Person account) {
		if (RunLimitSettings.limits().isEmpty()) {
			return false;
		}
		TLObject subject = sessionId == null ? null : sessionSubject(sessionId, account);
		return subject != null && ConversationBackendService.backendFor(subject) != null;
	}

	/**
	 * Creates the processing state of a new run of the given conversation and registers it with the
	 * conversation.
	 *
	 * <p>
	 * Called under {@link ConversationRuntime#sendLock()}: once registered, the conversation counts as
	 * busy for the other side of the lock.
	 * </p>
	 *
	 * @param account
	 *        The account the run acts as.
	 * @param wake
	 *        Whether the run is a lead turn started for subagents' news rather than by the user.
	 */
	private static AIProcessingState registerRun(ConversationRuntime runtime, ChatState chat, Person account,
			boolean wake) {
		AIProcessingState state = new AIProcessingState();
		state.setWake(wake);
		state.startProcessing();
		String taskId = UUID.randomUUID().toString();
		state.setCurrentTaskId(taskId);
		// Before it is registered: that is what the other side of the lock asks for.
		state.setSessionId(chat.sessionId());
		state.setChatState(chat);
		state.setRuntime(runtime);
		state.setAccount(account);
		runtime.addRun(taskId, state);
		return state;
	}

	/** Hands a registered run what it is started with. */
	private static void prepareRun(AIProcessingState state, ChatRunOptions options,
			List<EnvironmentFact> facts, TLObject subject, RunLimits.SpendReading spendReading) {
		state.setRunOptions(options);
		state.setFacts(facts);
		state.setSubject(subject);
		state.setSpendReading(spendReading);
	}

	/**
	 * The subject of the given chat session, or <code>null</code> if the given account may not read
	 * the session.
	 */
	private static TLObject sessionSubject(String sessionId, Person person) {
		if (sessionId == null) {
			return null;
		}
		return ChatHistoryService.findAccessibleSession(sessionId, person,
			SimpleBoundCommandGroup.READ) instanceof AgentSession session ? session.getSubject() : null;
	}

	/** Takes the turn just opened out of the log again, for a run that is not going to fill it. */
	private static void discardCurrentTurn(ConversationLog convLog) {
		int index = convLog.turns().indexOf(convLog.currentTurn());
		if (index >= 0) {
			convLog.removeFrom(index);
		}
	}

	/**
	 * How the {@link SubagentWaker} of the given conversation starts a turn and tells the user.
	 *
	 * @param runtime
	 *        The conversation.
	 * @param responder
	 *        The account the subagents work for, whose windows are told that no more turns are
	 *        started.
	 */
	static SubagentWaker.Host wakeHost(ConversationRuntime runtime, Person responder) {
		return new SubagentWaker.Host() {
			@Override
			public boolean leadRuns() {
				return runtime.isBusy();
			}

			@Override
			public boolean wake() {
				return sendWake(runtime);
			}

			@Override
			public void wakesExhausted(int wakes) {
				for (ChatEventHandler handler : runtime.handlersOf(responder)) {
					try {
						handler.sendWakesExhausted(wakes);
					} catch (RuntimeException ex) {
						Logger.error("Could not tell a window that subagent news waits.", ex,
							ChatProcessor.class);
					}
				}
			}
		};
	}

	/**
	 * Why this installation has no room for another run of this account right now, in the user's
	 * language, or <code>null</code> if it has.
	 *
	 * <p>
	 * Asked before anything of the request has been written down, so that a send with no room costs
	 * the user a sentence and nothing else - no message in a transcript with no answer under it, no
	 * turn removed by a regenerate that then does not happen.
	 * </p>
	 *
	 * <p>
	 * <b>Usually <code>null</code>.</b> An installation that configured no ceiling has room for
	 * every send, and one that configured a ceiling queues behind it; this answers a reason only
	 * where the {@code <capacity>} section asked for a refusal - a bounded chat queue, or a
	 * per-account cap - or where the account has spent a budget or a limit of the {@code <budget>} section.
	 * </p>
	 *
	 * <p>
	 * <b>Not the gate.</b> {@code AgentFactory} refuses the run whatever this says, and the pool
	 * refuses the submit; this exists so that the ordinary case reads as information rather than as
	 * a turn that failed. Between this answer and the run, another request can take the last place.
	 * </p>
	 */
	public static String noRoomReason(Person account) {
		return noRoomReason(account, RunLimits.spendReading(account), ChatRunOptions.DEFAULT);
	}

	/**
	 * {@link #noRoomReason(Person)} on a reading of the account's spend that the send
	 * shares with its other budget checks, so that one send reads the spend once (#835).
	 *
	 * @param spendReading
	 *        The send's reading, see {@link RunLimits#spendReading}.
	 * @param options
	 *        The agent and the model of the run, which the usage limits may apply to; <code>null</code>
	 *        when a {@link ConversationBackend} answers instead of an agent.
	 */
	public static String noRoomReason(Person account, RunLimits.SpendReading spendReading,
			ChatRunOptions options) {
		ResKey noRoom = noRoomKey(account, spendReading, options);
		return noRoom == null ? null : Resources.getInstance().getString(noRoom);
	}

	/**
	 * {@link #noRoomReason(Person, RunLimits.SpendReading, ChatRunOptions)} as a key, for a
	 * {@link SendResult#rejected(ResKey) rejected send}.
	 */
	private static ResKey noRoomKey(Person account, RunLimits.SpendReading spendReading, ChatRunOptions options) {
		if (!ChatRunExecutor.hasRoom()) {
			Logger.info("Chat run refused: " + ChatRunExecutor.noRoomDescription(), ChatProcessor.class);
			return I18NConstants.TOO_MANY_RUNS_IN_PROGRESS;
		}
		ResKey capRefusal = RunLimits.concurrencyRefusal(account);
		if (capRefusal == null) {
			// A budget that is spent refuses the run where it starts too, but there no answer is
			// written under which the chat could show the sentence (#722).
			capRefusal = budgetRefusal(account, spendReading, options);
		}
		return capRefusal;
	}

	/**
	 * Resolves the {@link AgentSession} a run is recorded against, or <code>null</code> if this
	 * person may not write it (recording is then skipped for the run).
	 *
	 * <p>
	 * This is where a turn is written into a transcript, so the right to write is asked again here
	 * rather than trusted from the session id the run carries: a run must never append to a
	 * conversation the acting user may not write.
	 * </p>
	 */
	public static AgentSession resolveAgentSession(String sessionId, Person owner) {
		if (sessionId == null) {
			Logger.info("Run will not be recorded: no active session id at send time.",
				ChatProcessor.class);
			return null;
		}
		try {
			TLObject session =
				ChatHistoryService.findAccessibleSession(sessionId, owner, SimpleBoundCommandGroup.WRITE);
			if (session instanceof AgentSession agentSession) {
				return agentSession;
			}
			Logger.warn("Run will not be recorded: session " + sessionId
				+ (session == null ? " not found or not writable for this user." : " is not an AgentSession."),
				ChatProcessor.class);
			return null;
		} catch (RuntimeException ex) {
			Logger.warn("Failed to resolve agent session " + sessionId + ": " + ex.getMessage(),
				ChatProcessor.class);
			return null;
		}
	}

	/**
	 * Builds a {@link ToolContext} for interactive chat use.
	 *
	 * <p>
	 * The security context comes from the installation's
	 * {@link com.top_logic.ai.core.security.SecurityContextFactory} - by default the one backed by
	 * TopLogic's roles and model access rights. A live {@link TransactionScope} carries the KB
	 * transactions, and the {@link ApprovalCallback} is backed by the {@link UserInteractionStore} for
	 * human-in-the-loop approval.
	 * </p>
	 *
	 * <p>
	 * An origin that declares itself {@link RunOrigin#unattended() unattended} - the
	 * scheduler's {@code AgentTask}, which has no browser window - is answered with the two things
	 * that follow from having no human: a {@link SecurityContext#isBackgroundRun() background} tool
	 * ceiling, and a {@link ToolContext#unattended() context} in which {@code askUser} fails instead
	 * of parking the run for the length of the interaction timeout. Such a run is also the one the
	 * factory is told about as {@link RunEntryPoint#SCHEDULED} rather than {@link RunEntryPoint#CHAT}:
	 * nobody typed its message.
	 * </p>
	 *
	 * <p>
	 * The run is about {@code subject}, if the user may read it.
	 * </p>
	 *
	 * <p>
	 * Package-visible rather than private so a test can ask what the runs of an origin are given; it has
	 * one production caller, {@link #runInternal}.
	 * </p>
	 *
	 * @param subject
	 *        The object the run is about, as the send captured it; <code>null</code> for none.
	 */
	static ToolContext buildToolContext(UserInteractionStore interactionStore,
			RunOrigin origin, ChatState chat, TLObject subject, CancellationToken cancellationToken) {
		// The run's own chat decides, not the one the window shows by the time the run starts - and
		// it decides at every call, so the switch reaches the turn that is running (#943).
		ApprovalCallback approvalCallback =
			new ChatApprovalCallback(interactionStore, chat, !origin.windowless());
		// The one token of the run is shared between context and transaction scope so lock-retry
		// waits also end promptly when the user cancels the run.
		// The chat user is the run's principal: their roles decide which tools the agent may use, and
		// their model access rights which objects those tools may touch. An interactive run always
		// has a human who can answer an approval prompt, so it is not a background run; a scheduled
		// one says so in its origin and is bounded by the policy's <background-allowlist> instead.
		// Every command of the chat controls refuses a window nobody is signed in to, so there is a
		// user here; the factory refuses if there is not, rather than running unchecked.
		// Which context that is, is the installation's decision (Gitea #381): the default answers
		// approval by the tool's mode, an application that configured its own factory answers it from
		// the call.
		boolean unattended = origin.unattended();
		RunEntryPoint entryPoint = unattended ? RunEntryPoint.SCHEDULED : RunEntryPoint.CHAT;
		SecurityContext security = RunSecurity.contextFor(
			new RunPrincipal(TLContext.currentUser(), entryPoint, unattended, chat.sessionId(), subject));
		ToolContext context = new ToolContext(
			security, approvalCallback, new TransactionScope(cancellationToken),
			chat.approvedTools(), cancellationToken);
		return unattended ? context.unattended() : context;
	}

	/**
	 * The listener that shows a run in every window showing its conversation.
	 *
	 * <p>
	 * A conversation can be open in more than one window - of its account, or of an account that may
	 * read it - and each of them shows the turn while it is being written, not only the window the
	 * message was sent from (issue #544). An approval the run waits for is shown only in the windows
	 * of the run's account, which answers it. A window showing another chat is not addressed: it
	 * observes another runtime.
	 * </p>
	 *
	 * <p>
	 * The observers are read per event, never captured: the browser reopens its stream on a session
	 * switch, and another window may open the conversation at any point of the run.
	 * </p>
	 *
	 * @param runtime
	 *        The conversation the run belongs to.
	 * @param chat
	 *        The chat the run writes into, where its tokens are counted.
	 * @param owner
	 *        The account the run belongs to.
	 * @param log
	 *        The run's log listener. It must see every event before this listener does: it is what
	 *        says where in the run's text a delta ends.
	 */
	public static AgentEventListener streamForwarder(ConversationRuntime runtime, ChatState chat,
			Person owner, ConversationLogListener log) {
		String sessionId = chat.sessionId();
		return event -> {
			if (event instanceof AgentEvent.RunCompleted completed) {
				// Counted here, once, against the chat the run belongs to - not by each window that
				// shows it.
				chat.addTokenUsage(completed.totalUsage());
			} else if (event instanceof AgentEvent.SubagentCompleted
				|| event instanceof AgentEvent.SubagentFailed
				|| event instanceof AgentEvent.SubagentCancelled) {
				subagentEndRecorded(runtime, owner, sessionId);
			}
			boolean asks = asksTheUser(event);
			for (ChatEventHandler handler : runtime.handlers()) {
				if (asks && !Objects.equals(owner, handler.getAccount())) {
					// What the run asks is answered by its account only.
					handler.onAnothersApproval(event);
				} else if (event instanceof AgentEvent.TextDelta delta) {
					handler.onTextDelta(delta, log.streamedChars());
				} else if (event instanceof AgentEvent.RunStarted started) {
					handler.onRunStarted(started, answeredTurn(log.log()));
				} else if (event instanceof AgentEvent.LeadWoken woken) {
					handler.onLeadWoken(woken, turnId(log.log().currentTurn()));
				} else {
					handler.onEvent(event);
				}
			}
		};
	}

	/** The id of the given turn, as a transcript read back names it; empty for no turn. */
	private static String turnId(Turn turn) {
		return turn == null ? "" : turn.id();
	}

	/**
	 * The current turn of the given log, with the message of the user as a transcript read back shows
	 * it.
	 */
	private static ChatEventHandler.AnsweredTurn answeredTurn(ConversationLog log) {
		return answeredTurn(log.currentTurn());
	}

	private static ChatEventHandler.AnsweredTurn answeredTurn(Turn turn) {
		if (turn == null) {
			return ChatEventHandler.AnsweredTurn.UNKNOWN;
		}
		String userText = turn.userParts().stream()
			.filter(Part.TextPart.class::isInstance)
			.map(part -> ((Part.TextPart) part).text())
			.filter(text -> !text.isEmpty())
			.collect(Collectors.joining("\n"));
		return new ChatEventHandler.AnsweredTurn(turnId(turn), userText, turn.turnNumber(), turn.edited(),
			!turn.userParts().isEmpty(), filesOf(turn));
	}

	/**
	 * Whether the given event is about something the run asks its account - an approval it waits for,
	 * or its answer -, also when a subagent of the run asks.
	 */
	private static boolean asksTheUser(AgentEvent event) {
		AgentEvent asked = event instanceof AgentEvent.DelegatedEvent delegated ? delegated.childEvent() : event;
		return asked instanceof AgentEvent.ApprovalRequired || asked instanceof AgentEvent.ApprovalResolved;
	}

	/**
	 * Marks the result of a subagent seen when a window of the account shows the conversation as the
	 * subagent ends: the user sees the end there, so the chat list must not report it as news.
	 */
	private static void subagentEndRecorded(ConversationRuntime runtime, Person owner, String sessionId) {
		if (sessionId == null) {
			return;
		}
		if (runtime.isShownTo(owner)) {
			ChatHistoryService.markSeen(
				ChatHistoryService.findAccessibleSession(sessionId, owner, SimpleBoundCommandGroup.WRITE));
		}
	}

	/**
	 * Background task for AI processing with detailed progress tracking.
	 *
	 * <p>
	 * The {@link AIProcessingState} is captured at construction time, so that what the task runs
	 * cannot be changed by a concurrent request before it starts.
	 * </p>
	 *
	 * <p>
	 * The run acts as the account of its chat, bound explicitly, and works for the window the
	 * message was sent in, if any. Identity and window are separate: the person of the window's
	 * sub-session is not read for the identity of the run.
	 * </p>
	 */
	static class AIBackgroundTask implements Runnable {
		private final RunOrigin _origin;

		private final Person _account;

		private final AIProcessingState _state;
		private final String _userMessage;

		private final SubSessionContext _userSession;

		/** What the chat is named after once this run has ended, <code>null</code> for nothing. */
		private ChatTitleService.FirstExchange _firstExchange;

		/** */
		AIBackgroundTask(RunOrigin origin, AIProcessingState state,
				String userMessage, TLSubSessionContext userSession) {
			_origin = origin;
			// The run acts as the account of its origin, with or without a window.
			_account = origin.account();
			_state = state;
			_userMessage = userMessage;
			// The sub-session of the application window the message was sent in, or null for a run
			// that belongs to no window. The run works in a sub-session derived from it, so that its
			// tools reach the window, while the window goes on serving its own requests.
			_userSession = userSession;
		}

		@Override
		public void run() {
			AIProcessingState state = _state;
			try {
				inRunContext(() -> {
					try {
						_firstExchange = executeOrchestrator(_origin, state, _userMessage);
						state.completeSuccessfully();

						String responseText = state.getLastAgentResponse();
						if (responseText != null && !responseText.isEmpty()) {
							String html = Converters.markdownToHtmlString(responseText);
							MessageCompleteEvent event = MessageCompleteEvent.create()
								.setContentHtml(html)
								.setContentText(responseText)
								.setTimestamp(state.getLastAnswerTime());
							for (Citation citation : state.getLastCitations()) {
								event.addCitation(toCitationDto(citation));
							}
							// To the conversation, not to the tab that sent the message: that tab is
							// often gone by the time the run finishes, while another window shows the
							// conversation as still running (issue #512).
							for (ChatEventHandler handler : state.getRuntime().handlers()) {
								try {
									handler.sendMessageComplete(event);
								} catch (RuntimeException ex) {
									Logger.error("Could not deliver the answer of run "
										+ state.getCurrentTaskId() + " to a window.", ex,
										ChatProcessor.class);
								}
							}
						}

						return null;
					} catch (InterruptedException ex) {
						recordUnstarted(state, ex);
						Thread.currentThread().interrupt();
						state.completeWithError(ex);
						return null;
					} catch (Throwable ex) {
						Logger.error("AI processing failed: " + ex.getMessage(), ex, ChatProcessor.class);
						recordUnstarted(state, ex);
						state.completeWithError(ex instanceof Exception ? (Exception) ex : new RuntimeException(ex));
						notifyError(state, ex instanceof Exception ? (Exception) ex : new RuntimeException(ex));
						return null;
					}
				});
			} catch (Throwable ex) {
				Logger.error("Failed to run background task: " + ex.getMessage(), ex, ChatProcessor.class);
				recordUnstarted(state, ex);
				state.completeWithError(ex instanceof Exception ? (Exception) ex : new RuntimeException(ex));
				notifyError(state, ex instanceof Exception ? (Exception) ex : new RuntimeException(ex));
			} finally {
				// News that arrived too late for this turn to read waits for the next one. After a stop,
				// no turn is started for news until the user's next message, as after the stop button:
				// a stop by the cancel marker or of a scheduled task reaches only the token of the run.
				try {
					SubagentWaker waker = state.getRuntime().subagentWaker();
					if (waker != null) {
						if (state.getCancellationToken().isCancelled()) {
							waker.userStopped();
						}
						waker.leadRunEnded();
					}
				} finally {
					state.markEnded();
				}
			}
			if (_firstExchange != null) {
				// After the end of the run: the answer is delivered, and the chat takes the next message.
				ChatTitleService.start(_firstExchange, job -> inRunContext(() -> {
					job.run();
					return null;
				}));
			}
		}

		/**
		 * Runs the given job as the account of the chat: in a sub-session derived from the one of
		 * the window the message was sent in, or, without a window, in a session of its own with
		 * the account's language and time zone.
		 */
		private void inRunContext(ComputationEx2<Void, RuntimeException, RuntimeException> job) {
			if (_userSession == null) {
				TLContextManager.inPersonContext(_account, job);
			} else {
				ThreadContextManager.inDerivedContext(_userSession,
					() -> TLContextManager.inPersonContext(_account, job));
			}
		}

		/**
		 * Tells the browser and the chat history that the run died.
		 *
		 * <p>
		 * The kind says <em>whose</em> failure it was, and a reader is told a different thing for
		 * each: a provider kind means the model or its service refused, and sending again may well
		 * work; {@link RunFailure#APPLICATION_ERROR} means this application broke while
		 * answering, and sending the same message again will break it again. Reporting everything
		 * as an unknown provider kind is what told a user "the model reported an error, you can
		 * send again" after their own application had refused a write for a missing mandatory
		 * attribute (issue #410), and left no way for anything downstream to tell the two apart.
		 * </p>
		 *
		 * <p>
		 * A run whose events delivered the error already ({@link AIProcessingState#isErrorStreamed()})
		 * gets no second frame: each frame is an error card in the window, and the run's turn records
		 * the one error.
		 * </p>
		 */
		private void notifyError(AIProcessingState state, Throwable ex) {
			String kind = RunFailure.kind(ex);
			String message = RunFailure.message(ex);
			if (!state.isErrorStreamed()) {
				// To whoever is looking at this chat, not to the window that sent the message: a run
				// that died after its window closed leaves every other window spinning on a turn
				// that has ended (issue #512).
				ProviderErrorEvent event = ProviderErrorEvent.create()
					.setKind(kind)
					.setErrorMessage(message != null ? message : ex.getClass().getSimpleName());
				for (ChatEventHandler handler : state.getRuntime().handlers()) {
					try {
						handler.sendProviderError(event);
					} catch (Exception sseEx) {
						Logger.warn("Failed to send error via SSE: " + sseEx.getMessage(), ChatProcessor.class);
					}
				}
			}

			// Always add a chat message as fallback so the error is visible on poll
			Chat chat = state.getChat();
			if (chat == null) {
				return;
			}
			String displayMessage = message != null ? message : ex.getClass().getSimpleName();
			chat.addMessage(new ChatMessage("System", "Error: " + displayMessage));
		}
	}

	/**
	 * The answer, with a line saying why it stops there when the run did not end with a whole one:
	 * the account's budget ran out mid-run, the model stopped without an answer, its answer was
	 * cut off at the output limit (#677) or by a full context window, or the run reached its limit of turns or tool calls and
	 * answered with what it had.
	 *
	 * <p>
	 * The run itself is orderly - it kept every turn it finished - but an answer that simply ends is
	 * indistinguishable from one the model chose to end, and a turn with no answer at all reads as
	 * finished. The notice is part of the answer text rather than a separate system message so that
	 * it is persisted with it and is still there when the conversation is reopened.
	 * </p>
	 */
	private static String withStopNotice(String response, AgentResult result, ToolContext context) {
		ResKey notice = stopNotice(result, context);
		if (notice == null) {
			return response;
		}
		String text = Resources.getInstance().getString(notice);
		return response == null || response.isBlank() ? text : response + "\n\n" + text;
	}

	/**
	 * The notice {@link #withStopNotice(String, AgentResult, ToolContext)} appends for a run that
	 * ended with the given result, or <code>null</code> for a run that needs none.
	 *
	 * @param result
	 *        What the loop reported; <code>null</code> if no loop ran.
	 * @param context
	 *        The context of the run, which tells the budget notice whose budget ran out; only read
	 *        for {@link StopReason#BUDGET_EXHAUSTED}.
	 */
	static ResKey stopNotice(AgentResult result, ToolContext context) {
		if (result == null) {
			return null;
		}
		return switch (result.stopReason()) {
			case BUDGET_EXHAUSTED -> result.limitNotice() != null ? result.limitNotice()
				: RunLimits.budgetStopNotice(context.security());
			case NO_ANSWER -> com.top_logic.ai.core.agent.I18NConstants.RUN_STOPPED_NO_ANSWER;
			case OUTPUT_LIMIT -> result.contextWindowFull()
				? com.top_logic.ai.core.agent.I18NConstants.RUN_STOPPED_CONTEXT_WINDOW
				: com.top_logic.ai.core.agent.I18NConstants.RUN_STOPPED_OUTPUT_LIMIT;
			case MAX_TURNS -> com.top_logic.ai.core.agent.I18NConstants.RUN_STOPPED_TURN_LIMIT;
			default -> null;
		};
	}

	/**
	 * The citations the validator kept for the turn, in marker order.
	 *
	 * <p>
	 * Collected over every {@link com.top_logic.ai.core.session.Part.TextPart} of the turn
	 * rather than the last one alone: a turn that wrote text, called a tool and wrote more text
	 * carries markers in more than one part, and the answer the chat renders is all of them.
	 * </p>
	 */
	private static List<Citation> lastCitations(ConversationLog log) {
		Turn turn = lastTurn(log);
		if (turn == null) {
			return List.of();
		}
		Map<Integer, Citation> byIndex = new TreeMap<>();
		for (Part part : turn.assistantParts()) {
			if (part instanceof Part.TextPart text) {
				for (Citation citation : text.citations()) {
					byIndex.putIfAbsent(Integer.valueOf(citation.index()), citation);
				}
			}
		}
		return List.copyOf(byIndex.values());
	}

	/**
	 * The time recorded with the last text of the turn, in milliseconds since the epoch; zero for a
	 * turn without text.
	 */
	private static long lastAnswerTime(ConversationLog log) {
		Turn turn = lastTurn(log);
		long result = 0;
		if (turn != null) {
			for (Part part : turn.assistantParts()) {
				if (part instanceof Part.TextPart text && !text.text().isEmpty()) {
					result = text.timestamp().toEpochMilli();
				}
			}
		}
		return result;
	}

	private static Turn lastTurn(ConversationLog log) {
		if (log == null) {
			return null;
		}
		Turn open = log.currentTurn();
		if (open != null) {
			return open;
		}
		List<Turn> turns = log.turns();
		return turns.isEmpty() ? null : turns.get(turns.size() - 1);
	}

	private static CitationDto toCitationDto(Citation citation) {
		return CitationDto.create()
			.setIndex(citation.index())
			.setToolName(citation.toolName())
			.setToolCallId(citation.toolCallId())
			.setKind(citation.kind())
			.setKindLabel(citation.kindLabel())
			.setId(citation.id())
			.setLabel(citation.label())
			.setUrl(citation.url())
			.setPassage(citation.passage())
			.setExcerpt(citation.excerpt())
			.setArchiveUrl(citation.archiveUrl())
			.setArchivedAt(citation.archivedAt());
	}

	/**
	 * Thread-safe container for AI processing state shared between background and UI threads.
	 */
	public static class AIProcessingState {
		private final Object _lock = new Object();

		/** Completed when the run has ended; see {@link #onEnded(Runnable)}. */
		private final CompletableFuture<Void> _ended = new CompletableFuture<>();

		// Processing status
		private volatile boolean _processing = false;
		private volatile boolean _completed = false;
		private volatile Throwable _error = null;

		/** Why the agent loop of the run stopped; see {@link #getStopReason()}. */
		private volatile StopReason _stopReason = null;

		/** See {@link #getEndReason()}. */
		private volatile StopReason _endReason = null;

		/** See {@link #getProvisionalTitle()}. */
		private volatile String _provisionalTitle = null;

		/** Why the run was not started; see {@link #getRefusal()}. */
		private volatile ResKey _refusal = null;

		/** The message for the user of the last provider error the run's events reported. */
		private volatile ResKey _providerErrorKey = null;

		/** Why the run failed in its model provider; see {@link #getFailure()}. */
		private volatile ResKey _failure = null;

		// Current task ID for progress tracking
		private volatile String _currentTaskId = null;

		// ConversationLog-based recording
		private volatile ConversationLog _conversationLog = null;
		private volatile ConversationLogListener _logListener = null;

		/** See {@link #getMessage()}. */
		private volatile Turn _message = null;

		/** See {@link #getWaitingRun()}. */
		private volatile AgentExecution _waitingRun = null;

		// Session context: captured at creation, never changes.
		// Ensures background task writes to the correct chat even if the user switches sessions.
		private volatile String _sessionId = null;
		private volatile ChatState _chatState = null;

		// User interaction store for HITL flow
		private volatile UserInteractionStore _userInteractionStore = null;

		// Result accumulation
		private final List<ChatMessage> _pendingMessages = new ArrayList<>();

		// The conversation whose observers get the run's events.
		private volatile ConversationRuntime _runtime;

		private volatile Person _account;

		/**
		 * How the run is stopped. Never by interrupting its thread: that thread may be reading the
		 * database, and an interrupt during a read closes H2's file for the whole application.
		 */
		private final CancellationToken _cancellationToken = new CancellationToken();
		private volatile String _lastAgentResponse;
		private volatile List<Citation> _lastCitations = List.of();

		private volatile long _lastAnswerTime;

		private volatile ChatRunOptions _runOptions = ChatRunOptions.DEFAULT;

		private volatile List<EnvironmentFact> _facts = List.of();

		private volatile TLObject _subject;

		/** The send's reading of the account's spend, which the run start takes over. */
		private volatile RunLimits.SpendReading _spendReading;

		/** Whether the run opens with subagents' news rather than with a message of the user. */
		private volatile boolean _wake;

		/** Whether the run's events delivered a provider error to the windows. */
		private volatile boolean _errorStreamed;

		// Lifecycle management
		volatile Future<?> _backgroundTask = null;

		/** See {@link #watchMarker()}. */
		private volatile CancelSignalObserver _markerWatch;

		/**
		 * Observes the cancel marker of the {@link #getWaitingRun() waiting run} until
		 * {@link #closeMarkerWatch()}, for a stop requested on another node of a cluster.
		 */
		void watchMarker() {
			AgentExecution waiting = getWaitingRun();
			if (waiting == null) {
				return;
			}
			ExecutionHandle handle = new ExecutionHandle();
			handle.set(waiting);
			_markerWatch = new CancelSignalObserver(handle, _cancellationToken, null);
			_markerWatch.watch();
		}

		/** Ends {@link #watchMarker()}: the run starts, and observes the marker itself, or it has ended. */
		void closeMarkerWatch() {
			CancelSignalObserver watch = _markerWatch;
			if (watch != null) {
				_markerWatch = null;
				watch.close();
			}
		}

		/** Where the run waits for a free worker; {@code null} when it does not wait. */
		private volatile RunWaitingEvent _waiting;

		/**
		 * Where the run waits for a free worker, as last announced to its window; {@code null} when
		 * it does not wait.
		 */
		public RunWaitingEvent getWaiting() {
			return _waiting;
		}

		/**
		 * Records where the run waits for a free worker.
		 *
		 * @param waiting
		 *        The announcement; {@code null} when the run no longer waits.
		 */
		void setWaiting(RunWaitingEvent waiting) {
			_waiting = waiting;
		}

		/**
		 * Runs the given action once the run has ended and its worker is done with it.
		 *
		 * <p>
		 * The action runs on the thread that ends the run, normally the run's worker after it left
		 * the run's context, or at once on the calling thread when the run has already ended. It must
		 * not block. An action that throws is logged.
		 * </p>
		 *
		 * @param action
		 *        What to do at the end.
		 */
		public void onEnded(Runnable action) {
			_ended.thenRun(() -> {
				try {
					action.run();
				} catch (RuntimeException ex) {
					Logger.error("An action at the end of run " + _currentTaskId + " failed: " + ex.getMessage(), ex,
						ChatProcessor.class);
				}
			});
		}

		/**
		 * Tells the {@link #onEnded(Runnable)} actions that the run has ended.
		 *
		 * <p>
		 * Called after {@link #completeSuccessfully()} or {@link #completeWithError(Throwable)}, once
		 * nothing of the run is left to do, and outside {@link #_lock}, so that no action runs under
		 * it.
		 * </p>
		 */
		void markEnded() {
			_ended.complete(null);
		}

		/** Whether AI is currently processing (not yet completed). */
		public boolean isProcessing() {
			synchronized (_lock) {
				return _processing && !_completed;
			}
		}

		/** Starts a new AI processing session. */
		public void startProcessing() {
			synchronized (_lock) {
				_processing = true;
				_completed = false;
				_error = null;
				_stopReason = null;
				_refusal = null;
				_providerErrorKey = null;
				_failure = null;
				_pendingMessages.clear();
			}
		}

		/**
		 * Adds a pending message to the queue.
		 *
		 * @param message
		 *        The message to add.
		 */
		public void addPendingMessage(ChatMessage message) {
			synchronized (_lock) {
				_pendingMessages.add(message);
			}
		}

		/**
		 * Consumes all pending messages and clears the queue.
		 *
		 * @return The list of pending messages.
		 */
		public List<ChatMessage> consumePendingMessages() {
			synchronized (_lock) {
				List<ChatMessage> result = new ArrayList<>(_pendingMessages);
				_pendingMessages.clear();
				return result;
			}
		}

		/** Marks processing as successfully completed. */
		public void completeSuccessfully() {
			synchronized (_lock) {
				_processing = false;
				_completed = true;
			}
		}

		/**
		 * Marks processing as completed with an error.
		 *
		 * @param error
		 *        The error that occurred.
		 */
		public void completeWithError(Throwable error) {
			synchronized (_lock) {
				_processing = false;
				_completed = true;
				_error = error;
			}
		}

		/** The error if processing failed; null otherwise. */
		public Throwable getError() {
			return _error;
		}

		/**
		 * Why the agent loop of the run stopped.
		 *
		 * <p>
		 * <code>null</code> while the run is working, and for a run that ended without a result of
		 * the agent loop: a conversation answered by a {@link ConversationBackend}, or a lead turn
		 * that found no news. A run that was not started because a limit of the installation was
		 * reached has a {@link #getRefusal() refusal}; its stop reason is
		 * {@link StopReason#BUDGET_EXHAUSTED} when the account's budget was spent, and
		 * <code>null</code> when a ceiling of concurrent runs was reached. For a run that failed, {@link #getError()} is
		 * what decides its outcome, whatever this says.
		 * </p>
		 */
		public StopReason getStopReason() {
			return _stopReason;
		}

		/**
		 * Records why the agent loop of the run stopped.
		 *
		 * @see #getStopReason()
		 */
		void setStopReason(StopReason stopReason) {
			_stopReason = stopReason;
		}

		/**
		 * The reason the run's last {@link com.top_logic.ai.core.agent.event.AgentEvent.RunCompleted}
		 * event named, also for a run of a {@link ConversationBackend}, which has no
		 * {@link #getStopReason()}; <code>null</code> before it.
		 */
		StopReason getEndReason() {
			return _endReason;
		}

		/** @see #getEndReason() */
		void setEndReason(StopReason reason) {
			_endReason = reason;
		}

		/**
		 * The turn of the user's message that this run answers; <code>null</code> for a run without a
		 * message.
		 */
		Turn getMessage() {
			return _message;
		}

		/** @see #getMessage() */
		void setMessage(Turn message) {
			_message = message;
		}

		/**
		 * The record the message was put on when it was sent, which the run continues when it starts;
		 * <code>null</code> for a run without a message and for one that is not recorded.
		 *
		 * @see AgentExecutionStore#recordWaitingRun
		 */
		AgentExecution getWaitingRun() {
			return _waitingRun;
		}

		/** @see #getWaitingRun() */
		void setWaitingRun(AgentExecution waitingRun) {
			_waitingRun = waitingRun;
		}

		/**
		 * The title a chat gets that starts with the message of this run, see
		 * {@link ChatTitles#provisional(String)}; <code>null</code> for a run without a message.
		 */
		String getProvisionalTitle() {
			return _provisionalTitle;
		}

		/** @see #getProvisionalTitle() */
		void setProvisionalTitle(String title) {
			_provisionalTitle = title;
		}

		/**
		 * Why the run was not started although its send was accepted: a limit of the installation
		 * that was reached when the run was about to start - the account's budget was spent, or a
		 * ceiling of concurrent runs was reached. <code>null</code> for a run that started.
		 */
		public ResKey getRefusal() {
			return _refusal;
		}

		/**
		 * Records why the run was not started.
		 *
		 * @see #getRefusal()
		 */
		void setRefusal(ResKey refusal) {
			_refusal = refusal;
		}

		/**
		 * Why the run failed in its model provider, for a run that ended with
		 * {@link StopReason#ERROR}: the provider's message for the user, or its own words.
		 *
		 * <p>
		 * Such a run ends without an exception - its windows were told by a provider error event -
		 * so {@link #getError()} is <code>null</code> for it. <code>null</code> for any other run.
		 * </p>
		 */
		public ResKey getFailure() {
			return _failure;
		}

		/**
		 * Records why the run failed in its model provider.
		 *
		 * @see #getFailure()
		 */
		void setFailure(ResKey failure) {
			_failure = failure;
		}

		/** The message for the user of the last provider error the run's events reported. */
		ResKey getProviderErrorKey() {
			return _providerErrorKey;
		}

		/**
		 * Records the message for the user of a provider error the run's events reported.
		 *
		 * @see #getProviderErrorKey()
		 */
		void setProviderErrorKey(ResKey key) {
			_providerErrorKey = key;
		}

		/**
		 * Sets the current task ID.
		 *
		 * @param taskId
		 *        The task ID.
		 */
		public void setCurrentTaskId(String taskId) {
			_currentTaskId = taskId;
		}

		/** The current task ID. */
		public String getCurrentTaskId() {
			return _currentTaskId;
		}

		/** The conversation log for structured event recording; may be null. */
		public ConversationLog getConversationLog() {
			return _conversationLog;
		}

		/**
		 * Sets the conversation log.
		 *
		 * @param log
		 *        The conversation log; may be null.
		 */
		public void setConversationLog(ConversationLog log) {
			_conversationLog = log;
		}

		/** The conversation log listener; may be null when not processing. */
		public ConversationLogListener getLogListener() {
			return _logListener;
		}

		/**
		 * Sets the conversation log listener.
		 *
		 * @param listener
		 *        The listener; may be null to clear.
		 */
		public void setLogListener(ConversationLogListener listener) {
			_logListener = listener;
		}

		/** The session ID this processing state belongs to; set once at creation. */
		public String getSessionId() {
			return _sessionId;
		}

		/** Sets the session ID (called once in {@link ChatProcessor#sendMessage}). */
		public void setSessionId(String sessionId) {
			_sessionId = sessionId;
		}

		/** The Chat this processing state writes to; set once at creation. */
		public Chat getChat() {
			ChatState chat = _chatState;
			return chat == null ? null : chat.chat();
		}

		/**
		 * The state of the chat the run was sent in, which it reads and writes to its end; set once
		 * at creation.
		 */
		public ChatState getChatState() {
			return _chatState;
		}

		/** @see #getChatState() */
		public void setChatState(ChatState chat) {
			_chatState = chat;
		}

		/** The user interaction store for HITL flow; may be null when not processing. */
		public UserInteractionStore getUserInteractionStore() {
			return _userInteractionStore;
		}

		/**
		 * Sets the user interaction store.
		 *
		 * @param store
		 *        The store; may be null to clear.
		 */
		public void setUserInteractionStore(UserInteractionStore store) {
			_userInteractionStore = store;
		}

		/**
		 * The conversation the run belongs to; whoever observes it is told what the run does.
		 */
		public ConversationRuntime getRuntime() {
			return _runtime;
		}

		/** @see #getRuntime() */
		void setRuntime(ConversationRuntime runtime) {
			_runtime = runtime;
		}

		/** The account the run acts as. */
		public Person getAccount() {
			return _account;
		}

		/** @see #getAccount() */
		void setAccount(Person account) {
			_account = account;
		}

		/** Per-turn agent / model / MCP choices captured at send time. */
		public ChatRunOptions getRunOptions() {
			return _runOptions;
		}

		/** Captures UI run options before the background task starts. */
		public void setRunOptions(ChatRunOptions options) {
			_runOptions = options != null ? options : ChatRunOptions.DEFAULT;
		}

		/**
		 * Whether the run's events delivered an {@link AgentEvent.ProviderError} to the windows
		 * showing the chat - its own, or the one a failure that ended the run is reported as (see
		 * {@link com.top_logic.ai.core.execution.RunRecording#fail(Throwable)}).
		 */
		public boolean isErrorStreamed() {
			return _errorStreamed;
		}

		/** @see #isErrorStreamed() */
		void setErrorStreamed() {
			_errorStreamed = true;
		}

		/** Whether the run opens with subagents' news rather than with a message of the user. */
		public boolean isWake() {
			return _wake;
		}

		/** @see #isWake() */
		void setWake(boolean wake) {
			_wake = wake;
		}

		/** What the page stated about the situation, captured at send time; never {@code null}. */
		public List<EnvironmentFact> getFacts() {
			return _facts;
		}

		/** Captures the page's facts before the background task starts. */
		public void setFacts(List<EnvironmentFact> facts) {
			_facts = facts == null ? List.of() : List.copyOf(facts);
		}

		/**
		 * The object the run is about, captured at send time; <code>null</code> for none. Not yet
		 * checked: the run's security context drops it if the user may not read it.
		 */
		TLObject getSubject() {
			return _subject;
		}

		/** @see #getSubject() */
		void setSubject(TLObject subject) {
			_subject = subject;
		}

		/**
		 * The reading of the account's spend the send's pre-check took; {@code null} when it took
		 * none. The run start uses it instead of reading again (#835).
		 */
		public RunLimits.SpendReading getSpendReading() {
			return _spendReading;
		}

		/** @see #getSpendReading() */
		void setSpendReading(RunLimits.SpendReading reading) {
			_spendReading = reading;
		}

		/**
		 * The run's cancellation token: cancelling it is how the run is stopped, at any time from
		 * its registration on.
		 */
		public CancellationToken getCancellationToken() {
			return _cancellationToken;
		}

		/** The last agent response text; may be null. */
		public String getLastAgentResponse() {
			return _lastAgentResponse;
		}

		/**
		 * Sets the last agent response text.
		 *
		 * @param response
		 *        The response text.
		 */
		public void setLastAgentResponse(String response) {
			_lastAgentResponse = response;
		}

		/** Citations the validator kept for {@link #getLastAgentResponse()}; empty when none. */
		public List<Citation> getLastCitations() {
			return _lastCitations;
		}

		/**
		 * Stores the citations that belong with the last agent response.
		 *
		 * @param citations
		 *        kept citations; {@code null} becomes empty
		 */
		public void setLastCitations(List<Citation> citations) {
			_lastCitations = citations == null ? List.of() : List.copyOf(citations);
		}

		/**
		 * When the last agent response was given, in milliseconds since the epoch, as recorded with
		 * its text; zero when the turn recorded no text.
		 */
		public long getLastAnswerTime() {
			return _lastAnswerTime;
		}

		/** Sets {@link #getLastAnswerTime()}. */
		public void setLastAnswerTime(long lastAnswerTime) {
			_lastAnswerTime = lastAnswerTime;
		}
	}

	/**
	 * Result of a send attempt: success ({@code taskId}), busy (already processing), rejected (no
	 * room right now, with a reason), or error.
	 */
	public static final class SendResult {
		private final String _taskId;

		private final boolean _busy;

		private final ResKey _reason;

		private final int _removedTurns;

		private final List<Part.FilePart> _files;

		private SendResult(String taskId, boolean busy, ResKey reason, int removedTurns, List<Part.FilePart> files) {
			_taskId = taskId;
			_busy = busy;
			_reason = reason;
			_removedTurns = removedTurns;
			_files = files;
		}

		/**
		 * Creates a successful send result with the given task ID.
		 *
		 * @param taskId
		 *        The task ID.
		 * @param removedTurns
		 *        See {@link #getRemovedTurns()}.
		 * @param files
		 *        See {@link #getFiles()}.
		 */
		public static SendResult ok(String taskId, int removedTurns, List<Part.FilePart> files) {
			return new SendResult(taskId, false, null, removedTurns, files);
		}

		/**
		 * Creates the result of a send that failed, e.g. because the files of the message could not be
		 * stored. The conversation is unchanged.
		 */
		public static SendResult failed() {
			return new SendResult(null, false, null, 0, List.of());
		}

		/** Creates a busy send result (AI is already processing). */
		public static SendResult busy() {
			return new SendResult(null, true, null, 0, List.of());
		}

		/**
		 * Creates a send result for a request this installation has no room for right now.
		 *
		 * <p>
		 * Not an error and not "busy": nothing is wrong with the request and this chat session is
		 * not running anything - there is simply a ceiling, and trying again shortly can work.
		 * </p>
		 *
		 * @param reason
		 *        Why there is no room, the sentence the client shows.
		 */
		public static SendResult rejected(ResKey reason) {
			return new SendResult(null, false, reason, 0, List.of());
		}

		/** The task ID if successful; null otherwise. */
		public String getTaskId() {
			return _taskId;
		}

		/** How many turns were removed because the message took their place; <code>0</code> for none. */
		public int getRemovedTurns() {
			return _removedTurns;
		}

		/** The stored files of the message that was sent. */
		public List<Part.FilePart> getFiles() {
			return _files;
		}

		/** Whether the send was rejected because AI is already processing. */
		public boolean isBusy() {
			return _busy;
		}

		/** Whether a ceiling of this installation refused the send for now. */
		public boolean isRejected() {
			return _reason != null;
		}

		/**
		 * Why the send was refused, in the language of the current thread, or <code>null</code> if
		 * it was not.
		 *
		 * @see #getReasonKey()
		 */
		public String getReason() {
			return _reason == null ? null : Resources.getInstance().getString(_reason);
		}

		/**
		 * Why the send was refused, or <code>null</code> if it was not.
		 *
		 * @see #rejected(ResKey)
		 */
		public ResKey getReasonKey() {
			return _reason;
		}
	}
}
