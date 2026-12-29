/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.DailySchedule;

/**
 * {@link ScheduleDisplay} for a {@link DailySchedule}.
 */
public class DailyScheduleDisplay extends PeriodicalScheduleDisplay<DailySchedule<?>> {

	/**
	 * The name of the field presenting {@link DailySchedule.Config#getTimeOfDay()}.
	 */
	public static final String NAME_FIELD_TIME_OF_DAY = "DailyScheduleTimeOfDay";

	@Override
	protected void addFields(FormGroup group, DailySchedule<?> schedule) {
		group.addMember(
			transferPropertyLabel(DailySchedule.Config.class, DailySchedule.Config.PROPERTY_NAME_TIME_OF_DAY,
				FormFactory.newComplexField(NAME_FIELD_TIME_OF_DAY, timeOfDayFormat(), schedule.getConfig().getTimeOfDay(), FormFactory.IMMUTABLE)));

		addPeriodField(group, schedule);
	}

}
