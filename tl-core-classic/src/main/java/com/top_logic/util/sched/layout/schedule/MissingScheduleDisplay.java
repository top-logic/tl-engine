/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.basic.Logger;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.Resources;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * {@link ScheduleDisplay} for a {@link SchedulingAlgorithm} without a
 * {@link ScheduleDisplays.Config#getDisplays() configured display}, reports the missing configuration.
 */
class MissingScheduleDisplay extends AbstractScheduleDisplay<SchedulingAlgorithm> {

	/** The name of the field presenting the message about the missing configuration. */
	static final String NAME_FIELD_MISSING_DISPLAY = "missingDisplay";

	/**
	 * Singleton {@link MissingScheduleDisplay} instance.
	 */
	static final MissingScheduleDisplay INSTANCE = new MissingScheduleDisplay();

	private MissingScheduleDisplay() {
		// Singleton constructor.
	}

	@Override
	protected void addFields(FormGroup group, SchedulingAlgorithm schedule) {
		Logger.warn("No display configured in '" + ScheduleDisplays.Config.class.getName() + "' for the schedule '"
			+ schedule.getClass().getName() + "'.", MissingScheduleDisplay.class);

		FormField message = FormFactory.newStringField(NAME_FIELD_MISSING_DISPLAY,
			Resources.getInstance().getString(I18NConstants.MISSING_DISPLAY), FormFactory.IMMUTABLE);
		message.setLabel(I18NConstants.MISSING_DISPLAY_LABEL);
		group.addMember(message);
	}

}
