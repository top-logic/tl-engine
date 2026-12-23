/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.Day;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.WeeklySchedule;

/**
 * {@link ScheduleDisplay} for a {@link WeeklySchedule}.
 */
public class WeeklyScheduleDisplay extends PeriodicalScheduleDisplay<WeeklySchedule<?>> {

	/**
	 * The name of the field presenting {@link WeeklySchedule.Config#getDayOfWeek()}.
	 */
	public static final String NAME_FIELD_DAY_OF_WEEK = "WeeklyScheduleDayOfWeek";

	/**
	 * The name of the field presenting {@link WeeklySchedule.Config#getTimeOfDay()}.
	 */
	public static final String NAME_FIELD_TIME_OF_DAY = "WeeklyScheduleTimeOfDay";

	@Override
	protected void addFields(FormGroup group, WeeklySchedule<?> schedule) {
		List<Day> options = Arrays.asList(Day.values());
		List<Day> value = Collections.singletonList(schedule.getConfig().getDayOfWeek());
		group.addMember(
			transferPropertyLabel(WeeklySchedule.Config.class, WeeklySchedule.Config.PROPERTY_NAME_DAY_OF_WEEK,
				FormFactory.newSelectField(NAME_FIELD_DAY_OF_WEEK, options, !FormFactory.MULTIPLE, value,
					FormFactory.IMMUTABLE)));
		group.addMember(
			transferPropertyLabel(WeeklySchedule.Config.class, WeeklySchedule.Config.PROPERTY_NAME_TIME_OF_DAY,
				FormFactory.newComplexField(NAME_FIELD_TIME_OF_DAY, timeOfDayFormat(), schedule.getConfig().getTimeOfDay(), FormFactory.IMMUTABLE)));

		addPeriodField(group, schedule);
	}

}
