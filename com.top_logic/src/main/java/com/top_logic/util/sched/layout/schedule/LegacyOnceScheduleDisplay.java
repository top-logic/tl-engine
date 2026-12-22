/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.legacy.LegacyOnceSchedule;

/**
 * {@link ScheduleDisplay} for a {@link LegacyOnceSchedule}.
 */
public class LegacyOnceScheduleDisplay extends AbstractIntervalScheduleDisplay<LegacyOnceSchedule> {

	@Override
	protected void addFields(FormGroup group, LegacyOnceSchedule schedule) {
		addTimeField(group, schedule.getHour(), schedule.getMinute());
	}

}
