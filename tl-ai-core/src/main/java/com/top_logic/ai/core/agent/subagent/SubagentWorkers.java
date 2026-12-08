/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.subagent;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContextManager;

/**
 * Ends the subagents that agents start in the background before the services they use stop.
 *
 * <p>
 * Background subagents are started only between {@link #start()} and {@link #stop()}. The
 * {@link com.top_logic.ai.core.execution.AgentExecutionStore} calls both: it starts the workers
 * when it has started, and stops them before it stops its own writer. Stopping cancels every
 * subagent and waits a few seconds for the running ones to end.
 * </p>
 *
 * @implNote A background subagent works on a thread of its {@link SubagentJobRegistry}, and the
 *           registries are kept for the process in {@link SubagentRegistries}, not by a service:
 *           saving the agent runtime's configuration must not stop work in progress. Their threads
 *           still need the services a run uses - at the least the {@link ThreadContextManager} every
 *           run is executed in, and the store that records the run - so they must end before those
 *           services stop. A registry {@link #track(SubagentJobRegistry) reports here} when it is
 *           given a job. {@link #stop()} {@link SubagentJobRegistry#shutdown() shuts down} every
 *           registry it was told about - running jobs are cancelled through their tokens, queued
 *           ones end cancelled without running - and waits at most {@link #STOP_TIMEOUT} for the
 *           running ones to end. Then it forgets all registries of {@link SubagentRegistries}, so
 *           that a restart starts with fresh ones.
 */
public final class SubagentWorkers {

	/** How long {@link #stop()} waits, in total, for running subagents to end. */
	public static final Duration STOP_TIMEOUT = Duration.ofSeconds(10);

	private enum State {
		/** Not started, or stopped: no subagent is started. */
		IDLE,

		/** Subagents are started and their registries are tracked. */
		RUNNING,

		/** {@link #stop()} is at work: a registry that reports now is shut down at once. */
		STOPPING
	}

	private static final Set<SubagentJobRegistry> REGISTRIES = Collections.newSetFromMap(new WeakHashMap<>());

	/** Guarded by {@link #REGISTRIES}. */
	private static State _state = State.IDLE;

	private SubagentWorkers() {
		// Static methods only.
	}

	/**
	 * Allows background subagents to be started.
	 */
	public static void start() {
		synchronized (REGISTRIES) {
			_state = State.RUNNING;
		}
	}

	/**
	 * Whether background subagents are started right now.
	 */
	public static boolean isRunning() {
		synchronized (REGISTRIES) {
			return _state == State.RUNNING;
		}
	}

	/**
	 * Cancels every background subagent, waits at most {@link #STOP_TIMEOUT} for the running ones
	 * to end, and forgets all registries. No subagent is started until the next {@link #start()}.
	 */
	public static void stop() {
		List<SubagentJobRegistry> registries;
		synchronized (REGISTRIES) {
			if (_state != State.RUNNING) {
				return;
			}
			_state = State.STOPPING;
			registries = new ArrayList<>(REGISTRIES);
			REGISTRIES.clear();
		}
		try {
			int stillRunning = shutdown(registries, STOP_TIMEOUT.toMillis());
			if (stillRunning > 0) {
				Logger.warn(stillRunning + " subagent(s) still running " + STOP_TIMEOUT.toSeconds()
					+ " seconds after they were cancelled; the services they use stop nevertheless.",
					SubagentWorkers.class);
			}
			SubagentRegistries.clear();
		} finally {
			synchronized (REGISTRIES) {
				_state = State.IDLE;
			}
		}
	}

	/**
	 * Takes note of a registry that was given a job, so that {@link #stop()} ends its jobs.
	 */
	static void track(SubagentJobRegistry registry) {
		synchronized (REGISTRIES) {
			if (_state == State.RUNNING) {
				REGISTRIES.add(registry);
				return;
			}
			if (_state == State.IDLE) {
				return;
			}
		}
		registry.shutdown();
	}

	/**
	 * Shuts down the given registries and waits for their running jobs to end.
	 *
	 * @param registries
	 *        The registries to shut down.
	 * @param timeoutMillis
	 *        How long to wait, in total, for the running jobs to end.
	 * @return How many jobs were still running when the wait ended.
	 */
	static int shutdown(Collection<SubagentJobRegistry> registries, long timeoutMillis) {
		for (SubagentJobRegistry registry : registries) {
			registry.shutdown();
		}
		long deadline = System.currentTimeMillis() + timeoutMillis;
		int stillRunning = 0;
		for (SubagentJobRegistry registry : registries) {
			if (!registry.awaitTermination(Math.max(0, deadline - System.currentTimeMillis()))) {
				stillRunning += Math.max(1, registry.startedCount());
			}
		}
		return stillRunning;
	}
}
