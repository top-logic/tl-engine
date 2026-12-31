/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.RunningModuleSystemSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.util.sched.TestingScheduler;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.duedate.DueDateTask;
import com.top_logic.util.sched.task.log.TaskLog;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * Test for {@link ScriptDueDateTask}.
 */
public class TestScriptDueDateTask extends BasicTestCase {

	private static final String MODULE = "TestScriptDueDates";

	private static final long TIMEOUT = 10_000;

	/** Safety interval that does not elapse during a test. */
	private static final long LONG_INTERVAL = TimeUnit.HOURS.toMillis(1);

	private static final long DAY = TimeUnit.DAYS.toMillis(1);

	private static final String ORDERS = "all(`TestScriptDueDates:Order`)";

	private static final String DUE =
		"x -> $x.get(`TestScriptDueDates:Dated#done`) == true ? null : $x.get(`TestScriptDueDates:Dated#due`)";

	private static final String SET_DONE = "x -> $x.set(`TestScriptDueDates:Dated#done`, true)";

	private static final String FAIL =
		"x -> { $x.set(`TestScriptDueDates:Dated#done`, true); throw('Expected in test.', null, $x); }";

	private final List<TLObject> _created = new ArrayList<>();

	private TestingScheduler _scheduler;

	/** The task added last. */
	private Task _task;

	private int _tasks;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		inSystemContext(() -> _scheduler = TestingScheduler.createAndStartScheduler(TestingScheduler
			.createSchedulerConfiguration("Scheduler[" + getName() + "]", LONG_INTERVAL, TIMEOUT, 1000, 4)));
	}

	@Override
	protected void tearDown() throws Exception {
		_scheduler.stopAndJoin(TIMEOUT);
		commit(() -> _created.stream().filter(TLObject::tValid).forEach(TLObject::tDelete));
		super.tearDown();
	}

	/** The action is executed at the date. */
	public void testAction() {
		Task task = add(ORDERS, DUE, SET_DONE, null, false);
		waitForNext(task, SchedulingAlgorithm.NO_SCHEDULE);

		long due = System.currentTimeMillis() + 300;
		TLObject order = create("Order", "a", "due", new Date(due));
		TLObject withoutDate = create("Order", "b", "due", null);
		TLObject other = create("Other", "c", "due", new Date(1));
		waitForDone(order);
		waitUntilIdle();
		TaskResult result = lastResult(task);
		assertEquals(ResultType.SUCCESS, result.getResultType());
		assertTrue("Not before the date.", result.getStartDate().getTime() >= due);
		assertNotDone(withoutDate);
		assertNotDone(other);
	}

	/** An object that no longer matches the filter is not processed. */
	public void testFilter() {
		Task task = add(ORDERS + ".filter(x -> $x.get(`TestScriptDueDates:Dated#done`) != true)",
			"x -> $x.get(`TestScriptDueDates:Dated#due`)", SET_DONE, null, false);
		long tomorrow = System.currentTimeMillis() + DAY;
		TLObject done = create("Order", "a", "due", null);
		commit(() -> done.tUpdateByName("done", true));
		commit(() -> done.tUpdateByName("due", new Date(1)));
		create("Order", "b", "due", new Date(tomorrow));
		waitForNext(task, tomorrow);
		TLObject open = create("Order", "c", "due", new Date(1));
		waitForDone(open);
		waitForNext(task, tomorrow);
		assertEquals("Not started for the first order.", 1, _scheduler.getStartedTasks());
	}

	/** A date without time counts from the start of the day in the time zone of the application. */
	public void testDateWithoutTime() {
		Calendar start = Calendar.getInstance();
		start.set(Calendar.HOUR_OF_DAY, 0);
		start.set(Calendar.MINUTE, 0);
		start.set(Calendar.SECOND, 0);
		start.set(Calendar.MILLISECOND, 0);
		Date today = start.getTime();
		start.add(Calendar.DAY_OF_YEAR, 1);
		Date tomorrow = start.getTime();

		Task task = add(ORDERS, "x -> $x.get(`TestScriptDueDates:Dated#done`) == true ? null : "
			+ "$x.get(`TestScriptDueDates:Dated#day`)", SET_DONE, null, false);
		TLObject later = create("Order", "a", "day", tomorrow);
		waitForNext(task, tomorrow.getTime());
		TLObject now = create("Order", "b", "day", today);
		waitForDone(now);
		waitForNext(task, tomorrow.getTime());
		assertNotDone(later);
	}

	/** Objects of a type that only results from the second branch of the expression. */
	public void testObservesAllBranches() {
		Task task = add("now() == 1 ? " + ORDERS + " : all(`TestScriptDueDates:Other`)", DUE, SET_DONE, null, false);
		waitForNext(task, SchedulingAlgorithm.NO_SCHEDULE);
		waitForDone(create("Other", "a", "due", new Date(1)));
	}

	/** The error action gets the object, the message and the value. The changes are rolled back. */
	public void testErrorAction() {
		add(ORDERS, DUE, FAIL, "x -> message -> value -> $x.set(`TestScriptDueDates:Dated#note`, "
			+ "$message.localize() + ($value == $x))", true);
		assertErrorHandled("Expected in test.true");
	}

	/** Without a value, the last argument is empty. */
	public void testErrorActionWithoutValue() {
		add(ORDERS, DUE, "x -> throw('Expected in test.')", "x -> message -> value -> "
			+ "$x.set(`TestScriptDueDates:Dated#note`, $message.localize() + ($value == null))", true);
		assertErrorHandled("Expected in test.true");
	}

	/** The error action can be configured without the trailing arguments, and runs without a user. */
	public void testErrorActionObjectOnly() {
		add(ORDERS, DUE, FAIL, "x -> $x.set(`TestScriptDueDates:Dated#note`, 'failed')", false);
		assertErrorHandled("failed");
	}

	private void assertErrorHandled(String expectedNote) {
		waitUntilStarted();
		TLObject order = create("Order", "a", "due", new Date());
		waitFor("Error action.", () -> value(order, "note") != null);
		assertEquals(expectedNote, value(order, "note"));
		assertNotDone(order);
		waitFor("Result.", () -> lastResult(_task) != null && lastResult(_task).getEndDate() != null);
		assertEquals(ResultType.FAILURE, lastResult(_task).getResultType());
	}

	/** Remembering the position requires objects with history. */
	public void testMissingHistory() {
		String withoutHistory = "all(`TestScriptDueDates:WithoutHistory`)";
		assertHistoryErrors(0, ORDERS, true);
		assertHistoryErrors(0, withoutHistory, false);
		assertHistoryErrors(1, withoutHistory, true);
		assertHistoryErrors(1, "now() == 1 ? " + ORDERS + " : " + withoutHistory, true);
		assertHistoryErrors(1, "all(`TestScriptDueDates:Dated`)", true);
	}

	private void assertHistoryErrors(int expected, String objects, boolean rememberPosition) {
		CollectingLogListener log =
			new CollectingLogListener(Set.of(Level.ERROR, Level.FATAL), true);
		try {
			Task task = add(objects, DUE, SET_DONE, null, rememberPosition);
			if (expected == 0) {
				waitForNext(task, SchedulingAlgorithm.NO_SCHEDULE);
				waitForCalculation(task, objects.contains("WithoutHistory") ? "WithoutHistory" : "Order");
			} else {
				waitFor("Error.", () -> !log.getLogEntries().isEmpty());
			}
			List<String> errors = log.getLogEntries().stream().map(LogEntry::getMessage).toList();
			assertEquals(errors.toString(), expected, errors.size());
			for (String error : errors) {
				assertContains(task.getName(), error);
				assertContains("'" + DueDateTask.Config.REMEMBER_POSITION + "'", error);
				assertContains("TestDueWithoutHistory", error);
			}
			inSystemContext(() -> _scheduler.removeTask(task));
		} finally {
			log.deactivate();
		}
	}

	private Task add(String objects, String date, String action, String onError, boolean rememberPosition) {
		String xml = "<task class='"
			+ ScriptDueDateTask.class.getName() + "' name='" + getName() + _tasks++ + "' remember-position='"
			+ rememberPosition + "'>" + element("objects", objects) + element("date", date) + element("action", action)
			+ (onError == null ? "" : element("on-error", onError)) + "</task>";
		try {
			PolymorphicConfiguration<?> config = TypedConfiguration.parse("task", PolymorphicConfiguration.class,
				CharacterContents.newContent(xml));
			Task task = (Task) TaskTestUtil.createInstance(config);
			_task = task;
			inSystemContext(() -> _scheduler.addTask(task));
			return task;
		} catch (Exception ex) {
			throw new RuntimeException(ex);
		}
	}

	private static String element(String name, String script) {
		return "<" + name + "><![CDATA[" + script + "]]></" + name + ">";
	}

	private TLObject create(String type, String name, String dateAttribute, Date date) {
		commit(() -> {
			TLObject result = DynamicModelService.getFactoryFor(MODULE)
				.createObject((TLClass) TLModelUtil.findType(MODULE + ":" + type));
			result.tUpdateByName("name", name);
			result.tUpdateByName(dateAttribute, date);
			_created.add(result);
		});
		return _created.get(_created.size() - 1);
	}

	private static Object value(TLObject object, String attribute) {
		Object[] result = { null };
		inSystemContext(() -> {
			kb().getHistoryManager().updateSessionRevision();
			result[0] = object.tValueByName(attribute);
		});
		return result[0];
	}

	private static void assertNotDone(TLObject object) {
		assertEquals(Boolean.FALSE, value(object, "done"));
	}

	private static void waitForDone(TLObject object) {
		waitFor("Action.", () -> Boolean.TRUE.equals(value(object, "done")));
	}

	private void waitUntilStarted() {
		waitForCalculation(_task, "Order");
	}

	/**
	 * Waits until the task observes the given type, by means of an object with a date in the future.
	 */
	private void waitForCalculation(Task task, String type) {
		long date = System.currentTimeMillis() + DAY;
		TLObject marker = create(type, "marker", "due", new Date(date));
		((DueDateTask<?, ?>) task).requestSchedule();
		waitForNext(task, date);
		commit(marker::tDelete);
	}

	private static void waitForNext(Task task, long date) {
		waitFor("Next date.", () -> task.getNextShed() == date);
	}

	private void waitUntilIdle() {
		waitFor("No running task.", () -> _scheduler.getNumRunningTasks() == 0);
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

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static void commit(Runnable change) {
		inSystemContext(() -> {
			kb().getHistoryManager().updateSessionRevision();
			try (Transaction tx = kb().beginTransaction(ResKey.text("Test"))) {
				change.run();
				tx.commit();
			}
		});
	}

	private static void inSystemContext(Runnable action) {
		ThreadContext.inSystemContext(TestScriptDueDateTask.class, action::run);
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
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(
			RunningModuleSystemSetup.setup(TestScriptDueDateTask.class), SearchBuilder.Module.INSTANCE,
			ModelService.Module.INSTANCE, MaintenanceWindowManager.Module.INSTANCE));
	}

}
