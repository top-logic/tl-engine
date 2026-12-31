/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

import com.top_logic.util.sched.Scheduler;

/**
 * Metrics of the {@link Scheduler}: number of running tasks.
 *
 * <p>
 * The {@link Scheduler} itself measures the runs of the tasks, see {@link Scheduler#TASK_RUNS_METRIC} and
 * {@link Scheduler#TASK_DELAY_METRIC}.
 * </p>
 */
public class TaskMetrics implements MeterBinder {

	/** Metric with the number of tasks currently running or starting on this cluster node. */
	public static final String RUNNING_TASKS = "tl.tasks.running";

	@Override
	public void bindTo(MeterRegistry registry) {
		Gauge.builder(RUNNING_TASKS, TaskMetrics::runningTasks)
			.description("Number of tasks currently running.")
			.register(registry);
	}

	private static double runningTasks() {
		return Scheduler.Module.INSTANCE.isActive() ? Scheduler.getSchedulerInstance().getNumRunningTasks()
			: Double.NaN;
	}

}
