/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule;

import java.util.List;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;

/**
 * Combines multiple {@link SchedulingAlgorithm}s.
 * 
 * <p>
 * The earliest result from all {@link SchedulingAlgorithm}s is used for the next schedule.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
@InApp
@Label("Combined schedule")
public class SchedulingAlgorithmCombinator implements SchedulingAlgorithm {

	/**
	 * Instantiates and combines the given {@link SchedulingAlgorithm} configurations.
	 */
	public static SchedulingAlgorithm combine(InstantiationContext context,
			List<? extends PolymorphicConfiguration<? extends SchedulingAlgorithm>> scheduleConfigs) {
		List<SchedulingAlgorithm> schedules = TypedConfiguration.getInstanceList(context, scheduleConfigs);
		return combine(schedules);
	}

	/**
	 * Combines the given {@link SchedulingAlgorithm}s.
	 */
	public static SchedulingAlgorithm combine(List<? extends SchedulingAlgorithm> schedules) {
		if (schedules.isEmpty()) {
			return NeverSchedule.INSTANCE;
		}
		if (schedules.size() == 1) {
			return schedules.get(0);
		}
		return new SchedulingAlgorithmCombinator(schedules);
	}

	private List<? extends SchedulingAlgorithm> _schedules;

	private SchedulingAlgorithmCombinator(List<? extends SchedulingAlgorithm> schedules) {
		_schedules = schedules;
	}

	@Override
	public long nextSchedule(long notBefore, long lastSchedule) {
		long result = NO_SCHEDULE;
		for (SchedulingAlgorithm child : getChildren()) {
			long next = child.nextSchedule(notBefore, lastSchedule);
			result = first(result, next);
		}
		return result;
	}

	/**
	 * Returns the first of the two times.
	 * <p>
	 * {@link Maybe#none()} is treated as last possible time.
	 * </p>
	 * 
	 * @param current
	 *        Is not allowed to be or contain <code>null</code>.
	 * @param next
	 *        Is not allowed to be or contain <code>null</code>.
	 * @return The parameter which is the first.
	 */
	protected final long first(long current, long next) {
		if (current == NO_SCHEDULE) {
			return next;
		}
		if (next == NO_SCHEDULE) {
			return current;
		}
		return Math.min(current, next);
	}

	/**
	 * Hook for subclasses that want to change the list of children programmatically.
	 * <p>
	 * The order of the children is not relevant.
	 * </p>
	 */
	public List<? extends SchedulingAlgorithm> getChildren() {
		return _schedules;
	}

}
