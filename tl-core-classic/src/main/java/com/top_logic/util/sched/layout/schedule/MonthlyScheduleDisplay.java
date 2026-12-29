/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.MonthlySchedule;

/**
 * {@link ScheduleDisplay} for a {@link MonthlySchedule}.
 */
public class MonthlyScheduleDisplay extends PeriodicalScheduleDisplay<MonthlySchedule<?>> {

	/**
	 * The name of the field presenting {@link MonthlySchedule.Config#getDayOfMonth()}.
	 */
	public static final String NAME_FIELD_DAY_OF_MONTH = "MonthlyScheduleDayOfMonth";

	/**
	 * The name of the field presenting {@link MonthlySchedule.Config#getTimeOfDay()}.
	 */
	public static final String NAME_FIELD_TIME_OF_DAY = "MonthlyScheduleTimeOfDay";

	@Override
	protected void addFields(FormGroup group, MonthlySchedule<?> schedule) {
		group.addMember(
			transferPropertyLabel(MonthlySchedule.Config.class, MonthlySchedule.Config.PROPERTY_NAME_DAY_OF_MONTH,
				FormFactory.newIntField(NAME_FIELD_DAY_OF_MONTH, schedule.getConfig().getDayOfMonth(),
					FormFactory.IMMUTABLE)));
		group.addMember(
			transferPropertyLabel(MonthlySchedule.Config.class, MonthlySchedule.Config.PROPERTY_NAME_TIME_OF_DAY,
				FormFactory.newComplexField(NAME_FIELD_TIME_OF_DAY, timeOfDayFormat(), schedule.getConfig().getTimeOfDay(), FormFactory.IMMUTABLE)));

		addPeriodField(group, schedule);
	}

}
