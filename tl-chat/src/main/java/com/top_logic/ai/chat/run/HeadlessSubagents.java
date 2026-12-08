/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentJobStatus;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The background subagents of one {@link HeadlessChatRun}, also after {@link HeadlessChatRun#run}
 * has returned.
 *
 * <p>
 * Listens to the {@link SubagentJobRegistry} of the run from before its message is sent: hands the
 * store of every subagent that starts to the application's listener, and once the run has returned
 * makes a subagent that starts only then answerable by the account, because the run's window, which
 * did that before, has ended. After the return the caller's cancellation token stops the subagents
 * through {@link SubagentJobRegistry#cancelAll()}, as the stop button of a chat does; their open
 * requests then end as cancelled.
 * </p>
 *
 * <p>
 * All this ends when the run has returned and its last subagent has ended. The registry is held as
 * a reference, not borrowed from {@link SubagentRegistries}: a borrow would keep a registry nobody
 * reads from being stopped after {@link SubagentRegistries} gave it up as abandoned.
 * </p>
 */
final class HeadlessSubagents implements SubagentJobRegistry.Listener {

	private final SubagentJobRegistry _registry;

	private final Person _account;

	private final String _sessionId;

	private final InteractionListener _listener;

	/** Registers a subagent that starts after the return; nothing before. */
	private volatile SubagentJobRegistry.Listener _lateStarts = SubagentJobRegistry.Listener.NONE;

	private volatile boolean _returned;

	/** The registration at the caller's token, from the return on; <code>null</code> before. */
	private volatile CancelScope.Registration _stop;

	private final AtomicBoolean _ended = new AtomicBoolean();

	private HeadlessSubagents(SubagentJobRegistry registry, Person account, String sessionId,
			InteractionListener listener) {
		_registry = registry;
		_account = account;
		_sessionId = sessionId;
		_listener = listener;
	}

	/**
	 * Starts to watch the subagents of a run.
	 *
	 * @param registry
	 *        The registry the run spawns its subagents into.
	 * @param account
	 *        The account the run acts as, who answers its subagents.
	 * @param sessionId
	 *        The chat the run is recorded in.
	 * @param listener
	 *        The application's listener of the run's requests; <code>null</code> for none.
	 */
	static HeadlessSubagents watch(SubagentJobRegistry registry, Person account, String sessionId,
			InteractionListener listener) {
		HeadlessSubagents result = new HeadlessSubagents(registry, account, sessionId, listener);
		registry.addListener(result);
		return result;
	}

	@Override
	public void started(SubagentJob job) {
		if (_listener != null) {
			job.interactionStore().addListener(_listener);
		}
		_lateStarts.started(job);
	}

	@Override
	public void finished(SubagentJob job) {
		endIfIdle();
	}

	/**
	 * The run has returned, and the window it ran in is about to end.
	 *
	 * <p>
	 * To be called before that window ends, so that no subagent starts in between unregistered.
	 * </p>
	 *
	 * @param cancel
	 *        The caller's token, which stops the subagents from now on.
	 */
	void runReturned(CancellationToken cancel) {
		_lateStarts = PendingInteractionRegistry.subagentListener(_account, null, _sessionId);
		_returned = true;
		if (cancel != CancellationToken.UNCANCELLABLE) {
			CancelScope.Registration stop = cancel.onCancel(this::stopSubagents);
			_stop = stop;
			if (_ended.get()) {
				stop.close();
			}
		}
		endIfIdle();
	}

	private void stopSubagents() {
		int cancelled = _registry.cancelAll();
		if (cancelled > 0) {
			Logger.info("Stopped " + cancelled + " subagent(s) of a headless chat run of '" + _account.getName()
				+ "' after the run had returned.", HeadlessSubagents.class);
		}
		endIfIdle();
	}

	private void endIfIdle() {
		if (!_returned) {
			return;
		}
		if (!_registry.byStatus(SubagentJobStatus.QUEUED, SubagentJobStatus.RUNNING).isEmpty()) {
			return;
		}
		if (!_ended.compareAndSet(false, true)) {
			return;
		}
		_registry.removeListener(this);
		CancelScope.Registration stop = _stop;
		if (stop != null) {
			stop.close();
		}
	}
}
