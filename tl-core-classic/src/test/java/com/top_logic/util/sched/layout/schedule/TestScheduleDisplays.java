/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;

import com.top_logic.basic.Day;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.Resources;
import com.top_logic.util.sched.task.schedule.AlwaysSchedule;
import com.top_logic.util.sched.task.schedule.DailyPeriodicallySchedule;
import com.top_logic.util.sched.task.schedule.DailySchedule;
import com.top_logic.util.sched.task.schedule.DataDrivenSchedule;
import com.top_logic.util.sched.task.schedule.MonthlySchedule;
import com.top_logic.util.sched.task.schedule.NeverSchedule;
import com.top_logic.util.sched.task.schedule.OnStartup;
import com.top_logic.util.sched.task.schedule.OnceSchedule;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithmCombinator;
import com.top_logic.util.sched.task.schedule.WeeklySchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyDailySchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyDateSchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyMonthlySchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyOnceSchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacySchedulesCommon;
import com.top_logic.util.sched.task.schedule.legacy.LegacyWeeklySchedule;

/**
 * Test for {@link ScheduleDisplays} and the configured {@link ScheduleDisplay}s.
 */
@SuppressWarnings("javadoc")
public class TestScheduleDisplays extends TestCase {

	private static final int DAILY = LegacySchedulesCommon.DAILY;

	private static final int PERIODICALLY = LegacySchedulesCommon.PERIODICALLY;

	private static final long HALF_HOUR = 30 * 60 * 1000;

	/** Algorithm of an application based on an algorithm of the engine. */
	public static class SpecialDailySchedule extends LegacyOnceSchedule {
		public SpecialDailySchedule() {
			super(7, 15);
		}
	}

	/** Algorithm of an application without a display. */
	public static class UnknownSchedule implements SchedulingAlgorithm {
		@Override
		public long nextSchedule(long notBefore, long lastSchedule) {
			return NO_SCHEDULE;
		}
	}

	public void testNoProperties() {
		assertFields(NeverSchedule.INSTANCE);
		assertFields(DataDrivenSchedule.INSTANCE, "class", "strategy");
		assertFields(schedule(OnStartup.Config.class, OnStartup.class));
		assertFields(schedule(AlwaysSchedule.Config.class, AlwaysSchedule.class), "class", "strategy");
	}

	public void testDaily() {
		DailySchedule.Config<?> config = config(DailySchedule.Config.class, DailySchedule.class);
		set(config, DailySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(6, 30));
		set(config, DailySchedule.Config.PROPERTY_NAME_PERIOD, 2);
		FormGroup group =
			assertFields(instance(config), "class", "strategy", "DailyScheduleTimeOfDay",
				"FixedDatePeriodicalSchedulingAlgorithmPeriod");
		assertEquals(DailySchedule.class.getName(), value(group, "class"));
		assertEquals(timeOfDay(6, 30), value(group, "DailyScheduleTimeOfDay"));
		assertEquals(2, value(group, "FixedDatePeriodicalSchedulingAlgorithmPeriod"));
	}

	public void testWeekly() {
		WeeklySchedule.Config<?> config = config(WeeklySchedule.Config.class, WeeklySchedule.class);
		set(config, WeeklySchedule.Config.PROPERTY_NAME_DAY_OF_WEEK, Day.TUESDAY);
		set(config, WeeklySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(6, 30));
		FormGroup group =
			assertFields(instance(config), "class", "strategy", "WeeklyScheduleDayOfWeek", "WeeklyScheduleTimeOfDay",
				"FixedDatePeriodicalSchedulingAlgorithmPeriod");
		assertEquals(Collections.singletonList(Day.TUESDAY), value(group, "WeeklyScheduleDayOfWeek"));
		assertEquals(timeOfDay(6, 30), value(group, "WeeklyScheduleTimeOfDay"));
	}

	public void testMonthly() {
		MonthlySchedule.Config<?> config = config(MonthlySchedule.Config.class, MonthlySchedule.class);
		set(config, MonthlySchedule.Config.PROPERTY_NAME_DAY_OF_MONTH, 31);
		set(config, MonthlySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(6, 30));
		FormGroup group =
			assertFields(instance(config), "class", "strategy", "MonthlyScheduleDayOfMonth",
				"MonthlyScheduleTimeOfDay", "FixedDatePeriodicalSchedulingAlgorithmPeriod");
		assertEquals(31, value(group, "MonthlyScheduleDayOfMonth"));
	}

	public void testPeriodically() {
		DailyPeriodicallySchedule.Config<?> config =
			config(DailyPeriodicallySchedule.Config.class, DailyPeriodicallySchedule.class);
		set(config, DailyPeriodicallySchedule.Config.PROPERTY_NAME_INTERVAL, (int) HALF_HOUR);
		FormGroup group = assertFields(instance(config), "class", "strategy", "DailyPeriodicallyScheduleStartTime",
			"DailyPeriodicallyScheduleStopTime", "DailyPeriodicallyScheduleInterval");
		assertEquals(DailyPeriodicallySchedule.Config.DEFAULT_START_TIME,
			value(group, "DailyPeriodicallyScheduleStartTime"));
		assertEquals(DailyPeriodicallySchedule.Config.DEFAULT_STOP_TIME,
			value(group, "DailyPeriodicallyScheduleStopTime"));
	}

	public void testOnce() {
		Date time = date();
		OnceSchedule.Config<?> config = config(OnceSchedule.Config.class, OnceSchedule.class);
		set(config, OnceSchedule.Config.TIME, time);
		FormGroup group = assertFields(instance(config), "class", "strategy", "time");
		assertEquals(time.getTime(), value(group, "time"));
	}

	public void testDays() {
		FormGroup daily = assertFields(new LegacyDailySchedule(DAILY | PERIODICALLY, 6, 5, HALF_HOUR, 20, 0), "class",
			"strategy", "legacySchedulePeriodically", "legacyScheduleTime", "legacyScheduleStopTime",
			"legacyScheduleInterval");
		assertEquals(Boolean.TRUE, value(daily, "legacySchedulePeriodically"));
		assertEquals(LegacySchedulesCommon.formatTime(6, 5), value(daily, "legacyScheduleTime"));
		assertEquals(LegacySchedulesCommon.formatTime(20, 0), value(daily, "legacyScheduleStopTime"));

		FormGroup withoutStop =
			ScheduleDisplays.createUI(new LegacyDailySchedule(DAILY | PERIODICALLY, 6, 5, HALF_HOUR, 0, 30), "test");
		assertEquals(LegacySchedulesCommon.getFieldValueNoValue(), value(withoutStop, "legacyScheduleStopTime"));

		FormGroup single = ScheduleDisplays.createUI(new LegacyDailySchedule(DAILY, 6, 5, 0, 20, 0), "test");
		assertEquals(LegacySchedulesCommon.getFieldValueNoValue(), value(single, "legacyScheduleStopTime"));
		assertEquals(LegacySchedulesCommon.getFieldValueNoValue(), value(single, "legacyScheduleInterval"));

		FormGroup weekly = assertFields(
			new LegacyWeeklySchedule(LegacySchedulesCommon.WEEKLY, 0b101, 6, 5, HALF_HOUR, 20, 0), "class", "strategy",
			"legacyScheduleDaymask", "legacySchedulePeriodically", "legacyScheduleTime", "legacyScheduleStopTime",
			"legacyScheduleInterval");
		assertEquals(Arrays.asList(Day.values()[0], Day.values()[2]), value(weekly, "legacyScheduleDaymask"));

		FormGroup monthly = assertFields(
			new LegacyMonthlySchedule(LegacySchedulesCommon.MONTHLY, 0b101, 6, 5, HALF_HOUR, 20, 0), "class",
			"strategy", "legacyScheduleDaymask", "legacySchedulePeriodically", "legacyScheduleTime",
			"legacyScheduleStopTime", "legacyScheduleInterval");
		assertEquals("[0, 2]", value(monthly, "legacyScheduleDaymask"));
	}

	public void testSingleRun() {
		Date date = date();
		FormGroup group =
			assertFields(new LegacyDateSchedule(date, 6, 5), "class", "strategy", "legacyScheduleDate",
				"legacyScheduleTime");
		assertEquals(date, value(group, "legacyScheduleDate"));

		assertFields(new LegacyOnceSchedule(6, 5), "class", "strategy", "legacyScheduleTime");
	}

	public void testCombination() {
		SchedulingAlgorithm combination = SchedulingAlgorithmCombinator
			.combine(Arrays.asList(new LegacyOnceSchedule(6, 5), new SpecialDailySchedule()));
		FormGroup group = assertFields(combination, "child_0", "child_1");
		assertEquals(LegacySchedulesCommon.formatTime(7, 15),
			value((FormGroup) group.getMember("child_1"), "legacyScheduleTime"));
	}

	public void testFallbackToSuperclass() {
		FormGroup group = assertFields(new SpecialDailySchedule(), "class", "strategy", "legacyScheduleTime");
		assertEquals(SpecialDailySchedule.class.getName(), value(group, "class"));
	}

	public void testMissingDisplay() {
		FormGroup group =
			assertFields(new UnknownSchedule(), "class", "strategy", MissingScheduleDisplay.NAME_FIELD_MISSING_DISPLAY);
		assertEquals(Resources.getInstance().getString(I18NConstants.MISSING_DISPLAY),
			value(group, MissingScheduleDisplay.NAME_FIELD_MISSING_DISPLAY));
	}

	private static FormGroup assertFields(SchedulingAlgorithm schedule, String... names) {
		FormGroup group = ScheduleDisplays.createUI(schedule, "test");
		Set<String> actual = new HashSet<>();
		for (Iterator<? extends FormMember> members = group.getMembers(); members.hasNext();) {
			FormMember member = members.next();
			actual.add(member.getName());
			assertTrue(member instanceof FormGroup || member.isImmutable());
		}
		assertEquals(new HashSet<>(Arrays.asList(names)), actual);
		return group;
	}

	private static Object value(FormGroup group, String name) {
		return ((FormField) group.getMember(name)).getValue();
	}

	private static Date date() {
		Calendar calendar = CalendarUtil.createCalendar(0L);
		calendar.clear();
		calendar.set(2030, Calendar.MARCH, 4);
		return calendar.getTime();
	}

	private static Date timeOfDay(int hour, int minute) {
		Calendar calendar = CalendarUtil.createCalendar(0L);
		calendar.set(Calendar.HOUR_OF_DAY, hour);
		calendar.set(Calendar.MINUTE, minute);
		return calendar.getTime();
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static <C extends PolymorphicConfiguration<?>> C config(Class<C> type, Class impl) {
		C config = TypedConfiguration.newConfigItem(type);
		((PolymorphicConfiguration) config).setImplementationClass(impl);
		return config;
	}

	private static void set(PolymorphicConfiguration<?> config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	private static <C extends PolymorphicConfiguration<?>> SchedulingAlgorithm schedule(Class<C> type, Class<?> impl) {
		return instance(config(type, impl));
	}

	private static SchedulingAlgorithm instance(PolymorphicConfiguration<?> config) {
		return (SchedulingAlgorithm) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestScheduleDisplays.class);
	}

}
