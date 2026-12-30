/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.util.sched.model;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.RunningModuleSystemSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.util.sched.TestingScheduler;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.task.log.TaskLogWrapper;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;
import com.top_logic.util.sched.task.schedule.DailyPeriodicallySchedule;
import com.top_logic.util.sched.task.schedule.DailySchedule;
import com.top_logic.util.sched.task.schedule.OnStartup;
import com.top_logic.util.sched.task.schedule.OnceSchedule;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * Tests that the {@link Scheduler} corrects its plan, after the system clock has been set back.
 *
 * <p>
 * The {@link TestingScheduler} is the {@link Scheduler} of the application here, as {@link OnStartup}
 * asks that one for its start.
 * </p>
 */
public class TestSchedulerClockSetBack extends BasicTestCase {

	/** Maximum time in milliseconds to wait for the {@link Scheduler}. */
	private static final long TIMEOUT = 10_000;

	private TestingScheduler _scheduler;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ModuleUtil.INSTANCE.restart(Scheduler.Module.INSTANCE, null);
		_scheduler = (TestingScheduler) Scheduler.getSchedulerInstance();
		_scheduler.awaitThreadInitialized(TIMEOUT);
	}

	/**
	 * A periodic task runs at its next date according to the new time.
	 */
	public void testPeriodicTask() {
		setTime(2, 10, 45);
		CallbackTestTask task = addTask(hourly());
		setTime(2, 11, 0);
		assertRunAndNext(task, 1, 2, 12, 0);

		setTime(2, 8, 30);
		waitForNext(task, 2, 9, 0);
		assertNoFurtherRun(task, 1);
		setTime(2, 9, 0);
		assertRunAndNext(task, 2, 2, 10, 0);
	}

	/**
	 * A daily task runs at its next date according to the new time.
	 */
	public void testDailyTask() {
		setTime(5, 11, 0);
		CallbackTestTask task = addTask(dailyAtNoon());
		setTime(5, 12, 0);
		assertRunAndNext(task, 1, 6, 12, 0);

		setTime(2, 10, 0);
		waitForNext(task, 2, 12, 0);
		assertNoFurtherRun(task, 1);
		setTime(2, 12, 0);
		assertRunAndNext(task, 2, 3, 12, 0);
	}

	/**
	 * A small correction of the clock directly after a run does not repeat the run.
	 */
	public void testSmallCorrection() {
		setTime(5, 11, 0);
		CallbackTestTask task = addTask(dailyAtNoon());
		setTime(5, 12, 0);
		assertRunAndNext(task, 1, 6, 12, 0);

		long noon = date(5, 12, 0).getTimeInMillis();
		_scheduler.accelCal = CalendarUtil.createCalendar(noon - TimeUnit.SECONDS.toMillis(30));
		assertNoFurtherRun(task, 1);
		_scheduler.accelCal = CalendarUtil.createCalendar(noon);
		assertNoFurtherRun(task, 1);
		assertEquals(date(6, 12, 0).getTimeInMillis(), task.getNextShed());
	}

	/**
	 * A task with a short interval pauses at most for the {@link Scheduler#CLOCK_TOLERANCE}, after
	 * the clock has been set back.
	 */
	public void testShortInterval() {
		setTime(5, 12, 0);
		CallbackTestTask task = addTask(periodically(TimeUnit.SECONDS.toMillis(5)));
		assertRunAndNext(task, 1, 5, 12, 0, 5);

		// Within the tolerance: The task continues, when the clock reaches the next date.
		setTime(5, 11, 59, 30);
		assertNoFurtherRun(task, 1);
		setTime(5, 12, 0, 4);
		assertNoFurtherRun(task, 1);
		setTime(5, 12, 0, 5);
		assertRunAndNext(task, 2, 5, 12, 0, 10);

		// Beyond the tolerance: The task continues at once.
		setTime(5, 11, 59, 3);
		waitForNext(task, 5, 11, 59, 5);
		assertNoFurtherRun(task, 2);
		setTime(5, 11, 59, 5);
		assertRunAndNext(task, 3, 5, 11, 59, 10);
	}

	/**
	 * A task that has run on startup does not run again.
	 */
	public void testOnStartupAfterRun() {
		CallbackTestTask task = addTask(TypedConfiguration.newConfigItem(OnStartup.Config.class));
		waitForRuns(task, 1);

		_scheduler.accelCal = CalendarUtil.createCalendar(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1));
		assertNoFurtherRun(task, 1);

		// The end of a manual run asks for the next schedule again.
		_scheduler.startTask(task);
		waitForRuns(task, 2);
		assertNoFurtherRun(task, 2);
	}

	/**
	 * A task to be run on startup runs once, if the clock has been set back before its run.
	 */
	public void testOnStartupBeforeRun() {
		_scheduler.accelCal = CalendarUtil.createCalendar(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1));
		awaitRounds(3);
		CallbackTestTask task = addTask(TypedConfiguration.newConfigItem(OnStartup.Config.class));

		waitForRuns(task, 1);
		assertNoFurtherRun(task, 1);
	}

	/**
	 * A task to be run at a single date does not run again.
	 */
	public void testOnceSchedule() {
		setTime(2, 10, 0);
		OnceSchedule.Config<?> schedule = TypedConfiguration.newConfigItem(OnceSchedule.Config.class);
		schedule.update(schedule.descriptor().getProperty(OnceSchedule.Config.TIME), date(2, 11, 0).getTime());
		CallbackTestTask task = addTask(schedule);
		setTime(2, 11, 0);
		waitForRuns(task, 1);

		setTime(2, 10, 0);
		assertNoFurtherRun(task, 1);
		_scheduler.startTask(task);
		waitForRuns(task, 2);
		setTime(2, 11, 0);
		assertNoFurtherRun(task, 2);
	}

	/**
	 * A cluster-wide task, whose log contains a run in the future, runs, and its end is written to
	 * the result of this run.
	 */
	public void testFutureRunInTaskLog() throws Exception {
		TestSchedulerOnStartup.ClusterTask.Config<?> config =
			TypedConfiguration.newConfigItem(TestSchedulerOnStartup.ClusterTask.Config.class);
		config.setName(getName());
		config.getSchedules().add(TypedConfiguration.newConfigItem(OnStartup.Config.class));
		TestSchedulerOnStartup.ClusterTask task =
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
		Date future = new Date(System.currentTimeMillis() + TimeUnit.HOURS.toMillis(1));
		ThreadContext.inSystemContext(TestSchedulerClockSetBack.class, () -> {
			TaskLogWrapper log = TaskLogWrapper.getLogForTask(task);
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				log.createTaskResult(ResultType.SUCCESS, ResultType.SUCCESS.getMessageI18N(), future, future, null);
				tx.commit();
			}
			_scheduler.addTask(task);
		});

		waitFor("Task not run.", () -> task.getRuns() == 1 && _scheduler.getNumRunningTasks() == 0);
		HistoryUtils.updateSessionRevision();
		ThreadContext.inSystemContext(TestSchedulerClockSetBack.class, () -> {
			TaskResult result = task.getLog().getCurrentResult();
			assertTrue("The latest result is the one of the last run.", result.getStartDate().before(future));
			assertEquals(ResultType.SUCCESS, result.getResultType());
			assertEquals(result, task.getLog().getLastResult());
			assertEquals(2, task.getLog().getResults().size());
		});
		awaitRounds(5);
		assertEquals(1, task.getRuns());
	}

	private CallbackTestTask addTask(PolymorphicConfiguration<? extends SchedulingAlgorithm> schedule) {
		CallbackTestTask.Config<?> config = TypedConfiguration.newConfigItem(CallbackTestTask.Config.class);
		config.setName(getName());
		TaskTestUtil.setSchedulingAlgorithm(config, schedule);
		CallbackTestTask task = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
		task.setClock(_scheduler::now);
		_scheduler.addTask(task);
		return task;
	}

	private static DailyPeriodicallySchedule.Config<?> hourly() {
		return periodically(TimeUnit.HOURS.toMillis(1));
	}

	private static DailyPeriodicallySchedule.Config<?> periodically(long interval) {
		DailyPeriodicallySchedule.Config<?> schedule =
			TypedConfiguration.newConfigItem(DailyPeriodicallySchedule.Config.class);
		schedule.update(schedule.descriptor().getProperty(DailyPeriodicallySchedule.Config.PROPERTY_NAME_INTERVAL),
			Integer.valueOf((int) interval));
		return schedule;
	}

	private static DailySchedule.Config<?> dailyAtNoon() {
		DailySchedule.Config<?> schedule = TypedConfiguration.newConfigItem(DailySchedule.Config.class);
		schedule.update(schedule.descriptor().getProperty(DailySchedule.Config.PROPERTY_NAME_TIME_OF_DAY),
			new GregorianCalendar(1970, Calendar.JANUARY, 1, 12, 0).getTime());
		return schedule;
	}

	private void setTime(int day, int hour, int minute) {
		setTime(day, hour, minute, 0);
	}

	private void setTime(int day, int hour, int minute, int second) {
		_scheduler.accelCal = date(day, hour, minute, second);
	}

	private static Calendar date(int day, int hour, int minute) {
		return date(day, hour, minute, 0);
	}

	private static Calendar date(int day, int hour, int minute, int second) {
		return CalendarUtil.createCalendar(
			new GregorianCalendar(2000, Calendar.JANUARY, day, hour, minute, second).getTimeInMillis());
	}

	private void assertRunAndNext(CallbackTestTask task, int runs, int day, int hour, int minute) {
		assertRunAndNext(task, runs, day, hour, minute, 0);
	}

	private void assertRunAndNext(CallbackTestTask task, int runs, int day, int hour, int minute, int second) {
		waitForRuns(task, runs);
		waitForNext(task, day, hour, minute, second);
		assertNoFurtherRun(task, runs);
	}

	private void waitForRuns(CallbackTestTask task, int runs) {
		waitFor("Task not run.", () -> task.getRuns() >= runs && _scheduler.getNumRunningTasks() == 0);
	}

	private static void waitForNext(CallbackTestTask task, int day, int hour, int minute) {
		waitForNext(task, day, hour, minute, 0);
	}

	private static void waitForNext(CallbackTestTask task, int day, int hour, int minute, int second) {
		long expected = date(day, hour, minute, second).getTimeInMillis();
		waitFor("Unexpected next schedule.", () -> task.getNextShed() == expected);
	}

	private void assertNoFurtherRun(CallbackTestTask task, int runs) {
		awaitRounds(5);
		assertEquals("Unexpected run.", runs, task.getRuns());
	}

	/** Waits until the scheduler has completed the given number of rounds. */
	private void awaitRounds(int count) {
		int expected = _scheduler.getRounds() + count + 1;
		waitFor("The scheduler does not check its plan.", () -> _scheduler.getRounds() >= expected);
	}

	private static void waitFor(String message, BooleanSupplier condition) {
		long timeout = System.currentTimeMillis() + TIMEOUT;
		while (!condition.getAsBoolean()) {
			assertTrue(message, System.currentTimeMillis() < timeout);
			try {
				Thread.sleep(10);
			} catch (InterruptedException ex) {
				throw new RuntimeException(ex);
			}
		}
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		Test test = RunningModuleSystemSetup.setup(TestSchedulerClockSetBack.class);
		test = ServiceTestSetup.createSetup(test, Scheduler.Module.INSTANCE);
		String customConfig = CustomPropertiesDecorator.createFileName(TestSchedulerClockSetBack.class);
		test = TestUtils.doNotMerge(new CustomPropertiesSetup(test, customConfig, true));
		return KBSetup.getSingleKBTest(test);
	}

}
