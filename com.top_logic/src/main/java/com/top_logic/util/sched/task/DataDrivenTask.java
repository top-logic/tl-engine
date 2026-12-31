/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task;

import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * {@link Task} whose next date does not only depend on the clock and its last run, but on the data of
 * the application.
 *
 * <p>
 * The {@link Scheduler} treats such a {@link Task} differently in the following points:
 * </p>
 *
 * <ul>
 * <li>{@link SchedulingAlgorithm#NO_SCHEDULE} means that there is currently no date. The task keeps
 * waiting, since a change of the data can create one at any time.</li>
 * <li>The date is calculated by the task itself in a thread of its own, since this evaluates code of
 * the application that may take long. {@link #calcNextShed(long)} only returns the date calculated
 * last, and never blocks. The {@link Scheduler} {@link #requestSchedule() requests} the calculation
 * at its start and at each check of its plan. The task reports a new date with
 * {@link Scheduler#scheduleChanged(Task)}.</li>
 * <li>A date that has been missed is not skipped, e.g. while the {@link Scheduler} was suspended or
 * because another cluster node was running the task. Only the data decide whether it is still due.
 * </li>
 * </ul>
 */
public interface DataDrivenTask extends Task {

	/**
	 * Requests the calculation of the next date.
	 *
	 * <p>
	 * Returns at once. The calculation happens in another thread. Ignored during a run, as the date is
	 * calculated at the end of each run.
	 * </p>
	 */
	void requestSchedule();

	/**
	 * Whether something has happened since the last calculation of the {@link #getNextShed() next
	 * date} that makes it invalid, e.g. a run on another cluster node.
	 *
	 * <p>
	 * Called by the dispatch thread before the start, while the cluster lock is being acquired. Must
	 * not evaluate code of the application.
	 * </p>
	 */
	boolean isScheduleOutdated();

	/**
	 * Called instead of a run that is due, because the task is {@link Scheduler#isActive(Task)
	 * inactive}.
	 *
	 * <p>
	 * Must not evaluate code of the application.
	 * </p>
	 */
	void skipInactive();

	/**
	 * Called before an inactive task becomes active, but not if an active one is activated again.
	 *
	 * <p>
	 * Must not evaluate code of the application.
	 * </p>
	 */
	void beforeActivation();

}
