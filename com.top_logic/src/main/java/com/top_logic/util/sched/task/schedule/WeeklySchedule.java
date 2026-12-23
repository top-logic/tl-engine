/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule;

import java.util.Calendar;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Day;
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
 * {@link SchedulingAlgorithm} for running a {@link Task} once a week.
 * 
 * <p>
 * Use the {@link SchedulingAlgorithmCombinator} if it should run at multiple days of the week.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
@InApp
public class WeeklySchedule<C extends WeeklySchedule.Config<?>>
		extends FixedDatePeriodicalSchedulingAlgorithm<WeeklySchedule.Config<?>> {

	/** {@link TypedConfiguration} of {@link WeeklySchedule}. */
	@TagName("weekly")
	@DisplayOrder({
		Config.PROPERTY_NAME_DAY_OF_WEEK,
		Config.PROPERTY_NAME_TIME_OF_DAY,
		Config.PROPERTY_NAME_PERIOD,
	})
	public interface Config<S extends WeeklySchedule<?>>
			extends FixedDatePeriodicalSchedulingAlgorithm.Config<S>, TimeOfDayConfig {

		/** Property name for {@link #getDayOfWeek()} */
		String PROPERTY_NAME_DAY_OF_WEEK = "day-of-week";

		/** The {@link Day Day of week} at which the {@link Task} should be scheduled. */
		@Mandatory
		@Name(PROPERTY_NAME_DAY_OF_WEEK)
		Day getDayOfWeek();

	}

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link WeeklySchedule}.
	 * 
	 * @param context
	 *        For instantiation of dependent configured objects.
	 * @param config
	 *        The configuration of this {@link WeeklySchedule}.
	 */
	@CalledByReflection
	public WeeklySchedule(InstantiationContext context, C config) {
		super(context, config);
	}

	@Override
	protected void setScheduleTime(Calendar result) {
		Config<?> config = getConfig();
		config.getDayOfWeek().applyTo(result);
		applyTimeOfDay(config.getTimeOfDay(), result);
	}

	@Override
	protected void addPeriod(Calendar result, int period) {
		result.add(Calendar.WEEK_OF_YEAR, period);
	}

}
