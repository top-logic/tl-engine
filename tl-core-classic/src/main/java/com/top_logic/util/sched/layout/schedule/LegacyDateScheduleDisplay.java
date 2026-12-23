/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.legacy.LegacyDateSchedule;

/**
 * {@link ScheduleDisplay} for a {@link LegacyDateSchedule}.
 */
public class LegacyDateScheduleDisplay extends AbstractIntervalScheduleDisplay<LegacyDateSchedule> {

	/** The name of the field presenting the date of the run. */
	public static final String NAME_FIELD_DATE = NAME_FIELD_PREFIX + "Date";

	@Override
	protected void addFields(FormGroup group, LegacyDateSchedule schedule) {
		group.addMember(FormFactory.newDateField(NAME_FIELD_DATE, schedule.getDate(), FormFactory.IMMUTABLE));
		addTimeField(group, schedule.getHour(), schedule.getMinute());
	}

}
