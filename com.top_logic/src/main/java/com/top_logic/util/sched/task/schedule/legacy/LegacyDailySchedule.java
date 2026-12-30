/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule.legacy;

import static com.top_logic.util.sched.task.schedule.legacy.LegacySchedulesCommon.*;

import java.util.Calendar;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.ConfigurationErrorProtocol;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.util.sched.task.TaskCommon;
import com.top_logic.util.sched.task.impl.TaskImpl;
import com.top_logic.util.sched.task.schedule.AbstractSchedulingAlgorithm;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * The old code of the <code>TaskImpl.calcDaily(Calendar)</code> method, before it was rewritten as
 * a {@link SchedulingAlgorithm}.
 * <p>
 * Extracted to this class, in case someone still needs it. Use this class only if switching to the
 * new code is too dangerous and the old code should be used because it is already in use for many
 * years and its behavior is well known. <br/>
 * <b>It is unclear what this code is intended to do exactly, and what it actually does. But it
 * probably has some bugs.</b><br/>
 * It allows to schedule a task daily periodically between the start and stop times.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
@Deprecated
public class LegacyDailySchedule extends AbstractSchedulingAlgorithm<LegacyDailySchedule.Config> {

	/** {@link TypedConfiguration} for the {@link LegacyDailySchedule}. */
	public interface Config extends AbstractSchedulingAlgorithm.Config<LegacyDailySchedule> {

		/**
		 * @see #getInterval()
		 */
		String INTERVAL_PROPERTY = "interval";

		/**
		 * @see #getHour()
		 */
		String HOUR_PROPERTY = "hour";

		/**
		 * @see #getMinute()
		 */
		String MINUTE_PROPERTY = "minute";

		/**
		 * @see #isPeriodically()
		 */
		String PERIODICALLY_PROPERTY = "periodically";

		/**
		 * @see #getStartHour()
		 */
		String START_HOUR_PROPERTY = "start-hour";

		/**
		 * @see #getStartMinute()
		 */
		String START_MINUTE_PROPERTY = "start-minute";

		/**
		 * @see #getStopHour()
		 */
		String STOP_HOUR_PROPERTY = "stop-hour";

		/**
		 * @see #getStopMinute()
		 */
		String STOP_MINUTE_PROPERTY = "stop-minute";

		/**
		 * whether this task should be run periodically
		 */
		@Name(PERIODICALLY_PROPERTY)
		boolean isPeriodically();

		/**
		 * Interval in milliseconds, to determine the next run period.
		 * 
		 * <br/>
		 * 
		 * Only needed if {@link #isPeriodically()} is <code>true</code>.
		 */
		@Name(INTERVAL_PROPERTY)
		@Format(MillisFormat.class)
		@LongDefault(3600)
		long getInterval();

		/**
		 * At what hour (0..23) shall the task run (or start)
		 * 
		 * <br/>
		 * 
		 * Only needed if {@link #isPeriodically()} is <code>true</code>.
		 * 
		 * @see #getHour()
		 */
		@Name(START_HOUR_PROPERTY)
		int getStartHour();

		/**
		 * At what minute (0..59) shall the task run (or start)
		 * 
		 * <br/>
		 * 
		 * Only needed if {@link #isPeriodically()} is <code>true</code>.
		 * 
		 * @see #getMinute()
		 */
		@Name(START_MINUTE_PROPERTY)
		int getStartMinute();

		/**
		 * At what hour (1..24) shall the task stop, 0 indicates no stop at all.
		 * 
		 * <br />
		 * 
		 * Only needed if {@link #isPeriodically()} is <code>true</code>.
		 */
		@Name(STOP_HOUR_PROPERTY)
		int getStopHour();

		/**
		 * At what minute (1..60) shall the task stop.
		 * 
		 * <br />
		 * 
		 * Only needed if {@link #isPeriodically()} is <code>true</code>.
		 */
		@Name(STOP_MINUTE_PROPERTY)
		int getStopMinute();

		/**
		 * At what hour (0..23) shall the task run (or start)
		 * 
		 * <br/>
		 * 
		 * Only needed if {@link #isPeriodically()} is <code>false</code>.
		 * 
		 * @see #getStartHour()
		 */
		@Name(HOUR_PROPERTY)
		int getHour();

		/**
		 * At what minute (0..59) shall the task run (or start)
		 * 
		 * <br/>
		 * 
		 * Only needed if {@link #isPeriodically()} is <code>false</code>.
		 * 
		 * @see #getStartMinute()
		 */
		@Name(MINUTE_PROPERTY)
		int getMinute();

	}

	// Fields are only 'protected' and not 'private', because thats how they were in TaskImpl.
	// This allows subclass of TaskImpl that use these fields to easily migrate by
	// subclassing the corresponding LegacyFooSchedule class and using these fields.

	/** Indicates the type of daily Schedule needed. */
	protected int daytype;

	/** Interval that Task should run PERIODICALLY (in milliseconds). */
	protected long interval;

	/** at what hour (1..24) shall the task stop, 0 indicates no stop at all */
	protected int stopHour;

	/** at what minute (1..60) shall the task run (or start) */
	protected int stopMinute;

	/** at what hour (0..23) shall the task run (or start) */
	protected int hour;

	/** at what minute (0..59) shall the task run (or start) */
	protected int minute;

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link LegacyDailySchedule}.
	 * 
	 * @param context
	 *        For instantiation of dependent configured objects.
	 * @param config
	 *        The configuration of this {@link LegacyDailySchedule}.
	 */
	@CalledByReflection
	public LegacyDailySchedule(InstantiationContext context, Config config) {
		super(context, config);
		daytype = DAILY;
		if (config.isPeriodically()) {
			daytype |= PERIODICALLY;
		}
		if (isPeriodically(daytype)) {
			hour = config.getStartHour();
			minute = config.getStartMinute();
			interval = config.getInterval();
			stopHour = config.getStopHour();
			stopMinute = config.getStopMinute();
		}
		else {
			hour = config.getHour();
			minute = config.getMinute();
		}
	}

	/**
	 * Needed by the legacy {@link TaskImpl} constructors.
	 * <p>
	 * Use {@link #LegacyDailySchedule(InstantiationContext, Config)} instead.
	 * </p>
	 */
	@Deprecated
	public LegacyDailySchedule(int daytype, int hour, int minute, long interval, int stopHour, int stopMinute) {
		super(createInstantiationContext(), createConfig());
		this.daytype = daytype;
		this.hour = hour;
		this.minute = minute;
		this.interval = interval;
		this.stopHour = stopHour;
		this.stopMinute = stopMinute;
	}

	private static InstantiationContext createInstantiationContext() {
		return new SimpleInstantiationContext(ConfigurationErrorProtocol.INSTANCE);
	}

	private static Config createConfig() {
		return TypedConfiguration.newConfigItem(Config.class);
	}

	@Override
	protected Maybe<Calendar> nextScheduleImpl(Calendar now, Maybe<Calendar> lastSchedule) {
		long nextShed;
        long     last = TaskCommon.lastScheduleAsLong(lastSchedule);
        Calendar calc;
		if (last == SchedulingAlgorithm.NO_SCHEDULE) { // assume we executed today
			calc = CalendarUtil.clone(now);
		} else {
			calc = CalendarUtil.createCalendar(last);
        }

		if (last == SchedulingAlgorithm.NO_SCHEDULE) { // never run, start executing today
			calcDailyStartTime(calc, hour, minute, stopHour, stopMinute);
        }
		else if (!calcStartTimeToday(calc, hour, minute)
			&& !calcNextTime(calc, daytype, interval, stopHour, stopMinute)) {
            calc.add(Calendar.DAY_OF_YEAR, 1);
			calcStartTime(calc, hour, minute);
        }
        nextShed = calc.getTimeInMillis();
		return Maybe.some(CalendarUtil.createCalendar(nextShed));
	}

	/** Kind of the days with the flag, whether to run repeatedly at a day. */
	public int getDaytype() {
		return daytype;
	}

	/** Pause between two runs in milliseconds. */
	public long getInterval() {
		return interval;
	}

	/** Hour of the time after which no run is started. */
	public int getStopHour() {
		return stopHour;
	}

	/** Minute of the time after which no run is started. */
	public int getStopMinute() {
		return stopMinute;
	}

	/** Hour of the (first) run. */
	public int getHour() {
		return hour;
	}

	/** Minute of the (first) run. */
	public int getMinute() {
		return minute;
	}

}
