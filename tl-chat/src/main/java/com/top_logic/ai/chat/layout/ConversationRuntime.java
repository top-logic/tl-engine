/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.messages.DraftEvent;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionSettings;
import com.top_logic.ai.core.execution.AgentTaskMirror;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.memory.CompactionStrategies;
import com.top_logic.ai.core.memory.CompactionStrategy;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogReplay;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.InterruptedTranscript;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.basic.Logger;
import com.top_logic.basic.listener.Registration;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.error.TopLogicException;

/**
 * What one conversation holds while it is in use, once per process: its {@link ChatState}, its runs,
 * its subagents and the chat UIs that observe it.
 *
 * <p>
 * Every window showing the conversation, every run of it and every scheduled or headless entry
 * point works on this one object. There is therefore one transcript in memory, one plan and one set
 * of settings, whoever started the last run, and "a turn of this conversation runs" is one answer
 * for the whole installation: a second send into a conversation that runs is answered busy, whatever
 * window it comes from ({@link #isBusy()}).
 * </p>
 *
 * <p>
 * A run tells what it does to the {@link ChatEventHandler}s registered here ({@link #addHandler}),
 * and to no other: the windows that show another conversation are never asked.
 * </p>
 *
 * <p>
 * Instances are handed out by {@link ConversationRuntimes}, which keeps the runtime of a stored
 * conversation under its id. A run that belongs to no stored conversation has a runtime of its own
 * ({@link ConversationRuntimes#detached()}), which nobody else finds.
 * </p>
 */
public final class ConversationRuntime {

	/** Before this, no subagent of this process can have started; see {@link InterruptedTranscript}. */
	private static final Instant PROCESS_START =
		Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime());

	/**
	 * Fallback context window budget for the memory of a conversation, used only while no default
	 * model is available. The agent runner re-aligns the memory with the effective per-agent context
	 * window before each run.
	 */
	private static final int DEFAULT_CONTEXT_WINDOW_TOKENS = 128_000;

	/** The start of the {@link #key()} of a conversation that is not stored yet. */
	public static final String TRANSIENT_KEY_PREFIX = "t:";

	private final String _sessionId;

	/** Guards {@link #_chat} and the subagent fields. */
	private final Object _lock = new Object();

	/** Guards the decision that the conversation is idle and a turn may start; see {@link #sendLock()}. */
	private final Object _sendLock = new Object();

	/** The state of the conversation, read on first use; guarded by {@link #_lock}. */
	private ChatState _chat;

	/** The runs of the conversation by task id, the one in progress and those not yet cleaned up. */
	private final Map<String, AIProcessingState> _runs = new ConcurrentHashMap<>();

	/** What the last message of the user was sent with; see {@link #lastSend()}. */
	private volatile ChatProcessor.LastSend _lastSend;

	/** The chat UIs observing this conversation. */
	private final List<HandlerRegistration> _handlers = new CopyOnWriteArrayList<>();

	/** Borrowed from {@link SubagentRegistries} while this runtime listens to its registry. */
	private SubagentRegistries.Lease _subagentLease;

	/** The registry of the conversation's subagents, <code>null</code> while none is attached. */
	private SubagentJobRegistry _subagentRegistry;

	/** The account the subagents ask, once listeners for it are attached. */
	private Person _subagentResponder;

	/** What listens to {@link #_subagentRegistry} for this conversation. */
	private final List<SubagentJobRegistry.Listener> _subagentListeners = new ArrayList<>();

	/** Starts a lead turn for the news of {@link #_subagentRegistry}. */
	private SubagentWaker _subagentWaker;

	/** Whether {@link #close()} was called. */
	private boolean _closed;

	/** What names a conversation that is not stored yet for the browser. */
	private final String _transientKey = TRANSIENT_KEY_PREFIX + UUID.randomUUID();

	/** The unsent text of each account. */
	private final Map<Person, String> _drafts = new ConcurrentHashMap<>();

	/** The unsent files of each account. Guarded by itself. */
	private final Map<Person, ChatAttachments> _attachments = new HashMap<>();

	/**
	 * Creates a {@link ConversationRuntime}.
	 *
	 * @param sessionId
	 *        The id of the stored conversation; <code>null</code> for a run that belongs to none.
	 */
	ConversationRuntime(String sessionId) {
		_sessionId = sessionId;
	}

	/**
	 * What names this conversation for the browser: the id of the chat, or a key of its own for a
	 * conversation that is not stored yet.
	 */
	public String key() {
		return _sessionId != null ? _sessionId : _transientKey;
	}

	/**
	 * The text the given account has written in this conversation and not sent yet; empty for none.
	 */
	public String draft(Person account) {
		return account == null ? "" : _drafts.getOrDefault(account, "");
	}

	/**
	 * Remembers what the given account has written in this conversation and not sent yet, and tells
	 * the other places of that account showing the conversation.
	 *
	 * @param account
	 *        The account; <code>null</code> stores nothing.
	 * @param text
	 *        The unsent text; <code>null</code> or empty clears it.
	 * @param origin
	 *        The chat UI the text was written in, which is not told; <code>null</code> tells every
	 *        one.
	 */
	public void setDraft(Person account, String text, ChatEventHandler origin) {
		if (account == null) {
			return;
		}
		String value = text == null ? "" : text;
		String before = value.isEmpty() ? _drafts.remove(account) : _drafts.put(account, value);
		if (!value.equals(before == null ? "" : before)) {
			draftChanged(account, origin, true);
		}
	}

	/**
	 * The files the given account has attached in this conversation and not sent yet.
	 *
	 * <p>
	 * A change of them is told to every place of the account showing the conversation.
	 * </p>
	 */
	public ChatAttachments attachments(Person account) {
		synchronized (_attachments) {
			ChatAttachments result = _attachments.get(account);
			if (result == null) {
				result = new ChatAttachments();
				result.addListener(() -> draftChanged(account, null, false));
				_attachments.put(account, result);
			}
			return result;
		}
	}

	/** The files of the given account, if any were attached; <code>null</code> otherwise. */
	private ChatAttachments existingAttachments(Person account) {
		synchronized (_attachments) {
			return _attachments.get(account);
		}
	}

	/** The unsent text and files of the given account. */
	public DraftEvent draftEvent(Person account) {
		ChatAttachments files = account == null ? null : existingAttachments(account);
		return DraftEvent.create()
			.setText(draft(account))
			.setAttachments(files == null ? List.of() : files.list());
	}

	private void draftChanged(Person account, ChatEventHandler origin, boolean textChanged) {
		DraftEvent event = draftEvent(account);
		for (ChatEventHandler handler : handlersOf(account)) {
			if (handler != origin) {
				handler.sendDraft(event, textChanged);
			}
		}
	}

	/**
	 * Moves what the accounts have not sent yet, and the settings of the conversation, to the given
	 * runtime of the stored chat this conversation became.
	 *
	 * @param account
	 *        The account that stored the chat, as which its state is read.
	 */
	void handOverTo(ConversationRuntime stored, Person account) {
		List<Map.Entry<Person, ChatAttachments>> files;
		synchronized (_attachments) {
			files = new ArrayList<>(_attachments.entrySet());
			_attachments.clear();
		}
		for (Map.Entry<Person, ChatAttachments> entry : files) {
			ChatAttachments source = entry.getValue();
			source.moveTo(stored.attachments(entry.getKey()), source.entries());
		}
		for (Map.Entry<Person, String> entry : new ArrayList<>(_drafts.entrySet())) {
			stored.setDraft(entry.getKey(), entry.getValue(), null);
		}
		_drafts.clear();
		ChatState chat = loadedChatState();
		if (chat != null) {
			ChatState target = stored.chatState(account);
			// The approval mode is stored with the chat, which was created with the one its first send named.
			target.setEffort(chat.effort());
		}
	}

	/** The id of the conversation, <code>null</code> for a runtime that belongs to no stored one. */
	public String sessionId() {
		return _sessionId;
	}

	/**
	 * The state of the conversation, read from the database on first use.
	 *
	 * @param reader
	 *        The account the state is read for when it is not in memory yet; the caller has made
	 *        sure that it may read the conversation.
	 */
	public ChatState chatState(Person reader) {
		synchronized (_lock) {
			if (_chat == null) {
				_chat = _sessionId == null
					? new ChatState(null, null, new Chat(), createDefaultMemory(), new ConversationLog(), new TaskStore())
					: load(_sessionId, reader);
			}
			return _chat;
		}
	}

	/** The state of the conversation if it is in memory, else <code>null</code>. */
	public ChatState loadedChatState() {
		synchronized (_lock) {
			return _chat;
		}
	}

	/**
	 * The lock under which a send decides that the conversation is idle and registers its run, so
	 * that two sends - from two windows, or a send and a lead turn started for subagents' news -
	 * cannot both start.
	 */
	public Object sendLock() {
		return _sendLock;
	}

	/** Registers a run of this conversation. */
	void addRun(String taskId, AIProcessingState state) {
		_runs.put(taskId, state);
	}

	/** Takes the run of the given task out of this conversation; a no-op for <code>null</code>. */
	public void removeRun(String taskId) {
		if (taskId != null) {
			_runs.remove(taskId);
		}
	}

	/** The run of the given task, or <code>null</code>. */
	public AIProcessingState run(String taskId) {
		return taskId == null ? null : _runs.get(taskId);
	}

	/**
	 * The run of this conversation: the one in progress, else one that ended and was not cleaned up
	 * yet; <code>null</code> for none.
	 */
	public AIProcessingState run() {
		AIProcessingState ended = null;
		for (AIProcessingState state : _runs.values()) {
			if (state.isProcessing()) {
				return state;
			}
			if (ended == null) {
				ended = state;
			}
		}
		return ended;
	}

	/** Whether a turn of this conversation is in progress. */
	public boolean isBusy() {
		for (AIProcessingState state : _runs.values()) {
			if (state.isProcessing()) {
				return true;
			}
		}
		return false;
	}

	/** The runs of this conversation, in no particular order. */
	public List<AIProcessingState> runs() {
		return new ArrayList<>(_runs.values());
	}

	/**
	 * Forgets the runs of this conversation that have ended, so that a run that ended cannot shadow a
	 * new one. Called when a run starts; a run in progress is never touched.
	 */
	void evictEndedRuns() {
		_runs.values().removeIf(state -> !state.isProcessing());
	}

	/** What the user's last message in this conversation was sent with, <code>null</code> for none. */
	ChatProcessor.LastSend lastSend() {
		return _lastSend;
	}

	/** @see #lastSend() */
	void setLastSend(ChatProcessor.LastSend lastSend) {
		_lastSend = lastSend;
	}

	/**
	 * Registers a chat UI that is told what the runs of this conversation do.
	 *
	 * @return The registration; disposing it ends the notification.
	 */
	public Registration addHandler(ChatEventHandler handler) {
		HandlerRegistration registration = new HandlerRegistration(handler);
		_handlers.add(registration);
		observersChanged(handler);
		return registration;
	}

	private void observersChanged(ChatEventHandler changed) {
		for (ChatEventHandler handler : handlers()) {
			if (handler != changed) {
				handler.observersChanged();
			}
		}
	}

	/**
	 * The active chat UIs observing this conversation - every chat control a window displays for it.
	 */
	public List<ChatEventHandler> handlers() {
		List<ChatEventHandler> result = new ArrayList<>();
		for (HandlerRegistration registration : _handlers) {
			ChatEventHandler handler = registration._handler;
			if (handler.isActive()) {
				result.add(handler);
			}
		}
		return result;
	}

	/**
	 * The active chat UIs of the given account observing this conversation.
	 *
	 * <p>
	 * A draft and what a run asks to be answered go only to these: only the run's account answers it.
	 * </p>
	 */
	public List<ChatEventHandler> handlersOf(Person account) {
		List<ChatEventHandler> result = new ArrayList<>();
		if (account == null) {
			return result;
		}
		for (ChatEventHandler handler : handlers()) {
			if (account.equals(accountOf(handler))) {
				result.add(handler);
			}
		}
		return result;
	}

	/** Whether a window of the given account shows this conversation. */
	public boolean isShownTo(Person account) {
		return !handlersOf(account).isEmpty();
	}

	/** The account a chat UI acts for: its own answer, else the one of its window. */
	private static Person accountOf(ChatEventHandler handler) {
		return handler.getAccount();
	}

	/** Whether nothing keeps this runtime in use: no observer, no run, no subagent at work. */
	boolean isIdle() {
		if (!handlers().isEmpty() || !_runs.isEmpty()) {
			return false;
		}
		synchronized (_lock) {
			return _subagentRegistry == null || _subagentRegistry.isIdle();
		}
	}

	/**
	 * The registry of this conversation's subagents, attached on first use; <code>null</code> for a
	 * runtime that belongs to no stored conversation.
	 *
	 * <p>
	 * Once an account that answers what the subagents ask is known, this runtime registers their
	 * requests so that any window of the account can answer them
	 * ({@link PendingInteractionRegistry#subagentListener}), and starts a lead turn when they have
	 * news ({@link SubagentWaker}).
	 * </p>
	 *
	 * @param responder
	 *        The account that may write the conversation and answers its subagents;
	 *        <code>null</code> when the caller may only read it.
	 */
	public SubagentJobRegistry subagentRegistry(Person responder) {
		if (_sessionId == null) {
			return null;
		}
		synchronized (_lock) {
			if (_closed) {
				return SubagentRegistries.forKey(subagentKey());
			}
			if (_subagentRegistry == null) {
				_subagentLease = SubagentRegistries.attach(subagentKey());
				_subagentRegistry = _subagentLease.registry();
				// Before any listener that registers a job: a job's end must be heard also once this
				// runtime has stopped listening.
				PendingInteractionRegistry.forgetEndedOf(_subagentRegistry);
			}
			if (responder != null && _subagentResponder == null) {
				_subagentResponder = responder;
				_subagentListeners.add(PendingInteractionRegistry.subagentListener(responder, this, _sessionId));
				_subagentWaker = new SubagentWaker(_subagentRegistry, ChatProcessor.wakeHost(this, responder));
				_subagentListeners.add(_subagentWaker);
				for (SubagentJobRegistry.Listener listener : _subagentListeners) {
					_subagentRegistry.addListener(listener);
				}
				_subagentWaker.leadRunEnded();
			}
			return _subagentRegistry;
		}
	}

	/**
	 * The registry of this conversation's subagents if one exists, attached to this runtime; else
	 * <code>null</code>.
	 *
	 * <p>
	 * A registry outlives the runtime of its conversation; showing the conversation again listens to
	 * it again, so that a subagent that finishes or asks before anybody sends wakes the lead.
	 * </p>
	 *
	 * @param responder
	 *        See {@link #subagentRegistry(Person)}.
	 */
	public SubagentJobRegistry existingSubagentRegistry(Person responder) {
		if (_sessionId == null) {
			return null;
		}
		synchronized (_lock) {
			if (_subagentRegistry == null && SubagentRegistries.find(subagentKey()) == null) {
				return null;
			}
		}
		return subagentRegistry(responder);
	}

	/**
	 * The account the subagents of this conversation ask, <code>null</code> while no account that may
	 * write the conversation has used it.
	 */
	Person subagentResponder() {
		synchronized (_lock) {
			return _subagentResponder;
		}
	}

	/** The waker of this conversation's subagents, <code>null</code> while none is attached. */
	SubagentWaker subagentWaker() {
		synchronized (_lock) {
			return _subagentWaker;
		}
	}

	/**
	 * The user stopped a run of this conversation: no turn of the lead is started for its subagents'
	 * news until their next message.
	 */
	public void holdSubagentWakes() {
		SubagentWaker waker = subagentWaker();
		if (waker != null) {
			waker.userStopped();
		}
	}

	private String subagentKey() {
		return SubagentRegistries.conversationKey(_sessionId);
	}

	/**
	 * Stops the given run of this conversation, as the stop button does: its subagents, then the run.
	 *
	 * <p>
	 * What the cancelled subagents report does not start the lead again. Cancelling the run's token
	 * ends a wait for an approval or an answer as well, which the run then discards.
	 * </p>
	 */
	public void cancelRun(AIProcessingState state) {
		SubagentJobRegistry registry;
		synchronized (_lock) {
			registry = _subagentRegistry;
		}
		if (registry != null) {
			holdSubagentWakes();
			int cancelledSubagents = registry.cancelAll();
			if (cancelledSubagents > 0) {
				Logger.info("Cancelled " + cancelledSubagents + " running subagent(s) on orchestrator cancel.",
					ConversationRuntime.class);
			}
		}
		if (state.getCancellationToken() != null) {
			state.getCancellationToken().cancel();
		}
	}

	/**
	 * Stops listening to the subagents of this conversation; they work on in their registry.
	 *
	 * <p>
	 * Called when the runtime is no longer in use or its conversation was deleted. A registry nobody
	 * listens to is forgotten after a while (see {@link SubagentRegistries}).
	 * </p>
	 */
	void close() {
		synchronized (_lock) {
			_closed = true;
			if (_subagentWaker != null) {
				_subagentWaker.close();
				_subagentWaker = null;
			}
			if (_subagentRegistry != null) {
				for (SubagentJobRegistry.Listener listener : _subagentListeners) {
					_subagentRegistry.removeListener(listener);
				}
			}
			_subagentListeners.clear();
			_subagentRegistry = null;
			_subagentResponder = null;
			if (_subagentLease != null) {
				_subagentLease.close();
				_subagentLease = null;
			}
		}
	}

	/**
	 * Stores the settings of the conversation that the chat changes - approved tools, loaded skills,
	 * effort -, each only when it changed.
	 *
	 * <p>
	 * The conversation itself is stored per run by the agent runner, the plan by the run's
	 * {@link AgentTaskMirror}, and the approval mode by the switch alone. Must not be called under a
	 * lock of this runtime: the write waits for the writer thread of the {@link AgentExecutionStore}.
	 * </p>
	 *
	 * @param actor
	 *        The account the settings are stored for; nothing is stored unless it may write the
	 *        conversation.
	 */
	public void persistSettings(Person actor) {
		ChatState chat = loadedChatState();
		if (chat == null || _sessionId == null || actor == null) {
			return;
		}
		SessionSettings settings =
			new SessionSettings(chat.effort(), chat.approvedTools(), List.copyOf(chat.loadedSkills()));
		try {
			TLObject session =
				ChatHistoryService.findAccessibleSession(_sessionId, actor, SimpleBoundCommandGroup.WRITE);
			if (session != null) {
				ChatHistoryService.saveSettings(session, settings);
			}
		} catch (Exception ex) {
			Logger.error("Failed to persist session " + _sessionId + ": " + ex.getMessage(), ex,
				ConversationRuntime.class);
		}
	}

	/** Builds the state of a conversation from what the database holds. */
	private static ChatState load(String sessionId, Person reader) {
		ConversationMemory memory = createDefaultMemory();
		ConversationLog convLog = new ConversationLog();
		AgentSession stored = null;
		try {
			TLObject session =
				ChatHistoryService.findAccessibleSession(sessionId, reader, SimpleBoundCommandGroup.READ);
			if (session instanceof AgentSession chat) {
				String json = ChatHistoryService.loadConversationJson(chat);
				boolean recorded = json != null && !json.isEmpty();
				if (recorded) {
					convLog = ConversationLogSerializer.fromJson(json);
				}
				convLog.setFiles(AgentExecutionStore.filesOf(chat));
				if (recorded) {
					InterruptedTranscript.endInterruptedSubagents(convLog, PROCESS_START);
					ConversationLogReplay.rebuildMemory(convLog, memory);
				}
				stored = chat;
			}
		} catch (Exception ex) {
			Logger.error("Failed to load session " + sessionId + ": " + ex.getMessage(), ex,
				ConversationRuntime.class);
		}
		ChatState result = new ChatState(sessionId, reader, new Chat(), memory, convLog, restoreTasks(stored));
		if (stored != null) {
			loadSettings(stored, result);
		}
		return result;
	}

	/** The plan of the given chat, as its tasks say; an empty one when it cannot be read. */
	private static TaskStore restoreTasks(AgentSession session) {
		try {
			return AgentTaskMirror.restore(session);
		} catch (RuntimeException ex) {
			Logger.error("Failed to restore the plan of a chat: " + ex.getMessage(), ex, ConversationRuntime.class);
			return new TaskStore();
		}
	}

	/**
	 * Loads what the given chat stores into its state: approval mode, approved tools, loaded skills,
	 * effort, and the tokens its recorded runs spent.
	 */
	private static void loadSettings(AgentSession session, ChatState chat) {
		try {
			chat.setApprovalMode(AgentExecutionStore.approvalModeOf(session));
			SessionSettings settings = AgentExecutionStore.settingsOf(session);
			chat.loadApprovedTools(settings.approvedTools());
			chat.loadLoadedSkills(new LinkedHashSet<>(settings.loadedSkills()));
			chat.setEffort(settings.effort());
			chat.setTokenUsage(ChatHistoryService.tokenUsage(session));
		} catch (RuntimeException ex) {
			Logger.error("Failed to load the settings of a chat: " + ex.getMessage(), ex, ConversationRuntime.class);
		}
	}

	/**
	 * Creates a default {@link ConversationMemory} with the summarization strategy of the default
	 * model, or truncation when there is none.
	 */
	private static ConversationMemory createDefaultMemory() {
		CompactionStrategy strategy = CompactionStrategies.forDefaultModel();
		return ConversationMemory.withDefaults(strategy, resolveContextWindow());
	}

	private static int resolveContextWindow() {
		LLMProviderService registry = LLMProviderService.getInstance();
		AgentRuntimeService runtime = AgentRuntimeService.getInstance();
		if (registry == null || runtime == null) {
			return DEFAULT_CONTEXT_WINDOW_TOKENS;
		}
		ModelRef target;
		try {
			target = runtime.defaultTarget();
		} catch (TopLogicException ex) {
			return DEFAULT_CONTEXT_WINDOW_TOKENS;
		}
		ModelInfo info = registry.getModel(target);
		if (info == null) {
			return DEFAULT_CONTEXT_WINDOW_TOKENS;
		}
		return info.limits().contextWindow();
	}

	@Override
	public String toString() {
		return "ConversationRuntime(" + _sessionId + ")";
	}

	/** One registered {@link ChatEventHandler}. */
	private final class HandlerRegistration implements Registration {

		final ChatEventHandler _handler;

		private volatile boolean _active = true;

		HandlerRegistration(ChatEventHandler handler) {
			_handler = handler;
		}

		@Override
		public void dispose() {
			_active = false;
			if (_handlers.remove(this)) {
				observersChanged(_handler);
			}
		}

		@Override
		public boolean isActive() {
			return _active;
		}
	}
}
