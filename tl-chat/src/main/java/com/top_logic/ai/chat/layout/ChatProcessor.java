/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.lang.ref.WeakReference;
import java.time.Instant;
import java.util.ArrayList;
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
import java.util.stream.Collectors;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.ChatEventHandlerRegistry;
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
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.basic.util.ResKey;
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
import com.top_logic.ai.core.execution.AgentEnvironment;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.AgentTaskMirror;
import com.top_logic.ai.core.execution.RunFailure;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.limits.I18NConstants;
import com.top_logic.ai.core.limits.RunLimitExceededException;
import com.top_logic.ai.core.limits.RunLimits;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.scripting.Converters;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.session.Citation;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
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
 * and the UI / SSE handlers. Extracted from the classic {@code ChatControl} (removed by #618) to
 * separate processing concerns from rendering.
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
	 *        Thinking / reasoning effort chosen for this turn, or {@code null} to leave the model's
	 *        own setting alone.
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
	 * What a lead turn started without a user message runs with: the window, the choices and the
	 * page's facts of the user's last message in that window.
	 *
	 * @param userSession
	 *        The application-window sub-session the turn runs for, in a sub-session derived from it.
	 *        Held weakly: a closed
	 *        window is not kept alive for a turn nobody would see.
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
	record LastSend(WeakReference<TLSubSessionContext> userSession, ChatRunOptions options,
			List<EnvironmentFact> facts, String sessionId, TLObject subject) {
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
	 * Uses state from tracker; {@code taskId} must already be set on state.
	 * </p>
	 *
	 * @return The first message of the chat with its answer, when this run answered it and the chat is
	 *         to be given a title; <code>null</code> otherwise.
	 */
	static ChatTitleService.FirstExchange executeOrchestrator(TaskProgressTracker taskTracker, AIProcessingState state,
			String userMessage, List<AttachmentDto> attachments) throws Exception {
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
			interactionStore.addListener(new ChatWindowsInteractionListener(responder));
		}
		InteractionListener applicationListener = taskTracker.getInteractionListener();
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
			PendingInteractionRegistry.register(taskId, responder, taskTracker, state);

			if (!state.isWake()) {
				boolean hasAttachments = attachments != null && !attachments.isEmpty();
				boolean hasText = userMessage != null && !userMessage.trim().isEmpty();
				if (!hasText && !hasAttachments) {
					state.addPendingMessage(new ChatMessage("Agent", "Please provide a message."));
					return null;
				}
			}

			// Look up SSE handler here (deferred from sendMessage) to avoid race condition:
			// the JS client reconnects SSE during session creation, and the new connection
			// may not be ready when the send arrives. Retry briefly to allow it to connect.
			ChatEventHandler sseHandler = ChatEventHandlerRegistry.find(taskTracker);
			if (sseHandler == null) {
				for (int i = 0; i < 10 && sseHandler == null; i++) {
					Thread.sleep(100);
					sseHandler = ChatEventHandlerRegistry.find(taskTracker);
				}
			}
			state.setSseHandler(sseHandler);

			// SSE handlers still receive raw AgentEvents for text_delta streaming.
			// ConversationLogListener handles structured recording via ConversationLog, and comes
			// first: the forwarder reads from it where each delta ends.
			if (sseHandler == null) {
				Logger.warn("No SSE handler found for tracker — streaming may not reach the browser.",
					ChatProcessor.class);
			}
			AgentEventListener sseForwarder =
				streamForwarder(taskTracker, chatState, taskTracker.getSessionOwner(), logListener);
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
			// Allow sub-agent approval events to bubble up to the SSE handler
			logListener.setParentListener(listener);

			// Record the run against the session captured at send time (not the currently
			// active one), so a completed run is never written under the wrong session.
			AgentSession agentSession = resolveAgentSession(state.getSessionId(), taskTracker.getSessionOwner());

			ConversationBackend backend =
				agentSession == null ? null : ConversationBackendService.backendFor(agentSession.getSubject());
			String result;
			if (backend != null && state.isWake()) {
				// A lead turn for subagents' news is a turn of the framework's own agent, which does
				// not answer a conversation of a backend - not even when subagents it started before
				// the conversation went to the backend report back.
				Logger.info("No lead turn for subagent news in chat " + state.getSessionId()
					+ ": it is answered by the backend '" + backend.agentName() + "'.", ChatProcessor.class);
				discardCurrentTurn(convLog);
				return null;
			} else if (backend != null) {
				BackendTurn turn = new BackendTurn(state.getSessionId(), agentSession,
					taskTracker.getSessionOwner(), userMessage != null ? userMessage.trim() : "", attachments);
				result = BackendRun.run(backend, turn, convLog, logListener, listener,
					state.getCancellationToken());
			} else {
				Answer answer = runInternal(taskTracker, state, chatState, convLog, logListener, interactionStore,
					listener, agentSession, userMessage, attachments);
				if (answer == null) {
					// A lead turn that found no news: nothing ran.
					return null;
				}
				result = answer.text();
			}
			state.setLastAgentResponse(result);
			state.setLastCitations(lastCitations(convLog));
			state.setLastAnswerTime(lastAnswerTime(convLog));

			state.addPendingMessage(new ChatMessage("Agent", result));

			// Flush pending messages (including agent response) into Chat before persisting,
			// so the persisted data includes the agent's response.
			applyPollUpdates(state, chatState.chat(), taskTracker);

			// The run's chat, not the one the window shows by now.
			taskTracker.getSessionManager().persist(chatState);

			return firstExchange(taskTracker, state, convLog, agentSession, userMessage, attachments);
		} finally {
			PendingInteractionRegistry.unregister(taskId);
			state.setLogListener(null);
			chatState.taskStore().setListener(null);
			state.setUserInteractionStore(null);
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
	private static ChatTitleService.FirstExchange firstExchange(TaskProgressTracker tracker, AIProcessingState state,
			ConversationLog convLog, AgentSession session, String userMessage, List<AttachmentDto> attachments) {
		String answer = state.getLastAgentResponse();
		String provisional = state.getProvisionalTitle();
		if (ChatTitleService.agent() == null || session == null || provisional == null
			|| state.isWake() || tracker.isWindowless() || convLog.turnCount() != 1
			|| state.getRefusal() != null || state.getCancellationToken().isCancelled()
			|| !answered(state.getEndReason()) || answer == null || answer.isBlank()
			// Saves the call of the model; what decides is the title at the time of the write.
			|| !provisional.equals(session.getTitle())) {
			return null;
		}
		List<String> files = attachments == null ? List.of()
			: attachments.stream().map(AttachmentDto::getFileName).filter(Objects::nonNull).toList();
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
	private static Answer runInternal(TaskProgressTracker taskTracker, AIProcessingState state,
			ChatState chatState, ConversationLog convLog, ConversationLogListener logListener,
			UserInteractionStore interactionStore, AgentEventListener listener, AgentSession agentSession,
			String userMessage, List<AttachmentDto> attachments) throws Exception {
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
				boolean hasAttachments = attachments != null && !attachments.isEmpty();
				boolean hasText = userMessage != null && !userMessage.trim().isEmpty();
				String trimmed = hasText ? userMessage.trim() : UserMessage.ATTACHMENTS_ONLY;

				// Build user message with content parts (text + attachments)
				List<ContentPart> contentParts = new ArrayList<>();
				contentParts.add(new TextContent(trimmed));
				if (hasAttachments) {
					for (AttachmentDto att : attachments) {
						contentParts.add(toContentPart(att));
					}
				}

				conversation.add(new UserMessage(
					UUID.randomUUID().toString(), Instant.now(), contentParts));
			}

			// Build ToolContext with real security, approval, and transaction scope
			ToolContext toolContext =
				buildToolContext(interactionStore, taskTracker, chatState, state.getSubject(), cancellationToken);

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
			SubagentJobRegistry subagentRegistry =
				taskTracker.getSessionManager().getSubagentRegistry(state.getSessionId());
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
	 * Applies poll updates for the given state to chat and {@code taskTracker}. Clears tracker and
	 * cancels polling when processing is done.
	 *
	 * <p>
	 * Called by the run when it has produced its answer, and whenever the {@code run_state} frame of a
	 * window is built ({@link com.top_logic.ai.chat.api.RunStateFrame}), so that a run that ended
	 * without reaching its end - an error - is forgotten too.
	 * </p>
	 */
	public static boolean applyPollUpdates(AIProcessingState state, Chat chat,
			TaskProgressTracker taskTracker) {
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
				taskTracker.removeProcessingState(currentTaskId);
			}
			return hasUpdates;
		}
	}

	/**
	 * Shared send logic: adds user message, starts task, submits background orchestrator.
	 * Real-time updates are delivered to the chat UI registered for the tracker (see
	 * {@link com.top_logic.ai.chat.api.ChatEventHandlerRegistry}); in this module that is the SSE
	 * handler.
	 *
	 * <p>
	 * The run acts as the account the tracker serves ({@link TaskProgressTracker#getAccount()}),
	 * never as the person of the given window: a tracker that serves no account refuses the send.
	 * </p>
	 *
	 * @param tracker
	 *        Task progress tracker for this session.
	 * @param userSession
	 *        The sub-session of the application window the message is sent in, or {@code null} for
	 *        a run that belongs to no window. With a window, the run works in a sub-session derived
	 *        from it, so that its tools operate on the window's UI. Without one, it runs in a session
	 *        of its own with the account's language and time zone, and its tools reach no window.
	 * @param userName
	 *        Display name of the user sending the message.
	 * @param userMessage
	 *        The message text.
	 * @param attachments
	 *        File attachments sent with the message; may be null or empty.
	 * @return The send result (task ID, or busy/error); never null.
	 * @throws IllegalStateException
	 *         When the tracker serves no account; nothing is sent then.
	 */
	public static SendResult sendMessage(TaskProgressTracker tracker, TLSubSessionContext userSession,
			String userName, String userMessage, List<AttachmentDto> attachments) {
		return sendMessage(tracker, userSession, userName, userMessage, attachments, ChatRunOptions.DEFAULT);
	}

	/**
	 * Sends a user message with optional agent / model / MCP overrides from the chat UI.
	 */
	public static SendResult sendMessage(TaskProgressTracker tracker, TLSubSessionContext userSession,
			String userName, String userMessage, List<AttachmentDto> attachments, ChatRunOptions options) {
		return sendMessage(tracker, userSession, userName, userMessage, attachments, options, List.of());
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
	public static SendResult sendMessage(TaskProgressTracker tracker, TLSubSessionContext userSession,
			String userName, String userMessage, List<AttachmentDto> attachments, ChatRunOptions options,
			List<EnvironmentFact> facts) {
		return sendMessage(tracker, userSession, userName, userMessage, attachments, options, facts,
			RunLimits.spendReading(tracker.getSessionOwner()), false);
	}

	/**
	 * {@link #sendMessage(TaskProgressTracker, TLSubSessionContext, String, String, List, ChatRunOptions, List)}
	 * for a caller that asked {@link #noRoomReason(TaskProgressTracker, RunLimits.SpendReading)}
	 * itself: the send and its run go on with the caller's reading of the account's spend.
	 *
	 * @param spendReading
	 *        The reading the caller's pre-check took, see {@link RunLimits#spendReading}.
	 * @param edited
	 *        Whether the message takes the place of an earlier one the user changed, see
	 *        {@link Turn#edited()}.
	 */
	public static SendResult sendMessage(TaskProgressTracker tracker, TLSubSessionContext userSession,
			String userName, String userMessage, List<AttachmentDto> attachments, ChatRunOptions options,
			List<EnvironmentFact> facts, RunLimits.SpendReading spendReading, boolean edited) {
		Person account = requireAccount(tracker);
		// The window the message is sent in. A chat started by background work for the window - a
		// run of its chat, a tool of that run - names the window by a sub-session derived from it.
		TLSubSessionContext window = userSession == null ? null : ReactWindowRegistry.windowSubSession(userSession);
		AIProcessingState state;
		String taskId;
		ChatState chat;
		String sessionId;
		readSpendOutsideTheLock(tracker, spendReading);
		// Taken with the lead turn a subagent's news starts, so that the two cannot both find the
		// chat idle and start a turn each.
		synchronized (tracker.sendLock()) {
			// The chat the message is sent in, read once: everything below and the whole run go to
			// this chat, also when the window switches to another one meanwhile (#844).
			chat = tracker.activeChat();
			sessionId = chat.sessionId();
			// Busy is per chat session: a run in another session must not block this one.
			if (tracker.hasActiveProcessingStateFor(sessionId)) {
				chat.chat().addMessage(new ChatMessage("System", "Please wait for the current response to complete."));
				return SendResult.busy();
			}

			ResKey noRoom = noRoomKey(tracker, spendReading);
			if (noRoom != null) {
				return SendResult.rejected(noRoom);
			}

			List<ChatMessage.AttachmentMetadata> attachmentMeta = Collections.emptyList();
			if (attachments != null && !attachments.isEmpty()) {
				attachmentMeta = new ArrayList<>();
				for (AttachmentDto att : attachments) {
					attachmentMeta.add(new ChatMessage.AttachmentMetadata(
						att.getFileName(), att.getMimeType(), att.getSize()));
				}
			}
			ChatMessage message = new ChatMessage(userName, userMessage, Instant.now(), attachmentMeta);
			chat.chat().addMessage(message);

			// Persist user message before AI processing starts
			tracker.getSessionManager().persist(chat);

			// Evict any dead state left over from a prior run of this session so it cannot shadow the
			// new run in getProcessingStateForSession (which would swallow the new run's ask-user
			// questions). Prior runs' final events have already been flushed by this point.
			tracker.evictCompletedStatesForSession(sessionId);

			state = registerRun(tracker, chat, sessionId, false);
			taskId = state.getCurrentTaskId();
		}

		ChatRunOptions runOptions = options != null ? options : ChatRunOptions.DEFAULT;
		// Read here, on the thread of the send, and handed to the run as a value: the run's thread may
		// see an older state of a session that was created just before the send.
		TLObject subject = runOptions.subject() != null ? runOptions.subject()
			: sessionSubject(sessionId, tracker.getSessionOwner());
		prepareRun(tracker, state, runOptions, facts, subject, spendReading);

		// Create ConversationLog Turn before submitting background task
		String messageText = userMessage != null ? userMessage.trim() : "";
		ConversationLog convLog = chat.log();
		Turn turn = convLog.startTurn();
		turn.setUserParts(List.of(new Part.TextPart(
			UUID.randomUUID().toString(), Instant.now(), messageText)));
		turn.setEdited(edited);
		state.setConversationLog(convLog);
		state.setProvisionalTitle(ChatTitles.provisional(messageText));

		// SSE handler lookup is deferred to the background task (executeOrchestrator)
		// to avoid a race condition: the JS client reconnects SSE during session switching,
		// and the new SSE connection may not be established yet when the send arrives.

		// Pass state directly to background task so it is immune to tracker-level overwrites
		// The notice is worded now, in the language of the user who sent: it is updated from the
		// worker that takes the next run, which runs for somebody else.
		Resources resources = Resources.getInstance();
		Future<?> future;
		try {
			future = ChatRunExecutor.submit(
				new AIBackgroundTask(tracker, account, state, userMessage, attachments, window),
				position -> announceWaiting(tracker, state, sessionId, resources, position));
		} catch (ChatRunExecutor.NoRoom ex) {
			// The pre-check above said there was room and another request took it in between. Rare,
			// and the only path on which the user's message is already in the conversation - so it is
			// said in the conversation, where they will see it under their own message.
			Logger.info("Chat run refused for '" + userName + "': " + ex.getMessage(), ChatProcessor.class);
			ResKey reason = I18NConstants.TOO_MANY_RUNS_IN_PROGRESS;
			state.completeSuccessfully();
			state.markEnded();
			tracker.removeProcessingState(taskId);
			chat.chat().addMessage(new ChatMessage("System", Resources.getInstance().getString(reason)));
			return SendResult.rejected(reason);
		}
		state._backgroundTask = future;
		// A stop while the run waits takes the notice down at once; the run itself ends when a
		// worker takes it and finds the token cancelled.
		state.getCancellationToken().onCancel(() -> ChatRunExecutor.stopWatching(future));

		tracker.setLastSend(new LastSend(new WeakReference<>(window), state.getRunOptions(), state.getFacts(),
			sessionId, state.getSubject()));
		SubagentWaker waker = tracker.getSessionManager().getSubagentWaker(sessionId);
		if (waker != null) {
			waker.userSent();
		}

		return SendResult.ok(taskId);
	}

	/**
	 * Tells the window of a send where its run waits for a free worker, or that it waits no longer.
	 *
	 * <p>
	 * Kept on the run's state as well, so that a window that connects while the run waits finds the
	 * notice in its {@code run_state} frame.
	 * </p>
	 *
	 * @param position
	 *        The run's place in the queue, counted from {@code 1}; {@code 0} when it no longer waits.
	 */
	private static void announceWaiting(TaskProgressTracker tracker, AIProcessingState state, String sessionId,
			Resources resources, int position) {
		RunWaitingEvent event = RunWaitingEvent.create()
			.setSessionId(sessionId == null ? "" : sessionId)
			.setPosition(position)
			.setText(position > 0
				? resources.getString(
					com.top_logic.ai.chat.layout.I18NConstants.WAITING_FOR_WORKER__POSITION.fill(Integer.valueOf(position)))
				: "");
		state.setWaiting(position > 0 ? event : null);
		ChatEventHandler handler = ChatEventHandlerRegistry.find(tracker);
		if (handler != null) {
			handler.sendRunWaiting(event);
		}
	}

	/**
	 * Starts a turn of the lead in the given chat that opens with its subagents' news rather than with
	 * a message of the user.
	 *
	 * <p>
	 * The turn runs as the user's last message in this window did: in that window, with the agent,
	 * model and facts it was sent with. It is recorded as a turn without user text, and the windows
	 * draw it with a line saying that subagents reported back.
	 * </p>
	 *
	 * @return Whether the turn was started; <code>false</code> when this window shows another chat,
	 *         no window shows it, a turn of it runs already, or the installation has no room.
	 */
	static boolean sendWake(TaskProgressTracker tracker, String sessionId) {
		LastSend last = tracker.getLastSend();
		if (last == null || sessionId == null) {
			return false;
		}
		TLSubSessionContext userSession = last.userSession().get();
		if (userSession == null) {
			return false;
		}
		Person account = tracker.getAccount();
		if (account == null) {
			return false;
		}
		if (ChatEventHandlerRegistry.find(tracker) == null) {
			// Nobody would see the turn, and the window it would act in is gone or reconnecting.
			return false;
		}
		AIProcessingState state;
		String taskId;
		RunLimits.SpendReading spendReading = RunLimits.spendReading(tracker.getSessionOwner());
		readSpendOutsideTheLock(tracker, spendReading);
		ChatState chat;
		synchronized (tracker.sendLock()) {
			// Whether the window shows the chat, and what the turn writes into, read in one step: a
			// switch to another chat in between would start this chat's turn in that chat's log.
			chat = tracker.getSessionManager().openChat(sessionId);
			if (chat == null || tracker.hasActiveProcessingStateFor(sessionId)
				|| noRoomReason(tracker, spendReading) != null) {
				return false;
			}
			tracker.evictCompletedStatesForSession(sessionId);
			state = registerRun(tracker, chat, sessionId, true);
			taskId = state.getCurrentTaskId();
		}
		// The subject the last send read for this chat. Only when the window has sent nothing in this
		// chat since it showed another one, the session is asked here; it was created long before
		// the run whose subagents report now, so this thread sees it.
		TLObject subject = sessionId.equals(last.sessionId()) ? last.subject()
			: sessionSubject(sessionId, tracker.getSessionOwner());
		prepareRun(tracker, state, last.options(), last.facts(), subject, spendReading);

		ConversationLog convLog = chat.log();
		convLog.startTurn().setUserParts(List.of());
		state.setConversationLog(convLog);

		try {
			state._backgroundTask = ChatRunExecutor.submit(new AIBackgroundTask(tracker, account, state,
				null, null, userSession));
		} catch (ChatRunExecutor.NoRoom ex) {
			discardCurrentTurn(convLog);
			state.completeSuccessfully();
			state.markEnded();
			tracker.removeProcessingState(taskId);
			return false;
		}
		Logger.info("Started a lead turn for subagent news in chat " + sessionId + ".", ChatProcessor.class);
		return true;
	}

	/**
	 * The account a run of the given tracker acts as.
	 *
	 * @throws IllegalStateException
	 *         When the tracker serves no account: a run acts as an authenticated user, and there is
	 *         none to act as.
	 */
	private static Person requireAccount(TaskProgressTracker tracker) {
		Person account = tracker.getAccount();
		if (account == null) {
			throw new IllegalStateException(
				"A chat run acts as the account its chat serves, and this chat serves none.");
		}
		return account;
	}

	/**
	 * Reads the account's spend into the given reading now, before the caller takes
	 * {@link TaskProgressTracker#sendLock()}.
	 *
	 * <p>
	 * The reading is a pass over the account's recorded runs on the store's writer thread, and
	 * {@link #noRoomReason(TaskProgressTracker, RunLimits.SpendReading)} asks it under the lock. The
	 * lock orders a send against a wake of the same chat; it does not guard the spend, which runs
	 * change without it. Read here, the check under the lock finds the reading taken and the other
	 * side of the lock does not wait on the writer thread. Reads nothing where no budget applies.
	 * </p>
	 */
	private static void readSpendOutsideTheLock(TaskProgressTracker tracker, RunLimits.SpendReading reading) {
		RunLimits.budgetRefusal(tracker.getSessionOwner(), reading);
	}

	/**
	 * Creates the processing state of a new run of the given chat and registers it with the window.
	 *
	 * <p>
	 * Called under {@link TaskProgressTracker#sendLock()}: once registered, the chat counts as busy
	 * for the other side of the lock.
	 * </p>
	 *
	 * @param wake
	 *        Whether the run is a lead turn started for subagents' news rather than by the user.
	 */
	private static AIProcessingState registerRun(TaskProgressTracker tracker, ChatState chat, String sessionId,
			boolean wake) {
		AIProcessingState state = new AIProcessingState();
		state.setWake(wake);
		state.startProcessing();
		String taskId = tracker.generateTaskId();
		state.setCurrentTaskId(taskId);
		// Before it is registered: that is what the other side of the lock asks for.
		state.setSessionId(sessionId);
		state.setChatState(chat);
		tracker.addProcessingState(taskId, state);
		return state;
	}

	/** Hands a registered run what it is started with. */
	private static void prepareRun(TaskProgressTracker tracker, AIProcessingState state, ChatRunOptions options,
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
	 * How the {@link SubagentWaker} of the given chat in the given window starts a turn and tells the
	 * user.
	 */
	static SubagentWaker.Host wakeHost(TaskProgressTracker tracker, Person owner, String sessionId) {
		return new SubagentWaker.Host() {
			@Override
			public boolean leadRuns() {
				return tracker.hasActiveProcessingStateFor(sessionId);
			}

			@Override
			public boolean wake() {
				return sendWake(tracker, sessionId);
			}

			@Override
			public void wakesExhausted(int wakes) {
				for (ChatEventHandler handler : ChatEventHandlerRegistry.findForSession(owner, sessionId)) {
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
	 * per-account cap - or where the account has spent a budget of the {@code <budget>} section.
	 * </p>
	 *
	 * <p>
	 * <b>Not the gate.</b> {@code AgentFactory} refuses the run whatever this says, and the pool
	 * refuses the submit; this exists so that the ordinary case reads as information rather than as
	 * a turn that failed. Between this answer and the run, another request can take the last place.
	 * </p>
	 */
	public static String noRoomReason(TaskProgressTracker tracker) {
		return noRoomReason(tracker, RunLimits.spendReading(tracker.getSessionOwner()));
	}

	/**
	 * {@link #noRoomReason(TaskProgressTracker)} on a reading of the account's spend that the send
	 * shares with its other budget checks, so that one send reads the spend once (#835).
	 *
	 * @param spendReading
	 *        The send's reading, see {@link RunLimits#spendReading}.
	 */
	public static String noRoomReason(TaskProgressTracker tracker, RunLimits.SpendReading spendReading) {
		ResKey noRoom = noRoomKey(tracker, spendReading);
		return noRoom == null ? null : Resources.getInstance().getString(noRoom);
	}

	/**
	 * {@link #noRoomReason(TaskProgressTracker, RunLimits.SpendReading)} as a key, for a
	 * {@link SendResult#rejected(ResKey) rejected send}.
	 */
	private static ResKey noRoomKey(TaskProgressTracker tracker, RunLimits.SpendReading spendReading) {
		if (!ChatRunExecutor.hasRoom()) {
			Logger.info("Chat run refused: " + ChatRunExecutor.noRoomDescription(), ChatProcessor.class);
			return I18NConstants.TOO_MANY_RUNS_IN_PROGRESS;
		}
		ResKey capRefusal = RunLimits.concurrencyRefusal(tracker.getSessionOwner());
		if (capRefusal == null) {
			// A budget that is spent refuses the run where it starts too, but there no answer is
			// written under which the chat could show the sentence (#722).
			capRefusal = RunLimits.budgetRefusal(tracker.getSessionOwner(), spendReading);
		}
		return capRefusal;
	}

	/**
	 * Returns whether an AI task is currently in progress for the given tracker.
	 */
	public static boolean isProcessing(TaskProgressTracker tracker) {
		return tracker.hasActiveProcessingState();
	}

	/**
	 * Returns the current task ID for the given tracker, or null if none.
	 */
	public static String getCurrentTaskId(TaskProgressTracker tracker) {
		AIProcessingState state = tracker.getAnyActiveProcessingState();
		return state != null ? state.getCurrentTaskId() : null;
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
	 * Converts an {@link AttachmentDto} to a tl-ai-core {@link ContentPart}.
	 *
	 * <p>
	 * Images are converted to {@link ImageContent}, PDFs to {@link PdfContent}, both
	 * with the {@link AttachmentDto#getFileName() file name} of the attachment. Unsupported types
	 * produce a placeholder {@link TextContent} - and an image type outside
	 * {@link ImageContent#ACCEPTED_MEDIA_TYPES} is exactly that: being an image is not enough to be
	 * sendable.
	 * </p>
	 *
	 * <p>
	 * Package-visible for testing.
	 * </p>
	 */
	static ContentPart toContentPart(AttachmentDto att) {
		String mimeType = ImageContent.normalizeMediaType(att.getMimeType());
		String base64 = att.getBase64Data();
		if (mimeType.startsWith("image/")) {
			if (!ImageContent.isAccepted(mimeType)) {
				// The default AttachmentPolicy of the framework's own agent (MODEL_READABLE) refuses
				// this type already; an application that allows it, or a caller that bypassed the
				// policy, gets the answer every other unsendable attachment gets - a marker the model
				// can explain to the user - rather than a payload only the provider can reject.
				return new TextContent("[Unsupported attachment: " + att.getFileName() + " - "
					+ mimeType + " images are not accepted. Accepted image types are "
					+ ImageContent.acceptedMediaTypes() + ".]");
			}
			return new ImageContent("data:" + mimeType + ";base64," + base64, mimeType, att.getFileName());
		} else if ("application/pdf".equals(mimeType)) {
			return new PdfContent(base64, mimeType, att.getFileName());
		}
		return new TextContent("[Unsupported attachment: " + att.getFileName() + "]");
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
	 * A tracker that declares itself {@link TaskProgressTracker#isUnattended() unattended} - the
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
	 * Package-visible rather than private so a test can ask what a tracker's runs are given; it has
	 * one production caller, {@link #runInternal}.
	 * </p>
	 *
	 * @param subject
	 *        The object the run is about, as the send captured it; <code>null</code> for none.
	 */
	static ToolContext buildToolContext(UserInteractionStore interactionStore,
			TaskProgressTracker taskTracker, ChatState chat, TLObject subject, CancellationToken cancellationToken) {
		// The run's own chat decides, not the one the window shows by the time the run starts - and
		// it decides at every call, so the switch reaches the turn that is running (#943).
		ApprovalCallback approvalCallback =
			new ChatApprovalCallback(interactionStore, chat, !taskTracker.isWindowless());
		// The one token of the run is shared between context and transaction scope so lock-retry
		// waits also end promptly when the user cancels the run.
		// The chat user is the run's principal: their roles decide which tools the agent may use, and
		// their model access rights which objects those tools may touch. An interactive run always
		// has a human who can answer an approval prompt, so it is not a background run; a scheduled
		// one says so on its tracker and is bounded by the policy's <background-allowlist> instead.
		// Every command of the chat controls refuses a window nobody is signed in to, so there is a
		// user here; the factory refuses if there is not, rather than running unchecked.
		// Which context that is, is the installation's decision (Gitea #381): the default answers
		// approval by the tool's mode, an application that configured its own factory answers it from
		// the call.
		boolean unattended = taskTracker.isUnattended();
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
	 * of the run's account, which answers it. A window showing another chat is not addressed: with concurrent runs in different sessions, a
	 * background run's events would otherwise render into the wrong chat. Its progress is recovered
	 * from the live log when the user switches back.
	 * </p>
	 *
	 * <p>
	 * The windows are looked up per event, never captured: the browser reopens its stream on a
	 * session switch, and another window may open the conversation at any point of the run.
	 * </p>
	 *
	 * @param startedIn
	 *        The tracker of the window the run was started in.
	 * @param chat
	 *        The chat the run writes into, where its tokens are counted. A state without a chat is
	 *        shown in the window the run was started in alone.
	 * @param owner
	 *        The account the run belongs to.
	 * @param log
	 *        The run's log listener. It must see every event before this listener does: it is what
	 *        says where in the run's text a delta ends.
	 */
	public static AgentEventListener streamForwarder(TaskProgressTracker startedIn, ChatState chat,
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
				subagentEndRecorded(startedIn, owner, sessionId, log.log());
			} else if (event instanceof AgentEvent.SubagentRunning) {
				// The part now says RUNNING; a copy another window loaded while it was queued does not.
				subagentPartRecorded(startedIn, owner, sessionId, log.log());
			}
			// What the run asks goes only to the account that answers it; everything else to whoever
			// watches the conversation.
			List<ChatEventHandler> targets = asksTheUser(event)
				? ChatEventHandlerRegistry.findAnswerTargets(startedIn, owner, sessionId)
				: ChatEventHandlerRegistry.findStreamTargets(startedIn, sessionId);
			for (ChatEventHandler handler : targets) {
				if (event instanceof AgentEvent.TextDelta delta) {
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
		Turn turn = log.currentTurn();
		if (turn == null) {
			return ChatEventHandler.AnsweredTurn.UNKNOWN;
		}
		String userText = turn.userParts().stream()
			.filter(Part.TextPart.class::isInstance)
			.map(part -> ((Part.TextPart) part).text())
			.filter(text -> !text.isEmpty())
			.collect(Collectors.joining("\n"));
		return new ChatEventHandler.AnsweredTurn(turnId(turn), userText, turn.turnNumber(), turn.edited(),
			!turn.userParts().isEmpty());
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
	 * Has every window that holds a copy of the conversation read it back, because a subagent's end
	 * was written into its recorded transcript.
	 *
	 * <p>
	 * The end is recorded in the log of the run that started the subagent, and the copies other
	 * windows loaded still show it at work - so does a copy this window loaded anew since. Each reads
	 * the conversation back with its next request; the end is in the database by then (see
	 * {@link ConversationLogListener}). A window that holds the very log the end was recorded in is
	 * up to date already, and a window running a turn in the conversation keeps its copy: the turn is
	 * being written into it.
	 * </p>
	 */
	private static void subagentEndRecorded(TaskProgressTracker startedIn, Person owner, String sessionId,
			ConversationLog recordedIn) {
		if (sessionId == null) {
			return;
		}
		subagentPartRecorded(startedIn, owner, sessionId, recordedIn);
		// A window shows the chat as the subagent ends: the user sees the end there, so the chat
		// list must not report it as news.
		if (!ChatEventHandlerRegistry.findForSession(owner, sessionId).isEmpty()) {
			ChatHistoryService.markSeen(
				ChatHistoryService.findAccessibleSession(sessionId, owner, SimpleBoundCommandGroup.WRITE));
		}
	}

	/**
	 * Has every window that holds a copy of the conversation read it back, because a subagent's part
	 * was rewritten in its recorded transcript - see {@link #subagentEndRecorded}.
	 */
	private static void subagentPartRecorded(TaskProgressTracker startedIn, Person owner, String sessionId,
			ConversationLog recordedIn) {
		if (sessionId == null) {
			return;
		}
		Set<TaskProgressTracker> windows = new LinkedHashSet<>();
		windows.add(startedIn);
		for (ChatEventHandler handler : ChatEventHandlerRegistry.findOfAccount(owner)) {
			if (handler.getTracker() != null) {
				windows.add(handler.getTracker());
			}
		}
		// A reader of the conversation holds a copy as well.
		for (ChatEventHandler handler : ChatEventHandlerRegistry.findViewers(sessionId)) {
			windows.add(handler.getTracker());
		}
		for (TaskProgressTracker window : windows) {
			if (!window.hasActiveProcessingStateFor(sessionId)) {
				window.getSessionManager().markChangedElsewhere(sessionId, recordedIn);
			}
		}
	}

	/**
	 * Every chat UI that has to be told how this run ended, each with its copy of the conversation
	 * brought up to date.
	 *
	 * <p>
	 * The answer and the error that replaces it are addressed to the <em>conversation</em>, not to
	 * the tab that sent the message. That tab is often gone by the time the run finishes - the user
	 * closed it, reloaded the page, or signed in again somewhere else - while another window has the
	 * conversation open and is showing it as still running: one of the same account, or one of an
	 * account that may read the conversation. Sending only to the
	 * handler captured at run start left that window spinning for ever and wrote one line into the
	 * log: "SSE handler closed, no replacement found - dropping message_complete" (issue #512).
	 * </p>
	 */
	private static List<ChatEventHandler> completionTargets(AIProcessingState state,
			TaskProgressTracker tracker) {
		List<ChatEventHandler> targets =
			ChatEventHandlerRegistry.findViewers(state.getSessionId(), state.getSseHandler());
		// The turn is recorded now, in the database and in the cache of the run's own window. A
		// window that only watched the run still holds the conversation as it was when it opened
		// it; it reads it back with the next request it makes, the one that shows the finished
		// turn (issue #544).
		for (ChatEventHandler target : targets) {
			TaskProgressTracker window = target.getTracker();
			if (window != null && window != tracker) {
				window.getSessionManager().markChangedElsewhere(state.getSessionId());
			}
		}
		return targets;
	}

	/**
	 * Background task for AI processing with detailed progress tracking.
	 *
	 * <p>
	 * The {@link AIProcessingState} is captured at construction time (not read from the tracker at
	 * execution time) to eliminate the race window where a concurrent request could overwrite the
	 * tracker's state before this task starts.
	 * </p>
	 *
	 * <p>
	 * The run acts as the account of its chat, bound explicitly, and works for the window the
	 * message was sent in, if any. Identity and window are separate: the person of the window's
	 * sub-session is not read for the identity of the run.
	 * </p>
	 */
	static class AIBackgroundTask implements Runnable {
		private final TaskProgressTracker _taskTracker;

		private final Person _account;

		private final AIProcessingState _state;
		private final String _userMessage;
		private final List<AttachmentDto> _attachments;

		private final SubSessionContext _userSession;

		/** What the chat is named after once this run has ended, <code>null</code> for nothing. */
		private ChatTitleService.FirstExchange _firstExchange;

		/** */
		AIBackgroundTask(TaskProgressTracker taskTracker, Person account, AIProcessingState state,
				String userMessage, List<AttachmentDto> attachments, TLSubSessionContext userSession) {
			_taskTracker = taskTracker;
			// The account the tracker serves; the run acts as it, with or without a window.
			_account = Objects.requireNonNull(account);
			_state = state;
			_userMessage = userMessage;
			_attachments = attachments;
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
						_firstExchange = executeOrchestrator(_taskTracker, state, _userMessage, _attachments);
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
							for (ChatEventHandler handler : completionTargets(state, _taskTracker)) {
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
						Thread.currentThread().interrupt();
						state.completeWithError(ex);
						return null;
					} catch (Throwable ex) {
						Logger.error("AI processing failed: " + ex.getMessage(), ex, ChatProcessor.class);
						state.completeWithError(ex instanceof Exception ? (Exception) ex : new RuntimeException(ex));
						notifyError(state, ex instanceof Exception ? (Exception) ex : new RuntimeException(ex));
						return null;
					}
				});
			} catch (Throwable ex) {
				Logger.error("Failed to run background task: " + ex.getMessage(), ex, ChatProcessor.class);
				state.completeWithError(ex instanceof Exception ? (Exception) ex : new RuntimeException(ex));
				notifyError(state, ex instanceof Exception ? (Exception) ex : new RuntimeException(ex));
			} finally {
				// News that arrived too late for this turn to read waits for the next one. After a stop,
				// no turn is started for news until the user's next message, as after the stop button:
				// a stop by the cancel marker or of a scheduled task reaches only the token of the run.
				try {
					SubagentWaker waker = _taskTracker.getSessionManager().getSubagentWaker(state.getSessionId());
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
				// To whoever is looking at this chat, for the reason completionTargets gives: a run
				// that died after its window closed leaves every other window spinning on a turn
				// that has ended, exactly as a completed one does.
				ProviderErrorEvent event = ProviderErrorEvent.create()
					.setKind(kind)
					.setErrorMessage(message != null ? message : ex.getClass().getSimpleName());
				for (ChatEventHandler handler : completionTargets(state, _taskTracker)) {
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
				chat = _taskTracker.getChat();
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
			case BUDGET_EXHAUSTED -> RunLimits.budgetStopNotice(context.security());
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

		// Session context: captured at creation, never changes.
		// Ensures background task writes to the correct chat even if the user switches sessions.
		private volatile String _sessionId = null;
		private volatile ChatState _chatState = null;

		// User interaction store for HITL flow
		private volatile UserInteractionStore _userInteractionStore = null;

		// Result accumulation
		private final List<ChatMessage> _pendingMessages = new ArrayList<>();

		// SSE handler for push-based updates
		private volatile ChatEventHandler _sseHandler;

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

		/** The SSE handler for push-based real-time updates; may be null. */
		public ChatEventHandler getSseHandler() {
			return _sseHandler;
		}

		/**
		 * Sets the SSE handler.
		 *
		 * @param handler
		 *        The handler; may be null.
		 */
		public void setSseHandler(ChatEventHandler handler) {
			_sseHandler = handler;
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

		private SendResult(String taskId, boolean busy, ResKey reason) {
			_taskId = taskId;
			_busy = busy;
			_reason = reason;
		}

		/**
		 * Creates a successful send result with the given task ID.
		 *
		 * @param taskId
		 *        The task ID.
		 */
		public static SendResult ok(String taskId) {
			return new SendResult(taskId, false, null);
		}

		/** Creates a busy send result (AI is already processing). */
		public static SendResult busy() {
			return new SendResult(null, true, null);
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
			return new SendResult(null, false, reason);
		}

		/** The task ID if successful; null otherwise. */
		public String getTaskId() {
			return _taskId;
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
