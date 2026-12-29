/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * {@link ScheduleDisplay} for a {@link SchedulingAlgorithm} without properties.
 */
public class EmptyScheduleDisplay implements ScheduleDisplay<SchedulingAlgorithm> {

	/**
	 * Singleton {@link EmptyScheduleDisplay} instance.
	 */
	public static final EmptyScheduleDisplay INSTANCE = new EmptyScheduleDisplay();

	private EmptyScheduleDisplay() {
		// Singleton constructor.
	}

	@Override
	public void fillFormGroup(FormGroup group, SchedulingAlgorithm schedule) {
		// No properties.
	}

}
