/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule;

import java.util.Calendar;
import java.util.Date;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.time.TimeOfDayAsDateValueProvider;
import com.top_logic.util.sched.task.Task;

/**
 * {@link SchedulingAlgorithm} for running a {@link Task} once every day at a given time.
 * 
 * <p>
 * Use either {@link DailyPeriodicallySchedule} or {@link SchedulingAlgorithmCombinator} if the the
 * task should run multiple times per day.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
@InApp
public class DailySchedule<C extends DailySchedule.Config<?>>
		extends FixedDatePeriodicalSchedulingAlgorithm<DailySchedule.Config<?>> {

	/** {@link TypedConfiguration} of {@link DailySchedule}. */
	@TagName("daily")
	@DisplayOrder({
		Config.PROPERTY_NAME_TIME_OF_DAY,
		Config.PROPERTY_NAME_PERIOD,
	})
	public interface Config<S extends DailySchedule<?>>
			extends FixedDatePeriodicalSchedulingAlgorithm.Config<S>, TimeOfDayConfig {
		// sum interface
	}

	/**
	 * Configuration of a time in a day.
	 */
	@Abstract
	public interface TimeOfDayConfig extends ConfigurationItem {

		/** Property name for {@link #getTimeOfDay()} */
		String PROPERTY_NAME_TIME_OF_DAY = "time-of-day";

		/** The time of day when the {@link Task} should be scheduled. */
		@Mandatory
		@Format(TimeOfDayAsDateValueProvider.class)
		@Name(PROPERTY_NAME_TIME_OF_DAY)
		Date getTimeOfDay();

	}

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link DailySchedule}.
	 * 
	 * @param context
	 *        For instantiation of dependent configured objects.
	 * @param config
	 *        The configuration of this {@link DailySchedule}.
	 */
	@CalledByReflection
	public DailySchedule(InstantiationContext context, C config) {
		super(context, config);
	}

	@Override
	protected void setScheduleTime(Calendar result) {
		applyTimeOfDay(getConfig().getTimeOfDay(), result);
	}

	@Override
	protected void addPeriod(Calendar result, int period) {
		result.add(Calendar.DAY_OF_YEAR, period);
	}

}
