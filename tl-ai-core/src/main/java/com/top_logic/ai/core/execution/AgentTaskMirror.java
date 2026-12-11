/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.ai.core.execution.AgentExecutionStore.TaskState;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.AgentTask;
import com.top_logic.ai.core.tools.task.TaskStore;

/**
 * Keeps a session's {@link AgentTask} rows saying what the run's {@link TaskStore} says.
 *
 * <p>
 * The store is the truth of the running turn - the agent's {@code createTask} / {@code updateTask}
 * tools write it, and its serialized form is what the chat streams to the browser. The store lives
 * in memory only; this mirror makes the same plan exist as model objects while the run is going on,
 * so a view can bind to it, any other part of the application can query it, and a chat loaded anew
 * {@link #restore(AgentSession) restores} its plan from them.
 * </p>
 *
 * <p>
 * Mirroring is best-effort and never disturbs the run: a persistence failure is logged and the
 * store keeps going. The mirror hands the store's state to
 * {@link AgentExecutionStore#syncTasks(AgentSession, List, int, com.top_logic.ai.core.execution.model.AgentExecution)}
 * as plain data, so all reading and writing of persistent objects happens on the store's writer
 * thread - the agent thread, whose view of the database is pinned to an older revision, never
 * dereferences a row.
 * </p>
 *
 * @see com.top_logic.ai.core.tools.task.TaskStore.Mirror
 */
public final class AgentTaskMirror implements TaskStore.Mirror, AutoCloseable {

	private final TaskStore _store;

	private final AgentSession _session;

	private final ExecutionHandle _handle;

	/**
	 * What the last successful sync wrote, so an unchanged store costs no database round trip.
	 * <code>null</code> until the first sync.
	 */
	private volatile List<TaskState> _written;

	/** The highest task ID the last successful sync wrote. */
	private volatile int _writtenLastId = -1;

	private AgentTaskMirror(TaskStore store, AgentSession session, ExecutionHandle handle) {
		_store = store;
		_session = session;
		_handle = handle;
	}

	/**
	 * Mirrors {@code store} into the tasks of {@code session} until the returned handle is closed.
	 *
	 * <p>
	 * A run without a recorded session, or one started while the {@link AgentExecutionStore} is
	 * inactive, is not mirrored; the returned handle is then an inert one that installs nothing.
	 * </p>
	 *
	 * @param store
	 *        The run's task store; must not be <code>null</code>.
	 * @param session
	 *        The session whose plan the store is; <code>null</code> disables mirroring.
	 * @param handle
	 *        The run's execution holder, used to attribute changed rows; may be <code>null</code>.
	 */
	public static AgentTaskMirror attach(TaskStore store, AgentSession session, ExecutionHandle handle) {
		if (session == null || !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return new AgentTaskMirror(null, null, null);
		}
		AgentTaskMirror mirror = new AgentTaskMirror(store, session, handle);
		store.setMirror(mirror);
		return mirror;
	}

	/**
	 * The plan of a session, as its {@link AgentTask} objects say: the tasks in plan order, with
	 * their dependencies, and an ID counter that hands out no ID a task of the session ever had.
	 *
	 * <p>
	 * Reads on the calling thread.
	 * </p>
	 *
	 * @param session
	 *        The session whose plan is restored; <code>null</code> yields an empty plan.
	 */
	public static TaskStore restore(AgentSession session) {
		if (session == null) {
			return new TaskStore();
		}
		List<TaskStore.AgentTask> tasks = new ArrayList<>();
		for (AgentTask row : AgentExecutionStore.getInstance().tasksOf(session)) {
			List<String> blockedBy = new ArrayList<>();
			for (AgentTask blocker : row.getBlockedBy()) {
				blockedBy.add(blocker.getTaskId());
			}
			tasks.add(new TaskStore.AgentTask(row.getTaskId(), row.getSubject(), row.getContent(),
				row.getActiveForm(), row.getStatus(), row.getOwner(), blockedBy));
		}
		Integer lastId = session.getLastTaskId();
		return TaskStore.restore(tasks, lastId == null ? 0 : lastId.intValue());
	}

	@Override
	public void tasksChanged(List<TaskStore.AgentTask> tasks, int lastId) {
		List<TaskState> wanted = statesOf(tasks);
		if (wanted.equals(_written) && lastId == _writtenLastId) {
			// The mutation did not change anything the model carries: nothing to write, and nothing
			// to wake a view for.
			return;
		}
		try {
			AgentExecutionStore.getInstance().syncTasks(_session, wanted, lastId,
				_handle == null ? null : _handle.get());
			_written = wanted;
			_writtenLastId = lastId;
		} catch (RuntimeException ex) {
			Logger.warn("Failed to mirror the agent's tasks into the model: " + ex.getMessage(), ex,
				AgentTaskMirror.class);
		}
	}

	/**
	 * The store's tasks as plain data, numbered from 1 in plan order.
	 *
	 * <p>
	 * The position is computed here rather than taken from the task id, so deleting a task
	 * renumbers the ones behind it and the plan reads 1..n at all times.
	 * </p>
	 */
	private static List<TaskState> statesOf(List<TaskStore.AgentTask> tasks) {
		List<TaskState> states = new ArrayList<>(tasks.size());
		int ordinal = 1;
		for (TaskStore.AgentTask task : tasks) {
			states.add(new TaskState(task.getId(), task.getSubject(), task.getDescription(),
				task.getActiveForm(), task.getStatus(), task.getOwner(), List.copyOf(task.getBlockedBy()),
				ordinal++));
		}
		return states;
	}

	@Override
	public void close() {
		if (_store != null) {
			_store.setMirror(null);
		}
	}
}
