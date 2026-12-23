/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.util.sched.task.schedule.OnceSchedule;

/**
 * {@link ScheduleDisplay} for a {@link OnceSchedule}.
 */
public class OnceScheduleDisplay extends AbstractScheduleDisplay<OnceSchedule<?>> {

	/**
	 * The name of the field presenting {@link OnceSchedule.Config#getTime()}.
	 */
	public static final String NAME_FIELD_TIME = "time";

	@Override
	protected void addFields(FormGroup group, OnceSchedule<?> schedule) {
		group.addMember(
			transferPropertyLabel(OnceSchedule.Config.class, OnceSchedule.Config.TIME,
				FormFactory.newComplexField(NAME_FIELD_TIME, HTMLFormatter.getInstance().getDateTimeFormat(), schedule.getConfig().getTime().getTime(), FormFactory.IMMUTABLE)));
	}

}
