/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.FixedDatePeriodicalSchedulingAlgorithm;

/**
 * Base class for the display of a {@link FixedDatePeriodicalSchedulingAlgorithm}.
 * 
 * @param <S>
 *        The type of displayed algorithms.
 */
public abstract class PeriodicalScheduleDisplay<S extends FixedDatePeriodicalSchedulingAlgorithm<?>>
		extends AbstractScheduleDisplay<S> {

	/**
	 * The name of the field presenting {@link FixedDatePeriodicalSchedulingAlgorithm.Config#getPeriod()}.
	 */
	public static final String NAME_FIELD_PERIOD = "FixedDatePeriodicalSchedulingAlgorithmPeriod";

	/**
	 * Adds a field displaying the configured
	 * {@link com.top_logic.util.sched.task.schedule.FixedDatePeriodicalSchedulingAlgorithm.Config#getPeriod()}.
	 */
	protected void addPeriodField(FormGroup group, S schedule) {
		group.addMember(
			transferPropertyLabel(FixedDatePeriodicalSchedulingAlgorithm.Config.class,
				FixedDatePeriodicalSchedulingAlgorithm.Config.PROPERTY_NAME_PERIOD,
				FormFactory.newIntField(NAME_FIELD_PERIOD, schedule.getConfig().getPeriod(),
					FormFactory.IMMUTABLE)));
	}

}
