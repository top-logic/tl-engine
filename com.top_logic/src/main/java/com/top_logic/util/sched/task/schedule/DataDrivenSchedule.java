/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule;

/**
 * {@link SchedulingAlgorithm} of a {@link com.top_logic.util.sched.task.DataDrivenTask} without
 * configured schedules: The algorithm creates no schedule, the dates of the data start the task.
 */
public final class DataDrivenSchedule extends NeverSchedule {

	/**
	 * Singleton {@link DataDrivenSchedule} instance.
	 */
	@SuppressWarnings("hiding")
	public static final DataDrivenSchedule INSTANCE = new DataDrivenSchedule();

	private DataDrivenSchedule() {
		// Singleton constructor.
	}

}
