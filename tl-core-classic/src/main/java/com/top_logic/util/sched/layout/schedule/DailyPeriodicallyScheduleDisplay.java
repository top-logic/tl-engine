/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.basic.time.TimeUtil;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.DailyPeriodicallySchedule;

/**
 * {@link ScheduleDisplay} for a {@link DailyPeriodicallySchedule}.
 */
public class DailyPeriodicallyScheduleDisplay extends AbstractScheduleDisplay<DailyPeriodicallySchedule<?>> {

	/**
	 * The name of the field presenting {@link DailyPeriodicallySchedule.Config#getStartTime()}.
	 */
	public static final String NAME_FIELD_START_TIME = "DailyPeriodicallyScheduleStartTime";

	/**
	 * The name of the field presenting {@link DailyPeriodicallySchedule.Config#getStopTime()}.
	 */
	public static final String NAME_FIELD_STOP_TIME = "DailyPeriodicallyScheduleStopTime";

	/**
	 * The name of the field presenting {@link DailyPeriodicallySchedule.Config#getInterval()}.
	 */
	public static final String NAME_FIELD_INTERVAL = "DailyPeriodicallyScheduleInterval";

	@Override
	protected void addFields(FormGroup group, DailyPeriodicallySchedule<?> schedule) {
		group.addMember(
			transferPropertyLabel(DailyPeriodicallySchedule.Config.class, DailyPeriodicallySchedule.Config.PROPERTY_NAME_START_TIME,
				FormFactory.newComplexField(NAME_FIELD_START_TIME, timeOfDayFormat(), schedule.getStartTime(), FormFactory.IMMUTABLE)));
		group.addMember(
			transferPropertyLabel(DailyPeriodicallySchedule.Config.class, DailyPeriodicallySchedule.Config.PROPERTY_NAME_STOP_TIME,
				FormFactory.newComplexField(NAME_FIELD_STOP_TIME, timeOfDayFormat(), schedule.getStopTime(), FormFactory.IMMUTABLE)));
		group.addMember(
			transferPropertyLabel(DailyPeriodicallySchedule.Config.class, DailyPeriodicallySchedule.Config.PROPERTY_NAME_INTERVAL,
				FormFactory.newStringField(NAME_FIELD_INTERVAL,
					TimeUtil.formatMillisAsTime(schedule.getConfig().getInterval()), FormFactory.IMMUTABLE)));
	}

}
