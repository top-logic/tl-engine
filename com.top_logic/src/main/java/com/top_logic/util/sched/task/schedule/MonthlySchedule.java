/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule;

import java.util.Calendar;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.schedule.DailySchedule.TimeOfDayConfig;

/**
 * {@link SchedulingAlgorithm} for running a {@link Task} once a month.
 * 
 * <p>
 * Use the {@link SchedulingAlgorithmCombinator} if it should run at multiple days of the month.
 * </p>
 */
@InApp
public class MonthlySchedule<C extends MonthlySchedule.Config<?>>
		extends FixedDatePeriodicalSchedulingAlgorithm<MonthlySchedule.Config<?>> {

	/** {@link TypedConfiguration} of {@link MonthlySchedule}. */
	@TagName("monthly")
	@DisplayOrder({
		Config.PROPERTY_NAME_DAY_OF_MONTH,
		Config.PROPERTY_NAME_TIME_OF_DAY,
		Config.PROPERTY_NAME_PERIOD,
	})
	public interface Config<S extends MonthlySchedule<?>>
			extends FixedDatePeriodicalSchedulingAlgorithm.Config<S>, TimeOfDayConfig {

		/** Property name for {@link #getDayOfMonth()} */
		String PROPERTY_NAME_DAY_OF_MONTH = "day-of-month";

		/**
		 * The day of the month on which the task should be scheduled. If the day falls outside the
		 * range of the actual month, it is adjusted so that it falls within it.
		 */
		@Mandatory
		@Name(PROPERTY_NAME_DAY_OF_MONTH)
		int getDayOfMonth();

	}

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link MonthlySchedule}.
	 * 
	 * @param context
	 *        For instantiation of dependent configured objects.
	 * @param config
	 *        The configuration of this {@link MonthlySchedule}.
	 */
	@CalledByReflection
	public MonthlySchedule(InstantiationContext context, C config) {
		super(context, config);
	}

	@Override
	protected void setScheduleTime(Calendar result) {
		setCorrectDayOfMonth(result);
		applyTimeOfDay(getConfig().getTimeOfDay(), result);
	}

	private void setCorrectDayOfMonth(Calendar result) {
		int dayOfMonth = Math.max(
			Math.min(
				getConfig().getDayOfMonth(),
				result.getActualMaximum(Calendar.DAY_OF_MONTH)),
			result.getActualMinimum(Calendar.DAY_OF_MONTH));
		result.set(Calendar.DAY_OF_MONTH, dayOfMonth);
	}

	@Override
	protected void addPeriod(Calendar result, int period) {
		// Ensure that adding month does not roll calendar to large,e.g. 30.01. should not roll to
		// 02.03.
		result.set(Calendar.DAY_OF_MONTH, result.getGreatestMinimum(Calendar.DAY_OF_MONTH));
		result.add(Calendar.MONTH, period);
		setCorrectDayOfMonth(result);
		
	}

}
