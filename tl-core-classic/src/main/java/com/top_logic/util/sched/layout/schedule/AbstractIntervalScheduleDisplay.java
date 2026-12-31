/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import static com.top_logic.util.sched.task.schedule.legacy.LegacySchedulesCommon.*;

import com.top_logic.basic.time.TimeUtil;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * Base class for the display of a {@link SchedulingAlgorithm} that runs either once at a certain time
 * of its days, or repeatedly with a pause between the runs.
 * 
 * @param <S>
 *        The type of displayed algorithms.
 */
public abstract class AbstractIntervalScheduleDisplay<S extends SchedulingAlgorithm>
		extends AbstractScheduleDisplay<S> {

	/** Common name prefix of the fields. */
	public static final String NAME_FIELD_PREFIX = "legacySchedule";

	/** The name of the field presenting the days the algorithm runs at. */
	public static final String NAME_FIELD_DAYMASK = NAME_FIELD_PREFIX + "Daymask";

	/** The name of the field presenting whether the algorithm runs repeatedly at a day. */
	public static final String NAME_FIELD_PERIODICALLY = NAME_FIELD_PREFIX + "Periodically";

	/** The name of the field presenting the pause between two runs. */
	public static final String NAME_FIELD_INTERVAL = NAME_FIELD_PREFIX + "Interval";

	/** The name of the field presenting the (start) time. */
	public static final String NAME_FIELD_TIME = NAME_FIELD_PREFIX + "Time";

	/** The name of the field presenting the time after which the algorithm does not run. */
	public static final String NAME_FIELD_STOP_TIME = NAME_FIELD_PREFIX + "StopTime";

	/**
	 * Adds the field displaying the time of day.
	 */
	protected static void addTimeField(FormGroup group, int hour, int minute) {
		addTextField(group, NAME_FIELD_TIME, formatTime(hour, minute));
	}

	/**
	 * Adds the fields displaying the times of the runs at a day.
	 */
	protected static void addIntervalFields(FormGroup group, int daytype, long interval, int hour, int minute,
			int stopHour, int stopMinute) {
		boolean periodically = isPeriodically(daytype);
		group.addMember(FormFactory.newBooleanField(NAME_FIELD_PERIODICALLY, periodically, FormFactory.IMMUTABLE));
		addTextField(group, NAME_FIELD_INTERVAL,
			periodically ? TimeUtil.formatMillisAsTime(interval) : getFieldValueNoValue());
		addTimeField(group, hour, minute);
		addTextField(group, NAME_FIELD_STOP_TIME,
			periodically && hasStopTime(stopHour) ? formatTime(stopHour, stopMinute) : getFieldValueNoValue());
	}

	/**
	 * Adds a field displaying the given text.
	 */
	protected static void addTextField(FormGroup group, String name, String value) {
		group.addMember(FormFactory.newStringField(name, value, FormFactory.IMMUTABLE));
	}

}
