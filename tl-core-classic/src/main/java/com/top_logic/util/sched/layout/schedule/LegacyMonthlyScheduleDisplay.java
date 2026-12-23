/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.basic.util.NumberUtil;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.legacy.LegacyMonthlySchedule;

/**
 * {@link ScheduleDisplay} for a {@link LegacyMonthlySchedule}.
 */
public class LegacyMonthlyScheduleDisplay extends AbstractIntervalScheduleDisplay<LegacyMonthlySchedule> {

	@Override
	protected void addFields(FormGroup group, LegacyMonthlySchedule schedule) {
		addTextField(group, NAME_FIELD_DAYMASK, NumberUtil.getBitsSet(schedule.getDaymask()).toString());
		addIntervalFields(group, schedule.getDaytype(), schedule.getInterval(), schedule.getHour(), schedule.getMinute(),
			schedule.getStopHour(), schedule.getStopMinute());
	}

}
