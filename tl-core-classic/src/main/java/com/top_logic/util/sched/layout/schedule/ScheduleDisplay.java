/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * Display of a {@link SchedulingAlgorithm} in a form.
 * 
 * <p>
 * The display for the algorithms of a certain class is configured in
 * {@link ScheduleDisplays.Config#getDisplays()}.
 * </p>
 * 
 * @param <S>
 *        The type of displayed algorithms.
 * 
 * @see ScheduleDisplays#createUI(SchedulingAlgorithm, String)
 * @see AbstractScheduleDisplay
 */
public interface ScheduleDisplay<S extends SchedulingAlgorithm> {

	/**
	 * Fills the {@link FormGroup} displaying the given {@link SchedulingAlgorithm}.
	 * 
	 * @param group
	 *        The group to add fields to.
	 * @param schedule
	 *        The algorithm to display.
	 */
	void fillFormGroup(FormGroup group, S schedule);

}
