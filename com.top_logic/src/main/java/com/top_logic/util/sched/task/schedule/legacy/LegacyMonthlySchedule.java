/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule.legacy;

import static com.top_logic.util.sched.task.schedule.legacy.LegacySchedulesCommon.*;

import java.util.Calendar;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.ConfigurationErrorProtocol;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.IntArrayValueProvider;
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
 * The old code of the <code>TaskImpl.calcMonth(Calendar)</code> method, before it was rewritten as
 * a {@link SchedulingAlgorithm}.
 * <p>
 * Extracted to this class, in case someone still needs it. Use this class only if switching to the
 * new code is too dangerous and the old code should be used because it is already in use for many
 * years and its behavior is well known. <br/>
 * <b>It is unclear what this code is intended to do exactly, and what it actually does. But it
 * probably has some bugs.</b><br/>
 * It allows to schedule a task at certain days in a month and optionally periodically at those days
 * between the start and stop times.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
@Deprecated
public class LegacyMonthlySchedule extends AbstractSchedulingAlgorithm<LegacyMonthlySchedule.Config> {

	/** {@link TypedConfiguration} for the {@link LegacyMonthlySchedule}. */
	public interface Config extends AbstractSchedulingAlgorithm.Config<LegacyMonthlySchedule> {

		/**
		 * @see #getInterval()
		 */
		static final String INTERVAL_PROPERTY = "interval";

		/**
		 * @see #getHour()
		 */
		static final String HOUR_PROPERTY = "hour";

		/**
		 * @see #getMinute()
		 */
		static final String MINUTE_PROPERTY = "minute";

		/**
		 * @see #isPeriodically()
		 */
		static final String PERIODICALLY_PROPERTY = "periodically";

		/**
		 * @see #getDays()
		 */
		static final String DAYS_PROPERTY = "days";

		/**
		 * @see #getStartHour()
		 */
		static final String START_HOUR_PROPERTY = "start-hour";

		/**
		 * @see #getStartMinute()
		 */
		static final String START_MINUTE_PROPERTY = "start-minute";

		/**
		 * @see #getStopHour()
		 */
		static final String STOP_HOUR_PROPERTY = "stop-hour";

		/**
		 * @see #getStopMinute()
		 */
		static final String STOP_MINUTE_PROPERTY = "stop-minute";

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
		@LongDefault(3600L)
		long getInterval();

		/**
		 * The days on which the task must be run.
		 * <p>
		 * The days of the month start with 1.
		 * </p>
		 */
		@Format(IntArrayValueProvider.class)
		@Name(DAYS_PROPERTY)
		int[] getDays();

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

	/** A month without a certain day is always followed by one with 31 days. */
	private static final int MAX_DAYS_BETWEEN_RUNS = 62;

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

	/**
	 * Bit-mask indicating Day in Month for MONTHLY
	 * <p>
	 * Bit 0 is the first day of the month.
	 * </p>
	 */
	protected int daymask;

	/** at what hour (0..23) shall the task run (or start) */
	protected int hour;

	/** at what minute (0..59) shall the task run (or start) */
	protected int minute;

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link LegacyMonthlySchedule}.
	 * 
	 * @param context
	 *        For instantiation of dependent configured objects.
	 * @param config
	 *        The configuration of this {@link LegacyMonthlySchedule}.
	 */
	@CalledByReflection
	public LegacyMonthlySchedule(InstantiationContext context, Config config) {
		super(context, config);
		daytype = MONTHLY;
		daymask = calcDayMask(config.getDays());
		if (config.isPeriodically()) {
			daytype |= PERIODICALLY;
		}
		if (0 != (daytype & PERIODICALLY)) {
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

	/** Converts the given 1-based list of month-days to a 0-based bitset. */
	protected int calcDayMask(int[] days) {
		int result = 0;
		for (int dayBit : days) {
			result |= (1 << (dayBit - 1));
		}
		return result;
	}

	/**
	 * Needed by the legacy {@link TaskImpl} constructors.
	 * <p>
	 * Use {@link #LegacyMonthlySchedule(InstantiationContext, Config)} instead.
	 * </p>
	 */
	@Deprecated
	public LegacyMonthlySchedule(
			int daytype, int daymask, int hour, int minute, long interval, int stopHour, int stopMinute) {
		super(createInstantiationContext(), createConfig());
		this.daytype = daytype;
		this.daymask = daymask;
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
		long nextShed = SchedulingAlgorithm.NO_SCHEDULE;
        long     last = TaskCommon.lastScheduleAsLong(lastSchedule);
        Calendar calc;
		if (last == SchedulingAlgorithm.NO_SCHEDULE) { // assume we executed today
			calc = CalendarUtil.clone(now);
		} else {
			calc = CalendarUtil.createCalendar(last);
        }

		boolean hasNextToday = isScheduledDay(calc)
			&& (calcStartTimeToday(calc, hour, minute)
				|| (last != SchedulingAlgorithm.NO_SCHEDULE
					&& calcNextTime(calc, daytype, interval, stopHour, stopMinute)));
		if (!hasNextToday) {
            int i           = 0;

			for (; i < MAX_DAYS_BETWEEN_RUNS; i++) {
                calc.add(Calendar.DAY_OF_MONTH, 1);
				if (isScheduledDay(calc)) {
					calcStartTime(calc, hour, minute);
                    nextShed = calc.getTimeInMillis();
                    break;
                }
            }
            if (i >= MAX_DAYS_BETWEEN_RUNS) {
                Logger.error("calcMonth() invalid day mask "
					+ Integer.toHexString(daymask) + ".", this);
                nextShed = SchedulingAlgorithm.NO_SCHEDULE;
            }
        }
        else {
        	// Execute again is same day
        	nextShed = calc.getTimeInMillis();
        }
		return Maybe.some(CalendarUtil.createCalendar(nextShed));
	}

	/** Whether the task is to run at the day of the given time. */
	private boolean isScheduledDay(Calendar time) {
		int day = time.get(Calendar.DAY_OF_MONTH) - 1; // Days start at 1
		return 0 != ((1 << day) & daymask);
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

	/** Bit mask of the days to run at. */
	public int getDaymask() {
		return daymask;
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
