/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule;

import java.util.Calendar;
import java.util.Date;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.util.sched.task.Task;

/**
 * Base class for configurable {@link SchedulingAlgorithm}s.
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public abstract class AbstractSchedulingAlgorithm<C extends PolymorphicConfiguration<? extends SchedulingAlgorithm>>
		extends AbstractConfiguredInstance<C> implements SchedulingAlgorithm {

	/** The {@link TypedConfiguration} interface for the {@link AbstractSchedulingAlgorithm}. */
	public interface Config<S extends SchedulingAlgorithm> extends PolymorphicConfiguration<S> {
		// Pure marker.
	}

	/**
	 * Creates a {@link AbstractSchedulingAlgorithm} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AbstractSchedulingAlgorithm(InstantiationContext context, C config) {
		super(context, config);
	}

	@Override
	public long nextSchedule(long notBefore, long lastSchedule) {
		return Compatibility.unwrap(nextScheduleImpl(
			Compatibility.wrap(afterLastSchedule(notBefore, lastSchedule)), Compatibility.wrapOptional(lastSchedule)));
	}

	/**
	 * Util: The earliest time allowed as result of {@link #nextSchedule(long, long)}.
	 * 
	 * @return The given <code>notBefore</code>, but at least <code>lastSchedule + 1ms</code>.
	 */
	protected static long afterLastSchedule(long notBefore, long lastSchedule) {
		return lastSchedule == NO_SCHEDULE ? notBefore : Math.max(notBefore, lastSchedule + 1);
	}

	/**
	 * Calculates the next schedule.
	 * <p>
	 * <em>Always use the given 'now' as the only time source!</em> Some callers will pass a time
	 * which is not the real "now" to simulate large time spans passing by. This is for example done
	 * by tests. Using another time source would break such callers.
	 * </p>
	 * 
	 * @param now
	 *        The current time, but at least <code>lastSchedule + 1ms</code>. Never
	 *        <code>null</code>. A copy of the passed {@link Calendar} object. Is allowed to be
	 *        changed and returned.
	 * @param lastSchedule
	 *        The last time the {@link Task} was run. Never <code>null</code>. Never contains
	 *        <code>null</code>. A copy of the passed {@link Calendar} object. Is allowed to be
	 *        changed and returned.
	 * @return <em>If the result is not {@link Maybe#none()}, it always has to be a new
	 *         {@link Calendar} object. It is not allowed to store that returned object anywhere.
	 *         </em><br/>
	 *         Is not allowed to be <code>null</code>. Is not allowed to contain <code>null</code>.
	 * 
	 * @deprecated Implement {@link #nextSchedule(long, long)} directly.
	 */
	@Deprecated
	protected Maybe<Calendar> nextScheduleImpl(Calendar now, Maybe<Calendar> lastSchedule) {
		return Maybe.none();
	}

	/**
	 * Util: Apply the time of day (hour and minute) from the {@link Date} to the {@link Calendar}.
	 * 
	 * @see CalendarUtil#setTimeOfDay(Calendar, int, int) The handling of a time that does not exist
	 *      or exists twice, because the clocks are changed on that day.
	 */
	protected static void applyTimeOfDay(Date timeOfDay, Calendar calendar) {
		/* Clear these fields, as the time is expected to be exactly the given one. */
		calendar.set(Calendar.SECOND, 0);
		calendar.set(Calendar.MILLISECOND, 0);
		CalendarUtil.setTimeOfDay(calendar, timeOfDay.getHours(), timeOfDay.getMinutes());
	}

}
