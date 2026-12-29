/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.ReasoningEffort;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogReplay;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.tools.ToolRegistry;
import com.top_logic.ai.core.tools.task.TaskStore;

/**
 * What one chat holds in memory, once per process: its messages, the model's memory and the log
 * of its turns, the agent's plan and tool catalog, and its settings.
 *
 * <p>
 * Everything here belongs to the chat, not to the window that shows it. A run captures the state of
 * its own chat when it is sent and reads and writes only that, so a window that switches to another
 * chat while the run works hands the run nothing of the other chat (#844). A window that comes back
 * to a chat it still holds finds the chat as it left it.
 * </p>
 *
 * @see ConversationRuntime#chatState(com.top_logic.knowledge.wrap.person.Person)
 */
public class ChatState {

	private final String _sessionId;

	private final Person _owner;

	private final Chat _chat;

	private final ConversationMemory _memory;

	private final ConversationLog _log;

	private final TaskStore _taskStore;

	/**
	 * The tool catalog of the chat's last run (typically a {@code DynamicToolCatalog}), so that the
	 * tools a skill loaded survive between messages.
	 */
	private volatile ToolRegistry _toolRegistry;

	private volatile ApprovalMode _approvalMode = ApprovalMode.MANUAL;

	private final Set<String> _approvedTools = ConcurrentHashMap.newKeySet();

	private final Set<String> _loadedSkills = Collections.synchronizedSet(new LinkedHashSet<>());

	private volatile String _effort;

	private volatile TokenUsage _cumulativeUsage = TokenUsage.EMPTY;

	/**
	 * Creates a {@link ChatState}.
	 *
	 * @param sessionId
	 *        The chat's id; <code>null</code> for the state of a window that shows no chat.
	 * @param owner
	 *        The account the chat was opened for; <code>null</code> when there is no chat.
	 */
	ChatState(String sessionId, Person owner, Chat chat, ConversationMemory memory, ConversationLog log,
			TaskStore taskStore) {
		_sessionId = sessionId;
		_owner = owner;
		_chat = chat;
		_memory = memory;
		_log = log;
		_taskStore = taskStore;
	}

	/** The chat's id, or <code>null</code> for the state of a window that shows no chat. */
	public String sessionId() {
		return _sessionId;
	}

	/** The account the chat was opened for, or <code>null</code> when there is no chat. */
	public Person owner() {
		return _owner;
	}

	/** The chat's messages. */
	public Chat chat() {
		return _chat;
	}

	/** What the model remembers of the chat. */
	public ConversationMemory memory() {
		return _memory;
	}

	/** The chat's turns, as they are recorded. */
	public ConversationLog log() {
		return _log;
	}

	/**
	 * Removes the turn with the given index and everything after it, from the {@link #log() log} and
	 * from what the model remembers.
	 *
	 * <p>
	 * The skills loaded in a removed turn are no longer loaded: the model has lost their instructions
	 * with the turn, and a skill counted as loaded would not hand them out again. The
	 * {@link #toolRegistry() tool catalog} keeps the same account, so the next run builds it anew from
	 * the skills that stay.
	 * </p>
	 *
	 * @param fromTurn
	 *        Zero-based index of the first turn to remove.
	 * @return How many turns were removed.
	 */
	public int removeTurnsFrom(int fromTurn) {
		int removed = _log.removeFrom(fromTurn);
		if (_memory != null) {
			ConversationLogReplay.rebuildMemory(_log, _memory);
		}
		List<Turn> remaining = _log.turns();
		AgentEvent.ContextComposition composition =
			remaining.isEmpty() ? null : remaining.get(remaining.size() - 1).contextComposition();
		List<String> stillLoaded = composition == null ? List.of() : composition.loadedSkills();
		synchronized (_loadedSkills) {
			_loadedSkills.retainAll(stillLoaded);
		}
		_toolRegistry = null;
		return removed;
	}

	/** The agent's plan in this chat. */
	public TaskStore taskStore() {
		return _taskStore;
	}

	/** The tool catalog of the chat's last run, or <code>null</code> if none was kept. */
	public ToolRegistry toolRegistry() {
		return _toolRegistry;
	}

	/**
	 * @see #toolRegistry()
	 */
	public void setToolRegistry(ToolRegistry registry) {
		_toolRegistry = registry;
	}

	/** Whether the tools of a run in this chat need the user's approval. */
	public ApprovalMode approvalMode() {
		return _approvalMode;
	}

	/**
	 * @see #approvalMode()
	 */
	public void setApprovalMode(ApprovalMode mode) {
		_approvalMode = mode;
	}

	/** Adds a tool the user approved for the rest of this chat. */
	public void addApprovedTool(String toolName) {
		_approvedTools.add(toolName);
	}

	/** The tools the user approved for the rest of this chat. */
	public Set<String> approvedTools() {
		return Set.copyOf(_approvedTools);
	}

	/** Replaces the tools approved in this chat, e.g. with what the chat stores. */
	public void loadApprovedTools(Set<String> tools) {
		_approvedTools.clear();
		_approvedTools.addAll(tools);
	}

	/**
	 * The skills loaded in this chat, in the order they were loaded.
	 *
	 * <p>
	 * Ordered on purpose: this is what the next run restores its tool catalog from, and a catalog
	 * restored in another order sends the same tools as different bytes - a prompt cache thrown away
	 * for nothing (Gitea #346).
	 * </p>
	 */
	public Set<String> loadedSkills() {
		synchronized (_loadedSkills) {
			return Collections.unmodifiableSet(new LinkedHashSet<>(_loadedSkills));
		}
	}

	/** Adds a skill to the ones loaded in this chat. */
	public void addLoadedSkill(String skillId) {
		_loadedSkills.add(skillId);
	}

	/** Replaces the skills loaded in this chat. */
	public void loadLoadedSkills(Set<String> skills) {
		synchronized (_loadedSkills) {
			_loadedSkills.clear();
			_loadedSkills.addAll(skills);
		}
	}

	/**
	 * The {@link ReasoningEffort#getExternalName() name} of the reasoning effort last chosen in this
	 * chat, or {@code null} when none was.
	 */
	public String effort() {
		return _effort;
	}

	/**
	 * @see #effort()
	 *
	 * @param effort
	 *        The chosen effort. A value outside the {@link ReasoningEffort scale} counts as no choice,
	 *        because no turn runs with it.
	 */
	public void setEffort(String effort) {
		ReasoningEffort choice = ReasoningEffort.lookup(effort);
		_effort = choice == null ? null : choice.getExternalName();
	}

	/** What the runs of this chat have spent together. */
	public TokenUsage cumulativeUsage() {
		return _cumulativeUsage;
	}

	/** Adds what one run of this chat spent. */
	public synchronized void addTokenUsage(TokenUsage usage) {
		_cumulativeUsage = _cumulativeUsage.add(usage);
	}

	/** Replaces what the runs of this chat have spent, e.g. with what its recorded runs say. */
	public synchronized void setTokenUsage(TokenUsage usage) {
		_cumulativeUsage = usage;
	}
}
