/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.basic.Logger;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.agent.AgentAccounts;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;

/**
 * The chat runs currently in flight, so that any window of the owning account can reach one - not
 * only the window that started it.
 *
 * <p>
 * A run hangs on the {@link ChatProcessor.AIProcessingState} of one browser window's
 * {@link TaskProgressTracker}. Without this register, the stop button of a second tab, or of the
 * page after a reload, silently did nothing, and the run went on spending the account's tokens until
 * it finished by itself (issue #465). {@link #findBySession(Person, String)} finds the run by the
 * chat the user is watching. The register also serves the approval mode switch
 * ({@link #chatsOf(Person, String)}) and the questions of the background subagents
 * ({@link #subagentStores(Person, String)}).
 * </p>
 *
 * <p>
 * An answer to what a run asks does not go through this register: it goes through the stored
 * request ({@link com.top_logic.ai.core.interaction.Interactions}), which reaches the run on every
 * node.
 * </p>
 *
 * <p>
 * The register is process-wide and keyed by the run's task id, and every entry names the
 * <em>account</em> of the run: the account the run belongs to, or the responsible person of an
 * agent account, which nobody signs in as. The lookups answer only for that account, so another
 * account naming the same chat is told exactly what it is told about one that does not exist -
 * nothing.
 * </p>
 *
 * <p>
 * Entries live for the duration of one run: {@link ChatProcessor} registers a run when it creates
 * its interaction store and drops it in the same {@code finally} that unbinds the store, so a
 * finished, failed or cancelled run leaves nothing behind. Nothing here keeps a window alive - the
 * run's own background task already holds its tracker while it is working.
 * </p>
 *
 * <p>
 * <b>Background subagents</b> are registered the same way, but for as long as each one works rather
 * than for the turn that started it: that turn ends while the subagent goes on, and a question or an
 * approval it raises afterwards waits in the {@link SubagentJob#interactionStore() job's own store}.
 * {@link #subagentListener} registers a job when its work starts, and drops it when it ends - with
 * {@link #forgetEndedOf} also when the window that registered it has stopped listening meanwhile.
 * {@link #subagentStores(Person, String)} lists the stores of the subagents working for a chat.
 * </p>
 *
 * <p>
 * Every open chat window asks {@link #findBySession} and {@link #subagentStores} on each flush of its
 * stream, many times a second, idle or not. Both registers are therefore also indexed by account, so
 * that such a question reads only the asking account's entries rather than those of every user of
 * the installation, and writes nothing.
 * </p>
 */
public final class PendingInteractionRegistry {

	/**
	 * One run that may be waiting for a human.
	 *
	 * @param taskId
	 *        The run's task id; the key this entry is registered under.
	 * @param responder
	 *        The account whose windows reach this run. Never <code>null</code>.
	 * @param tracker
	 *        The tracker of the window the run was started in.
	 * @param state
	 *        The run's processing state, holding its cancellation token and its chat.
	 */
	public record PendingRun(String taskId, Person responder, TaskProgressTracker tracker,
			AIProcessingState state) {
		// Plain data.
	}

	/**
	 * One background subagent that may be waiting for a human.
	 *
	 * @param job
	 *        The subagent's job, holding the store its questions and approvals wait in.
	 * @param responder
	 *        The account whose windows reach it. Never <code>null</code>.
	 * @param tracker
	 *        The tracker of the window whose run started it, which holds the chat of the run.
	 *        <code>null</code> once that window has ended: the subagent stays reachable from the
	 *        account's other windows, but no longer holds the window's state in memory.
	 * @param sessionId
	 *        The chat the run that started it belongs to; may be <code>null</code>.
	 */
	public record PendingSubagent(SubagentJob job, Person responder, TaskProgressTracker tracker,
			String sessionId) {
		// Plain data.
	}

	private static final Map<String, PendingRun> RUNS = new ConcurrentHashMap<>();

	/** The task ids in {@link #RUNS}, by {@link PendingRun#responder()}. */
	private static final Map<Person, Set<String>> RUNS_BY_RESPONDER = new ConcurrentHashMap<>();

	private static final Map<SubagentJob, PendingSubagent> SUBAGENTS = new ConcurrentHashMap<>();

	/** The jobs in {@link #SUBAGENTS}, by {@link PendingSubagent#responder()}. */
	private static final Map<Person, Set<SubagentJob>> SUBAGENTS_BY_RESPONDER = new ConcurrentHashMap<>();

	/**
	 * The subagent registries {@link #ENDED} listens to.
	 *
	 * <p>
	 * Weak, because a registry is forgotten once nobody listens to it and nothing works in it any
	 * more; this set must not keep it.
	 * </p>
	 */
	private static final Set<SubagentJobRegistry> FORGETTING =
		Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

	/**
	 * Drops a job when it ends.
	 *
	 * <p>
	 * Apart from the listener of the window that registered the job, because that one is removed
	 * when the window stops listening to the registry - it holds the window - while the job works on.
	 * A job's end is told only to who listens at that moment, so without this listener, which holds
	 * nothing and therefore may stay, an ended job would remain registered.
	 * </p>
	 */
	private static final SubagentJobRegistry.Listener ENDED = new SubagentJobRegistry.Listener() {
		@Override
		public void finished(SubagentJob job) {
			removeSubagent(job);
		}
	};

	private PendingInteractionRegistry() {
		// Static registry.
	}

	/**
	 * Announces a run that its responder may stop from any of its windows.
	 *
	 * <p>
	 * The responder is the account the run acts as, or the responsible person of an agent account
	 * ({@link AgentAccounts#responderOf(Person)}): nobody signs in as an agent account.
	 * </p>
	 *
	 * <p>
	 * A no-op when the account is unknown: a run nobody is named as the owner of must not become
	 * stoppable by everybody. Such a run keeps the behaviour it had before this
	 * register existed - only the window it runs in reaches it.
	 * </p>
	 *
	 * @param taskId
	 *        The run's task id; must not be <code>null</code>.
	 * @param account
	 *        The account the run acts as; may be <code>null</code>.
	 * @param tracker
	 *        The tracker of the window the run was started in.
	 * @param state
	 *        The run's processing state.
	 */
	public static void register(String taskId, Person account, TaskProgressTracker tracker,
			AIProcessingState state) {
		Person responder = AgentAccounts.responderOf(account);
		if (taskId == null || responder == null || tracker == null || state == null) {
			if (taskId != null && responder == null) {
				Logger.info("Run " + taskId + " has no responder; only the window that started it reaches it.",
					PendingInteractionRegistry.class);
			}
			return;
		}
		PendingRun before = RUNS.put(taskId, new PendingRun(taskId, responder, tracker, state));
		if (before != null && !before.responder().equals(responder)) {
			removeFromIndex(RUNS_BY_RESPONDER, before.responder(), taskId);
		}
		addToIndex(RUNS_BY_RESPONDER, responder, taskId);
	}

	/**
	 * Drops the run registered under the given task id; a no-op if there is none.
	 *
	 * @param taskId
	 *        The task id passed to {@link #register}; may be <code>null</code>.
	 */
	public static void unregister(String taskId) {
		if (taskId != null) {
			PendingRun run = RUNS.remove(taskId);
			if (run != null) {
				removeFromIndex(RUNS_BY_RESPONDER, run.responder(), taskId);
			}
		}
	}

	/**
	 * Makes sure that a job of the given registry is dropped from this register when it ends, whoever
	 * listens to the registry by then.
	 *
	 * <p>
	 * To be called before a {@link #subagentListener} is added to the registry, so that no job is
	 * registered whose end nothing here hears. Idempotent.
	 * </p>
	 *
	 * @param registry
	 *        The registry whose jobs a {@link #subagentListener} is about to register.
	 */
	public static void forgetEndedOf(SubagentJobRegistry registry) {
		if (FORGETTING.add(registry)) {
			registry.addListener(ENDED);
		}
	}

	/**
	 * Registers each job of a chat's subagent registry while it works, so that what it asks can be
	 * shown to the responder of the account after the turn that started it has ended.
	 *
	 * <p>
	 * A listener that does nothing when the account is unknown, for the reason {@link #register}
	 * gives.
	 * </p>
	 *
	 * @param account
	 *        The account the subagents work for; may be <code>null</code>. Its responder answers, see
	 *        {@link #register}.
	 * @param tracker
	 *        The window whose run starts them.
	 * @param sessionId
	 *        The chat the run belongs to.
	 */
	public static SubagentJobRegistry.Listener subagentListener(Person account,
			TaskProgressTracker tracker, String sessionId) {
		Person responder = AgentAccounts.responderOf(account);
		if (responder == null || tracker == null) {
			return SubagentJobRegistry.Listener.NONE;
		}
		return new SubagentJobRegistry.Listener() {
			@Override
			public void started(SubagentJob job) {
				SUBAGENTS.put(job, new PendingSubagent(job, responder, tracker, sessionId));
				addToIndex(SUBAGENTS_BY_RESPONDER, responder, job);
			}

			@Override
			public void finished(SubagentJob job) {
				removeSubagent(job);
			}
		};
	}

	/**
	 * The given window has ended: the subagents its runs started stay answerable from the account's
	 * other windows, but no longer refer to it.
	 */
	public static void windowClosed(TaskProgressTracker tracker) {
		SUBAGENTS.replaceAll((job, subagent) -> subagent.tracker() == tracker
			? new PendingSubagent(job, subagent.responder(), null, subagent.sessionId())
			: subagent);
	}

	/**
	 * The stores of the subagents working for the given chat of this account, whichever window
	 * started them.
	 *
	 * @param owner
	 *        The account; may be <code>null</code>, which finds nothing.
	 * @param sessionId
	 *        The chat; may be <code>null</code>, which finds nothing.
	 */
	public static List<UserInteractionStore> subagentStores(Person owner, String sessionId) {
		if (owner == null || sessionId == null) {
			return List.of();
		}
		List<UserInteractionStore> stores = null;
		for (PendingSubagent subagent : subagentsOf(owner)) {
			if (sessionId.equals(subagent.sessionId())) {
				if (stores == null) {
					stores = new ArrayList<>();
				}
				stores.add(subagent.job().interactionStore());
			}
		}
		return stores == null ? List.of() : stores;
	}

	/**
	 * The copies of the given chat that this account's runs and subagents decide by, whichever
	 * window started them.
	 *
	 * <p>
	 * What the auto-approve switch ({@code ChatControl#CMD_SET_APPROVAL_MODE}) brings in line besides the copies the windows hold: a run
	 * reads the switch of its own chat at every approval (#943), and the run may have been started
	 * in a window other than the one the switch is changed in.
	 * </p>
	 *
	 * @param owner
	 *        The account; may be <code>null</code>, which finds nothing.
	 * @param sessionId
	 *        The chat; may be <code>null</code>, which finds nothing.
	 */
	public static Set<ChatState> chatsOf(Person owner, String sessionId) {
		if (owner == null || sessionId == null) {
			return Set.of();
		}
		Set<ChatState> chats = Collections.newSetFromMap(new IdentityHashMap<>());
		for (PendingRun run : runsOf(owner)) {
			ChatState chat = run.state().getChatState();
			if (chat != null && sessionId.equals(run.state().getSessionId())) {
				chats.add(chat);
			}
		}
		for (PendingSubagent subagent : subagentsOf(owner)) {
			TaskProgressTracker window = subagent.tracker();
			if (window != null && sessionId.equals(subagent.sessionId())) {
				ChatState chat = window.getSessionManager().getChatState(sessionId);
				if (chat != null) {
					chats.add(chat);
				}
			}
		}
		return chats;
	}

	/**
	 * The run this account has in the given chat, whichever window started it.
	 *
	 * <p>
	 * What the stop button ({@code ChatControl#CMD_CANCEL}) stops. The chat is what the user is looking at when they press
	 * stop, and it is the account's own chat by the time this is asked - the window it runs in is
	 * not something the user can be expected to have kept.
	 * </p>
	 *
	 * <p>
	 * A chat runs one run at a time, so the first match is the answer; a state that has stopped
	 * processing but is not yet unregistered is taken only when nothing live matches, so a dying run
	 * cannot shadow the live one the user means.
	 * </p>
	 *
	 * @param owner
	 *        The account that wants to stop the run; may be <code>null</code>, which finds nothing.
	 * @param sessionId
	 *        The id of the chat the run belongs to; may be <code>null</code>, which finds nothing.
	 * @return The run of that chat, or <code>null</code> when this account has none there -
	 *         including when the chat is somebody else's.
	 */
	public static PendingRun findBySession(Person owner, String sessionId) {
		if (owner == null || sessionId == null) {
			return null;
		}
		return runOf(runsOf(owner), sessionId);
	}

	/**
	 * The run of the given chat, whichever account it belongs to.
	 *
	 * <p>
	 * What a window shows of a run that is still being worked on - whether the chat is busy, the
	 * open turn - when the run was started by another account: a reader of the chat, who may see the
	 * run but neither answer nor stop it. The caller makes sure the acting account may read the
	 * chat; what may only be done by the run's account is found with
	 * {@link #findBySession(Person, String)}.
	 * </p>
	 *
	 * @param sessionId
	 *        The id of the chat the run belongs to; may be <code>null</code>, which finds nothing.
	 * @return The run of that chat, or <code>null</code> when it has none.
	 */
	public static PendingRun findRunOf(String sessionId) {
		if (sessionId == null) {
			return null;
		}
		return runOf(RUNS.values(), sessionId);
	}

	/**
	 * The run of the given chat among the given runs: a live one before one that has stopped
	 * processing but is not yet unregistered.
	 */
	private static PendingRun runOf(Collection<PendingRun> runs, String sessionId) {
		PendingRun ending = null;
		for (PendingRun run : runs) {
			if (!sessionId.equals(run.state().getSessionId())) {
				continue;
			}
			if (run.state().isProcessing()) {
				return run;
			}
			if (ending == null) {
				ending = run;
			}
		}
		return ending;
	}

	/** The runs registered for the given account. */
	private static List<PendingRun> runsOf(Person responder) {
		Set<String> taskIds = RUNS_BY_RESPONDER.get(responder);
		if (taskIds == null) {
			return List.of();
		}
		List<PendingRun> runs = new ArrayList<>(taskIds.size());
		for (String taskId : taskIds) {
			PendingRun run = RUNS.get(taskId);
			if (run != null && responder.equals(run.responder())) {
				runs.add(run);
			}
		}
		return runs;
	}

	/**
	 * The subagents registered for the given account that have not ended.
	 *
	 * <p>
	 * One that has ended is left out even before its end is heard: its status turns terminal just
	 * before its listeners are told.
	 * </p>
	 */
	private static List<PendingSubagent> subagentsOf(Person responder) {
		Set<SubagentJob> jobs = SUBAGENTS_BY_RESPONDER.get(responder);
		if (jobs == null) {
			return List.of();
		}
		List<PendingSubagent> subagents = new ArrayList<>(jobs.size());
		for (SubagentJob job : jobs) {
			PendingSubagent subagent = SUBAGENTS.get(job);
			if (subagent != null && !job.status().isTerminal()) {
				subagents.add(subagent);
			}
		}
		return subagents;
	}

	private static void removeSubagent(SubagentJob job) {
		PendingSubagent subagent = SUBAGENTS.remove(job);
		if (subagent != null) {
			removeFromIndex(SUBAGENTS_BY_RESPONDER, subagent.responder(), job);
		}
	}

	/**
	 * Adds the key under the given account, atomically with {@link #removeFromIndex} dropping an
	 * emptied set, so that a concurrent removal cannot swallow the addition.
	 */
	private static <K> void addToIndex(Map<Person, Set<K>> index, Person responder, K key) {
		index.compute(responder, (account, keys) -> {
			Set<K> result = keys == null ? ConcurrentHashMap.newKeySet() : keys;
			result.add(key);
			return result;
		});
	}

	private static <K> void removeFromIndex(Map<Person, Set<K>> index, Person responder, K key) {
		index.computeIfPresent(responder, (account, keys) -> {
			keys.remove(key);
			return keys.isEmpty() ? null : keys;
		});
	}

	/** How many subagents are currently registered. For tests and diagnostics. */
	public static int subagentCount() {
		return SUBAGENTS.size();
	}

	/** How many runs are currently registered. For tests and diagnostics. */
	public static int size() {
		return RUNS.size();
	}
}
