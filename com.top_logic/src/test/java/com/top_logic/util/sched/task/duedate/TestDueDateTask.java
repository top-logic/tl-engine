/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.util.sched.TestingScheduler;
import test.com.top_logic.util.sched.TestingScheduler.TestingSchedulerConfig;
import test.com.top_logic.util.sched.model.CallbackTestTask;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.composite.CompositeTaskImpl;
import com.top_logic.util.sched.task.log.TaskLog;
import com.top_logic.util.sched.task.log.TaskLogWrapper;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;
import com.top_logic.util.sched.task.result.TaskResultWrapper;
import com.top_logic.util.sched.task.schedule.DataDrivenSchedule;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * Test for {@link DueDateTask} in a {@link Scheduler}.
 */
public class TestDueDateTask extends BasicTestCase {

	private static final long TIMEOUT = 10_000;

	/** Safety interval that does not elapse during a test. */
	private static final long LONG_INTERVAL = TimeUnit.HOURS.toMillis(1);

	private static final long DAY = TimeUnit.DAYS.toMillis(1);

	private static final String OTHER_NODE = "other-node";

	private final List<TestingScheduler> _schedulers = new ArrayList<>();

	private final List<CountDownLatch> _latches = new ArrayList<>();

	private TestingScheduler _scheduler;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scheduler = newScheduler(LONG_INTERVAL);
	}

	@Override
	protected void tearDown() throws Exception {
		_latches.forEach(CountDownLatch::countDown);
		for (TestingScheduler scheduler : _schedulers) {
			scheduler.stopAndJoin(TIMEOUT);
		}
		commit(() -> {
			DueTestObject.all(kb(), DueTestObject.TABLE).forEach(DueTestObject::tDelete);
			DueTestObject.all(kb(), DueTestObject.UNVERSIONED_TABLE).forEach(DueTestObject::tDelete);
		});
		super.tearDown();
	}

	/** Without a date, the task keeps waiting. It starts at the date of an object created later. */
	public void testStartsAtDate() {
		DueTestTask task = addTask(false);
		waitForCalculation(task);
		assertEquals(SchedulingAlgorithm.NO_SCHEDULE, task.getNextShed());

		long due = System.currentTimeMillis() + 300;
		create("a", due);
		waitForProcessed(task, "a");
		waitUntilIdle();
		TaskResult result = lastResult(task);
		assertEquals(ResultType.SUCCESS, result.getResultType());
		assertTrue("Not before the date.", result.getStartDate().getTime() >= due);

		create("b", System.currentTimeMillis() - DAY);
		waitForProcessed(task, "a", "b");
	}

	/** An earlier date moves the start forward, a removed one has no effect. */
	public void testDateMovedEarlier() {
		DueTestTask task = addTask(false);
		waitForCalculation(task);
		long tomorrow = System.currentTimeMillis() + DAY;
		DueTestObject a = create("a", tomorrow);
		create("b", tomorrow + 5);
		waitForNext(task, tomorrow);
		commit(() -> a.setDue(tomorrow - 1000));
		waitForNext(task, tomorrow - 1000);
		commit(() -> a.setDue(System.currentTimeMillis()));
		waitForProcessed(task, "a");
		waitForNext(task, tomorrow + 5);
	}

	/** A change that cannot be observed is noticed after the safety interval. */
	public void testSafetyInterval() {
		_scheduler = newScheduler(100);
		DueTestTask task = newTask(false);
		AtomicBoolean hidden = new AtomicBoolean(true);
		task.setHidden(hidden::get);
		create("a", 1);
		add(task);
		waitFor("Repeated calculation.", () -> task.getCalculations() > 2);
		assertEquals(List.of(), task.getProcessed());
		hidden.set(false);
		waitForProcessed(task, "a");
	}

	/** A failure is visible in the result of the run. */
	public void testFailureResult() {
		DueTestTask task = newTask(false);
		task.setAction(object -> {
			if (object.name().equals("b")) {
				throw new IllegalStateException("Expected in test.");
			}
			object.setDue(null);
		});
		create("a", 1);
		create("b", 1);
		create("c", 1);
		add(task);
		waitFor("All objects.", () -> task.getProcessed().size() == 3);
		waitUntilIdle();
		TaskResult result = lastResult(task);
		assertEquals(ResultType.FAILURE, result.getResultType());
		assertEquals(I18NConstants.RESULT_FAILED__COUNT_PROCESSED.fill(1, 2), result.getMessage());

		// Not repeated before the safety interval.
		waitFor("Waits for the safety interval.",
			() -> task.getNextShed() > System.currentTimeMillis() + LONG_INTERVAL / 2);
		assertEquals(3, task.getProcessed().size());
	}

	/** A calculation that blocks delays neither the dispatch of other tasks, nor a commit. */
	public void testBlockingSource() {
		CountDownLatch release = latch();
		CountDownLatch blocked = latch();
		DueTestTask task = newTask(false);
		task.setBeforeObjects(() -> {
			blocked.countDown();
			await(release);
		});
		add(task);
		await(blocked);

		CallbackTestTask.Config<?> config = TypedConfiguration.newConfigItem(CallbackTestTask.Config.class);
		config.setName(getName() + "Other");
		config.getSchedules().add(TaskTestUtil.newAlwaysSchedule());
		CallbackTestTask other = (CallbackTestTask) TaskTestUtil.createInstance(config);
		add(other);
		waitFor("The other task runs.", () -> other.getRuns() > 0);
		create("a", 1);
		task.requestSchedule();
		assertEquals(0, task.getCalculations());

		release.countDown();
		waitForProcessed(task, "a");
	}

	/** While another node runs the task, nothing is started, but nothing is lost either. */
	public void testDueWhileRunningOnOtherNode() {
		DueTestTask task = addTask(true);
		task.setAction(object -> object.setNote("reminded"));
		waitForCalculation(task);
		TaskLogWrapper log = (TaskLogWrapper) task.getLog();
		commit(() -> {
			log.tHandle().setAttributeValue(TaskLogWrapper.PROPERTY_CLUSTER_NAME, OTHER_NODE);
			log.tHandle().setAttributeValue(TaskLogWrapper.PROPERTY_CLUSTER_ID, Long.valueOf(4711));
		});
		int rounds = _scheduler.getRounds();
		create("a", System.currentTimeMillis());
		waitFor("Several attempts.", () -> _scheduler.getRounds() > rounds + 3);
		assertEquals(0, _scheduler.getStartedTasks());
		assertNotNull(task.getPositionResetProblem());

		commit(() -> {
			log.tHandle().setAttributeValue(TaskLogWrapper.PROPERTY_CLUSTER_NAME, null);
			log.tHandle().setAttributeValue(TaskLogWrapper.PROPERTY_CLUSTER_ID, null);
		});
		waitForProcessed(task, "a");
	}

	/** A run on another node after the date does not matter, if the object is still due. */
	public void testRecentRunOnOtherNode() {
		DueTestTask task = addTask(false);
		waitForCalculation(task);
		long due = System.currentTimeMillis() + 500;
		create("a", due);
		waitForNext(task, due);
		commit(() -> {
			TaskResultWrapper result = ((TaskLogWrapper) task.getLog()).createTaskResult(ResultType.SUCCESS,
				ResultType.SUCCESS.getMessageI18N(), new Date(due + 100), new Date(due + 100), null);
			result.tHandle().setAttributeValue(TaskResultWrapper.PROPERTY_CLUSTER_NAME, OTHER_NODE);
		});
		waitForProcessed(task, "a");
	}

	/** If another node has done the work, the task is not started. */
	public void testDoneByOtherNode() {
		DueTestTask task = addTask(true);
		waitForCalculation(task);
		long due = System.currentTimeMillis() + 500;
		create("a", due);
		waitForNext(task, due);
		store(task).update(current -> DueDateState.doneUpTo(
			new com.top_logic.model.duedate.DueDatePosition(due + 1, kb().getHistoryManager().getLastRevision())));
		waitFor("No date any more.", () -> task.getNextShed() == SchedulingAlgorithm.NO_SCHEDULE);
		waitFor("Date passed.", () -> System.currentTimeMillis() > due);
		assertEquals(0, _scheduler.getStartedTasks());
		assertEquals(List.of(), task.getProcessed());
	}

	/** Dates that pass while the scheduler is suspended are processed after resuming. */
	public void testResume() {
		DueTestTask task = addTask(true);
		waitForCalculation(task);
		_scheduler.suspend();
		long due = System.currentTimeMillis() + 50;
		create("a", due);
		waitFor("Date passed.", () -> System.currentTimeMillis() > due + 50);
		assertEquals(List.of(), task.getProcessed());

		_scheduler.resume();
		waitForProcessed(task, "a");
		waitUntilIdle();

		long lastRun = task.getLastSchedule();
		_scheduler.suspend();
		_scheduler.resume();
		assertEquals("Without a date, nothing has been missed.", lastRun, task.getLastSchedule());
	}

	/** Dates that pass during the maintenance mode are processed afterwards. */
	public void testMaintenanceMode() {
		DueTestTask task = addTask(true);
		waitForCalculation(task);
		MaintenanceWindowManager maintenance = MaintenanceWindowManager.getInstance();
		inSystemContext(() -> maintenance.enterMaintenanceWindow(0));
		try {
			waitFor("Maintenance mode.",
				() -> maintenance.getMaintenanceModeState() == MaintenanceWindowManager.IN_MAINTENANCE_MODE);
			long due = System.currentTimeMillis() + 50;
			create("a", due);
			waitFor("Date passed.", () -> System.currentTimeMillis() > due + 50);
			assertEquals(List.of(), task.getProcessed());
		} finally {
			inSystemContext(() -> maintenance.leaveMaintenanceWindow());
		}
		waitForProcessed(task, "a");
	}

	/** Dates that pass while the application is not running are processed after the start. */
	public void testDowntime() throws Exception {
		DueTestTask task = addTask(true);
		waitForCalculation(task);
		_scheduler.stopAndJoin(TIMEOUT);
		inSystemContext(() -> _scheduler.removeTask(task));
		create("a", System.currentTimeMillis());

		_scheduler = newScheduler(LONG_INTERVAL);
		DueTestTask restarted = addTask(true);
		waitForProcessed(restarted, "a");
		assertEquals(List.of(), task.getProcessed());
	}

	/**
	 * With a position, dates that pass while the task is inactive are skipped, also after the
	 * activation, but can be processed by resetting the position.
	 */
	public void testInactiveWithPosition() throws Exception {
		DueTestTask task = addTask(true);
		task.setAction(object -> object.setNote("reminded"));
		waitForCalculation(task);
		_scheduler.deactivate(task);
		assertEquals(I18NConstants.ERROR_RESET_WHILE_INACTIVE__TASK.fill(task.getName()),
			task.getPositionResetProblem());
		assertResetFails(task, new Date(1));

		Thread.sleep(5);
		long deactivated = System.currentTimeMillis();
		Thread.sleep(5);
		create("a", System.currentTimeMillis());
		waitFor("The date is skipped.", () -> task.getPosition().getTime() > deactivated);

		assertNull("Not activated.", DueDateTask.getActivationMessage(task, false));
		_scheduler.activate(task);
		assertEquals(I18NConstants.ACTIVATED_WITHOUT_MISSED_DATES__TASK.fill(Scheduler.getTaskLabel(task)),
			DueDateTask.getActivationMessage(task, false));
		assertNull("Was active before.", DueDateTask.getActivationMessage(task, true));
		int calculations = task.getCalculations();
		task.requestSchedule();
		waitFor("Calculated.", () -> task.getCalculations() > calculations);
		waitUntilIdle();
		assertEquals(List.of(), task.getProcessed());

		assertNull(task.getPositionResetProblem());
		inSystemContext(() -> task.resetPosition(new Date(deactivated)));
		waitForProcessed(task, "a");
	}

	/**
	 * A task that is activated, before the starting scheduler has attached it, skips the dates that
	 * passed while it was inactive.
	 */
	public void testActivateBeforeAttached() throws Exception {
		DueTestTask task = addTask(true);
		waitForCalculation(task);
		_scheduler.deactivate(task);
		_scheduler.stopAndJoin(TIMEOUT);
		long due = System.currentTimeMillis();
		create("a", due);

		_scheduler = newStoppedScheduler(LONG_INTERVAL);
		DueTestTask restarted = addTask(true);
		assertNull("Attached by the thread of the scheduler.", restarted.getLog());
		waitFor("Date passed.", () -> System.currentTimeMillis() > due + 1);
		_scheduler.activate(restarted);
		inSystemContext(_scheduler::accessibleStartUp);
		waitForCalculation(restarted);

		create("b", System.currentTimeMillis());
		waitForProcessed(restarted, "b");
	}

	/** Only a real activation moves the position. */
	public void testActivateActiveTask() {
		DueTestTask task = addTask(true);
		waitForCalculation(task);
		Date position = task.getPosition();
		waitFor("Clock.", () -> System.currentTimeMillis() > position.getTime() + 2);
		_scheduler.activate(task);
		assertEquals(position, task.getPosition());
		_scheduler.resetActive(task);
		assertEquals(position, task.getPosition());

		_scheduler.deactivate(task);
		assertEquals(position, task.getPosition());
		_scheduler.resetActive(task);
		assertTrue("Activated by resetting to the configured state.", task.getPosition().after(position));
	}

	/** Without a position, everything still due is processed after the activation. */
	public void testInactiveWithoutPosition() {
		DueTestTask task = addTask(false);
		waitForCalculation(task);
		_scheduler.deactivate(task);
		int rounds = _scheduler.getRounds();
		create("a", System.currentTimeMillis());
		waitFor("The date is skipped.", () -> _scheduler.getRounds() > rounds);
		waitFor("No date.", () -> task.getNextShed() == SchedulingAlgorithm.NO_SCHEDULE);
		assertEquals(List.of(), task.getProcessed());

		_scheduler.activate(task);
		waitForProcessed(task, "a");
	}

	/** When the position cannot be reset. */
	public void testResetProblems() {
		DueTestTask without = addTask(false);
		assertEquals(I18NConstants.ERROR_NO_POSITION__TASK.fill(without.getName()),
			without.getPositionResetProblem());
		assertNull(without.getPosition());
		assertSame("Not displayed as a task that is never run.", DataDrivenSchedule.INSTANCE,
			without.getSchedulingAlgorithm());
		without.setHidden(() -> true);
		assertNull("Misses no date.", DueDateTask.getActivationMessage(without, false));

		CountDownLatch release = latch();
		CountDownLatch blocked = latch();
		DueTestTask task = newTask(true, getName() + "Position");
		task.setAction(object -> {
			blocked.countDown();
			await(release);
		});
		add(task);
		waitForCalculation(task);
		try {
			inSystemContext(() -> task.resetPosition(new Date(System.currentTimeMillis() + DAY)));
			fail("Future.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_RESET_TO_FUTURE, ex.getErrorKey());
		}
		try {
			inSystemContext(() -> task.resetPosition(null));
			fail("Missing time.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_RESET_WITHOUT_TIME, ex.getErrorKey());
		}

		create("a", System.currentTimeMillis());
		await(blocked);
		assertEquals(I18NConstants.ERROR_RESET_WHILE_RUNNING__TASK.fill(task.getName()),
			task.getPositionResetProblem());
		assertResetFails(task, new Date(1));
		release.countDown();
		waitFor("Possible after the run.", () -> task.getPositionResetProblem() == null);
	}

	/** Without a history of the objects, the position cannot be used. The run reports it. */
	public void testUnversionedWithPosition() {
		DueTestTask.Config config = config(true, getName());
		config.setTable(DueTestObject.UNVERSIONED_TABLE);
		DueTestTask task = TaskTestUtil.createInstance(config);
		commit(() -> DueTestObject.create(kb(), DueTestObject.UNVERSIONED_TABLE, "a", 1));
		add(task);
		waitForCalculation(task);
		_scheduler.startTask(task);
		waitFor("Run.", () -> lastResult(task) != null);
		waitUntilIdle();
		assertEquals("Not repeated.", 1, _scheduler.getStartedTasks());
		assertEquals(ResultType.ERROR, lastResult(task).getResultType());
		assertEquals(List.of(), task.getProcessed());
	}

	/** A task whose objects cannot be determined any more does not run without a break. */
	public void testBrokenSource() {
		DueTestTask task = newTask(false);
		AtomicBoolean broken = new AtomicBoolean();
		task.setBeforeObjects(() -> {
			if (broken.get()) {
				throw new IllegalStateException("Expected in test.");
			}
		});
		task.setAction(object -> broken.set(true));
		add(task);
		waitForCalculation(task);
		long tomorrow = System.currentTimeMillis() + DAY;
		DueTestObject a = create("a", tomorrow);
		waitForNext(task, tomorrow);
		broken.set(true);
		AtomicInteger failures = new AtomicInteger();
		task.setBeforeObjects(() -> {
			if (broken.get()) {
				failures.incrementAndGet();
				throw new IllegalStateException("Expected in test.");
			}
		});
		task.requestSchedule();
		waitFor("First failure.", () -> failures.get() == 1);
		task.requestSchedule();
		waitFor("The first failure has been handled.", () -> failures.get() == 2);
		assertEquals("A known date is kept.", tomorrow, task.getNextShed());

		broken.set(false);
		commit(() -> a.setDue(1));
		waitForProcessed(task, "a");
		waitUntilIdle();
		waitFor("Waits.", () -> task.getNextShed() == SchedulingAlgorithm.NO_SCHEDULE);
		assertEquals(1, _scheduler.getStartedTasks());

		broken.set(false);
		task.setAction(object -> object.setDue(null));
		task.requestSchedule();
		waitFor("The next attempt follows the rules for a repetition.",
			() -> task.getNextShed() > System.currentTimeMillis());
	}

	/** The configured schedule starts the task in addition to the dates of the data. */
	public void testAdditionalSchedule() {
		DueTestTask.Config config = config(false, getName());
		config.getSchedules().add(TaskTestUtil.newAlwaysSchedule());
		DueTestTask task = TaskTestUtil.createInstance(config);
		add(task);
		waitFor("Run without a date.", () -> lastResult(task) != null);
		assertEquals(List.of(), task.getProcessed());
	}

	/**
	 * As a child, the task processes what is due, when the composite task runs. It has no start of its
	 * own, and does not observe the objects.
	 */
	public void testChildOfCompositeTask() {
		CompositeTaskImpl<?> composite = newComposite(true);
		DueTestTask child = (DueTestTask) composite.getChildren().get(0);
		child.setAction(object -> {
			if (object.name().equals("b")) {
				throw new IllegalStateException("Expected in test.");
			}
			object.setNote("reminded");
		});
		create("past", 1);
		add(composite);
		waitFor("The position is initialized.", () -> child.getPosition() != null);
		create("a", System.currentTimeMillis());
		create("b", System.currentTimeMillis());
		waitFor("Date passed.", () -> child.getPosition().getTime() < System.currentTimeMillis() - 100);
		assertEquals("No start of its own.", 0, _scheduler.getStartedTasks());

		_scheduler.startTask(composite);
		waitFor("Run of the child.", () -> child.getProcessed().size() == 2);
		waitUntilIdle();
		assertEquals(ResultType.FAILURE, lastResult(child).getResultType());
		assertEquals("Not observed.", 0, child.getTypeQueries());

		_scheduler.startTask(composite);
		waitFor("Second run.", () -> _scheduler.getStartedTasks() == 2);
		waitUntilIdle();
		assertEquals("Each date once.", 2, child.getProcessed().size());
	}

	/** An inactive child is skipped, its dates are dropped. */
	public void testInactiveChild() {
		CompositeTaskImpl<?> composite = newComposite(true);
		DueTestTask child = (DueTestTask) composite.getChildren().get(0);
		add(composite);
		waitFor("The position is initialized.", () -> child.getPosition() != null);
		_scheduler.deactivate(child);
		long due = System.currentTimeMillis();
		create("a", due);
		waitFor("Date passed.", () -> System.currentTimeMillis() > due + 1);
		_scheduler.startTask(composite);
		waitFor("The date is skipped.", () -> child.getPosition().getTime() > due);
		waitUntilIdle();
		assertEquals(List.of(), child.getProcessed());
	}

	/** The stop signal of the composite task ends the child between two objects. */
	public void testStopChild() {
		CompositeTaskImpl<?> composite = newComposite(true);
		DueTestTask child = (DueTestTask) composite.getChildren().get(0);
		CountDownLatch release = latch();
		CountDownLatch blocked = latch();
		child.setAction(object -> {
			blocked.countDown();
			awaitUninterruptibly(release);
			object.setNote("reminded");
		});
		add(composite);
		waitFor("The position is initialized.", () -> child.getPosition() != null);
		long due = System.currentTimeMillis();
		create("a", due);
		create("b", due);
		waitFor("Date passed.", () -> System.currentTimeMillis() > due + 1);
		_scheduler.startTask(composite);
		await(blocked);
		inSystemContext(() -> {
			kb().getHistoryManager().updateSessionRevision();
			composite.signalStop();
			assertTrue(composite.shouldStop());
		});
		release.countDown();
		waitUntilIdle();
		assertEquals("Stopped after the first object.", 1, child.getProcessed().size());

		_scheduler.startTask(composite);
		waitFor("The rest.", () -> child.getProcessed().size() >= 2);
		waitUntilIdle();
		assertTrue(child.getProcessed().containsAll(List.of("a", "b")));
	}

	/** An object whose processing is aborted by a stop is no failure, and is processed in the next run. */
	public void testStopWhileProcessing() {
		DueTestTask task = newTask(true);
		task.setAction(object -> {
			task.signalStop();
			task.getCancelScope().checkCancelled();
		});
		runDue(task);
		assertEquals(ResultType.CANCELED, lastResult(task).getResultType());

		task.setAction(object -> object.setNote("reminded"));
		_scheduler.startTask(task);
		waitForProcessed(task, "a", "a");
	}

	/** A failure is the result of the run, also if the task was asked to stop before. */
	public void testFailureWhileStopping() {
		DueTestTask task = newTask(true);
		task.setAction(object -> {
			task.signalStop();
			throw new IllegalStateException("Expected in test.");
		});
		runDue(task);
		TaskResult result = lastResult(task);
		assertEquals(ResultType.FAILURE, result.getResultType());
		assertEquals(I18NConstants.RESULT_FAILED__COUNT_PROCESSED.fill(1, 0), result.getMessage());
	}

	/** Runs the task, when an object becomes due. */
	private void runDue(DueTestTask task) {
		add(task);
		waitForCalculation(task);
		create("a", System.currentTimeMillis());
		waitForProcessed(task, "a");
		waitUntilIdle();
	}

	private CompositeTaskImpl<?> newComposite(boolean rememberPosition) {
		CompositeTaskImpl.Config<?> config = TaskTestUtil.createCompositeTaskImplConfig(getName());
		config.getTasks().add(config(rememberPosition, getName() + "Child"));
		return (CompositeTaskImpl<?>) TaskTestUtil.createInstance(config);
	}

	private void assertResetFails(DueTestTask task, Date time) {
		ResKey expected = task.getPositionResetProblem();
		Date before = task.getPosition();
		try {
			inSystemContext(() -> task.resetPosition(time));
			fail("Must not be possible: " + expected);
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey());
		}
		assertEquals(before, task.getPosition());
	}

	private TestingScheduler newScheduler(long pollingInterval) {
		TestingScheduler result = newStoppedScheduler(pollingInterval);
		inSystemContext(result::accessibleStartUp);
		return result;
	}

	private TestingScheduler newStoppedScheduler(long pollingInterval) {
		TestingSchedulerConfig config = TestingScheduler.createSchedulerConfiguration("Scheduler[" + getName() + "]",
			pollingInterval, TIMEOUT, 1000, 4);
		config.update(config.descriptor().getProperty("wait-after-fail-time"), Long.valueOf(100));
		TestingScheduler[] result = new TestingScheduler[1];
		inSystemContext(() -> result[0] = (TestingScheduler) TaskTestUtil.createInstance(config));
		_schedulers.add(result[0]);
		return result[0];
	}

	private static DueTestTask.Config config(boolean rememberPosition, String name) {
		DueTestTask.Config config = TypedConfiguration.newConfigItem(DueTestTask.Config.class);
		config.setName(name);
		config.setRememberPosition(rememberPosition);
		return config;
	}

	private DueTestTask newTask(boolean rememberPosition) {
		return newTask(rememberPosition, getName());
	}

	private static DueTestTask newTask(boolean rememberPosition, String name) {
		return TaskTestUtil.createInstance(config(rememberPosition, name));
	}

	private DueTestTask addTask(boolean rememberPosition) {
		DueTestTask task = newTask(rememberPosition);
		add(task);
		return task;
	}

	private void add(Task task) {
		inSystemContext(() -> _scheduler.addTask(task));
	}

	private static DueDateStore store(DueTestTask task) {
		return new DueDateStore(KBUtils.getConnectionPool(kb()), DueDateTask.class.getName() + "#state."
			+ task.getName());
	}

	private static DueTestObject create(String name, Object due) {
		DueTestObject[] result = { null };
		commit(() -> result[0] = DueTestObject.create(kb(), DueTestObject.TABLE, name, due));
		return result[0];
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static void commit(Runnable change) {
		inSystemContext(() -> {
			kb().getHistoryManager().updateSessionRevision();
			try (Transaction tx = kb().beginTransaction()) {
				change.run();
				tx.commit();
			}
		});
	}

	private static void inSystemContext(Runnable action) {
		ThreadContext.inSystemContext(TestDueDateTask.class, action::run);
	}

	/**
	 * The result of the last run, <code>null</code> before the first run and as long as the scheduler
	 * has not attached the task.
	 */
	private static TaskResult lastResult(Task task) {
		TaskResult[] result = { null };
		inSystemContext(() -> {
			TaskLog log = task.getLog();
			if (log != null) {
				// The scheduler creates the log in its own thread. The update must follow the access to
				// the log, otherwise a log created in between is not visible in the session revision.
				kb().getHistoryManager().updateSessionRevision();
				result[0] = log.getLastResult();
			}
		});
		return result[0];
	}

	private CountDownLatch latch() {
		CountDownLatch result = new CountDownLatch(1);
		_latches.add(result);
		return result;
	}

	private static void await(CountDownLatch latch) {
		try {
			assertTrue("Timeout.", latch.await(TIMEOUT, TimeUnit.MILLISECONDS));
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

	private static void awaitUninterruptibly(CountDownLatch latch) {
		waitFor("Latch.", () -> latch.getCount() == 0);
	}

	private void waitUntilIdle() {
		waitFor("No running task.", () -> _scheduler.getNumRunningTasks() == 0);
	}

	private static void waitForCalculation(DueTestTask task) {
		waitFor("First calculation.", () -> task.getCalculations() > 0 && task.getTypeQueries() > 1
			|| task.getTable().equals(DueTestObject.UNVERSIONED_TABLE) && task.getCalculations() > 0);
	}

	private static void waitForNext(DueTestTask task, long date) {
		waitFor("Next date.", () -> task.getNextShed() == date);
	}

	private static void waitForProcessed(DueTestTask task, String... names) {
		waitFor("Processed objects.", () -> task.getProcessed().size() >= names.length);
		assertEquals(List.of(names), task.getProcessed());
	}

	private static void waitFor(String message, BooleanSupplier condition) {
		long timeout = System.currentTimeMillis() + TIMEOUT;
		while (!condition.getAsBoolean()) {
			if (System.currentTimeMillis() > timeout) {
				fail("Timeout: " + message);
			}
			try {
				Thread.sleep(10);
			} catch (InterruptedException ex) {
				// Continue waiting, the condition decides.
			}
		}
	}

	/** Suite of the tests. */
	public static Test suite() {
		return TestingScheduler.wrapSchedulerDependenciesSetup(TestDueDateTask.class);
	}

}
