/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.DataDrivenSchedule;

/**
 * {@link ScheduleDisplay} for the {@link DataDrivenSchedule}.
 */
public class DataDrivenScheduleDisplay extends AbstractScheduleDisplay<DataDrivenSchedule> {

	@Override
	protected void addFields(FormGroup group, DataDrivenSchedule schedule) {
		// No properties.
	}

}
