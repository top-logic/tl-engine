/*
 * SPDX-FileCopyrightText: 2004 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.util.sched.model;

import java.io.File;
import java.io.IOException;
import java.lang.Thread.State;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ExpectedFailure;
import test.com.top_logic.util.sched.TestingScheduler;
import test.com.top_logic.util.sched.TestingScheduler.TestingSchedulerConfig;
import test.com.top_logic.util.sched.model.BarrierTestTask.BarrierTestTaskConfig;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.sched.ScheduledThread;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.merge.MergeConflictException;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.Scheduler.SchedulerConfig;
import com.top_logic.util.sched.entry.SchedulerEntry;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.TaskCommon;
import com.top_logic.util.sched.task.impl.InstructableTestTask;
import com.top_logic.util.sched.task.impl.TaskImpl;
import com.top_logic.util.sched.task.log.TaskLogWrapper;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;
import com.top_logic.util.sched.task.result.TaskResultWrapper;
import com.top_logic.util.sched.task.schedule.DailyPeriodicallySchedule;
import com.top_logic.util.sched.task.schedule.NeverSchedule;
import com.top_logic.util.sched.task.schedule.OnceSchedule;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;
import com.top_logic.util.sched.task.schedule.legacy.LegacyOnceSchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacySchedulesCommon;

/**
 * Tests for {@link com.top_logic.util.sched.Scheduler} class.
 *
 * @author    <a href="mailto:kha@top-logic.com">Klaus Halfmann</a>
 */
@SuppressWarnings("javadoc")
public class TestScheduler extends BasicTestCase {

	private static final long INFINITLY = Long.MAX_VALUE;

	/** Timeout in milliseconds when using the {@link BarrierTestTask}. */
	private static final long BARRIER_TIMEOUT = 2000;

	/** Timeout in milliseconds for waiting until a scheduled task has been started. */
	private static final long START_TIMEOUT = 10000;

	/**
	 * Polling interval in milliseconds of a scheduler, that is far longer than any test waits for
	 * the scheduler to react.
	 */
	private static final long LONG_POLLING_INTERVAL = 60 * 60 * 1000;

	/** Name of a cluster node other than the one executing the test. */
	private static final String OTHER_NODE = "other-node";

	/** How long to watch a scheduler that is expected to be idle. */
	private static final long OBSERVATION_TIME = 500;

	/**
	 * Limit for the number of rounds of an idle scheduler during {@link #OBSERVATION_TIME}, far
	 * below the number of rounds of a busy loop.
	 */
	private static final int MAX_IDLE_ROUNDS = 10;

	// All times must be in ascending order so tests will execute correctly

    /** All times are multiplied with this factor */
	public static int TIME_ZOOM = 20;

    /** Time that the Scheduler should sleep between checks */
    public static long TASK_SLEEP      = TIME_ZOOM;
   
    /** Time that a short batch/task should run without Problems */
    public static long SHORT_SLEEP     = 3  * TIME_ZOOM;

	/** Tasks/Batches running longer than this time should be signaled to stop() */
    public static int TASK_TIMEOUT     = 6  * TIME_ZOOM;

    /** Time that the Testcase will Sleep to reach all desired results. */
    public static long TEST_SLEEP      = 9  * TIME_ZOOM;

	/** Time that a long batch/task will run an therefore be signaled to stop() */
    public static long LONG_SLEEP      = 12 * TIME_ZOOM;

	private static final long UNCERTAINTY = TASK_SLEEP;

	private TestingScheduler scheduler;

    /**
     * Constructor for TestScheduler.
     * 
     * @param name method name of the test to execute.
     */
    public TestScheduler(String name) {
        super(name);
    }

    @Override
    protected void tearDown() throws Exception {
    	stopAndJoin();
    	
    	super.tearDown();
    }
    
    /**
     *  Test handling of Tasks.
     */
    public void testTasks() throws InterruptedException {

		Calendar now = nowWithinStableMinute();
        
        int curHour   = now.get(Calendar.HOUR_OF_DAY);
        int curMinute = now.get(Calendar.MINUTE);
        
        // Create a fast acting Scheduler
		createScheduler("testTasks", TASK_SLEEP, TASK_TIMEOUT, 1);
		assertTrue(scheduler.getSchedulerThread().isDaemon()); // What the hell ;-)
        
        // add a infinitely runningTask
		ExampleTask deadTask = new ExampleTask("Dead", LegacySchedulesCommon.ONCE, 0, curHour, curMinute, INFINITLY);
		scheduler.addTask(deadTask);
        
        // Suppress ERROR which is quite OK in this case 
        Logger.configureStdout("FATAL"); //***********

        Thread.sleep(TASK_SLEEP);
        for (int i=0; i < 48; i++) { // (adjust for one minute +/-)
            if (deadTask.getShouldStop())
                break;
            Thread.sleep(TASK_SLEEP);
        }
		Thread.sleep(UNCERTAINTY + TASK_TIMEOUT + TASK_SLEEP);
        Logger.configureStdout(); //***********

        assertTrue("DeadTask Task was not signaled to stop", deadTask.getShouldStop());
       
        // add a Slow Batch
		now = nowWithinStableMinute();
		curHour = now.get(Calendar.HOUR_OF_DAY);
		curMinute = now.get(Calendar.MINUTE);
        ExampleTask slowTask = new ExampleTask("SlowTask", LegacySchedulesCommon.ONCE, 0, curHour, curMinute, LONG_SLEEP);
		scheduler.addTask(slowTask);

        // Sleep until slowTask is submitted and executed 
        Thread.sleep(LONG_SLEEP);
        
        // add a Fast Task  overlapping
		now = nowWithinStableMinute();
		curHour = now.get(Calendar.HOUR_OF_DAY);
		curMinute = now.get(Calendar.MINUTE);
        ExampleTask fastTask = new ExampleTask("FastTask", LegacySchedulesCommon.ONCE, 0, curHour, curMinute, SHORT_SLEEP);
		scheduler.addTask(fastTask);
        
        // Suppress ERROR which is quite OK in this case 
        Logger.configureStdout("FATAL"); //***********

		assertTrue(scheduler.removeTask(slowTask));
		assertTrue(scheduler.removeTask(fastTask));

        Thread.sleep(2 * TASK_SLEEP);
        
        for (int i=0; i < 24; i++) { // (adjust for one minute +/-)
            if (slowTask.getShouldStop())
                break;
            Thread.sleep(TASK_SLEEP);
        }
        Logger.configureStdout(); 
                
        assertTrue("Slow Task was not signaled to stop", slowTask.getShouldStop());
        
		assertFalse(scheduler.removeTask(fastTask)); // cannot be removed as it was removed before
		scheduler.addTask(fastTask);
        
        // Sleep until Batch was submitted
        Thread.sleep(SHORT_SLEEP);
        
		// Sleep until the task is signaled to stop
        // fastTask.join(); // wont help
        
        // Batch just finished without signal ...
        assertTrue(!fastTask.getShouldStop());
        
		stopAndJoin();
        
        // Now do it in one rush ...

		createScheduler("testTasks", TASK_SLEEP, (long) TASK_TIMEOUT, 3);
        
        // add a infinitely runningTask
		now = nowWithinStableMinute();
		curHour = now.get(Calendar.HOUR_OF_DAY);
		curMinute = now.get(Calendar.MINUTE);
		deadTask = new ExampleTask("Dead", LegacySchedulesCommon.ONCE, 0, curHour, curMinute, INFINITLY);
        slowTask = new ExampleTask("SlowTask", LegacySchedulesCommon.ONCE, 0, curHour, curMinute, LONG_SLEEP);
        fastTask = new ExampleTask("FastTask", LegacySchedulesCommon.ONCE, 0, curHour, curMinute, SHORT_SLEEP);

		scheduler.addTask(deadTask);
		scheduler.addTask(slowTask);
		scheduler.addTask(fastTask);
        
        // Suppress ERROR which is quite OK in this case 
        Logger.configureStdout("FATAL"); //***********
        // Sleep until Tasks where submitted and handled
		Thread.sleep(TASK_SLEEP + LONG_SLEEP + 1000);
        for (int i=0; i < 36; i++) { // (adjust for one minute +/-)
            if (slowTask.getShouldStop())
                break;
            Thread.sleep(5000);
        }
        Logger.configureStdout(); //***********
        
		stopAndJoin();
        
        assertTrue(!fastTask.getShouldStop());
		assertTrue("Ticket #11857: ", slowTask.getShouldStop());
        assertTrue( deadTask.getShouldStop());
        
    }

    /**
     *  Test handling Tasks that do not want to die.
     */
    public void testZombies() throws InterruptedException {
        
		Calendar now = CalendarUtil.createCalendar();
        
        int curHour   = now.get(Calendar.HOUR_OF_DAY);
        int curMinute = now.get(Calendar.MINUTE);
        
        // Create a fast acting Scheduler
		createScheduler("testZombies", TASK_SLEEP, TASK_TIMEOUT, 1);
		assertTrue(scheduler.getSchedulerThread().isDaemon()); // What the hell ;-)
        
		ExampleTask zombieTask = new ExampleTask("Zombie", LegacySchedulesCommon.ONCE, 0, curHour, curMinute, INFINITLY);
        zombieTask.setAllowStop(false);
		scheduler.addTask(zombieTask);
		waitUntilStarted(zombieTask);
        
        // Suppress ERRORs which are quite OK in this case 
        Logger.configureStdout("FATAL"); //***********
        Thread.sleep(3 * TASK_SLEEP + TASK_TIMEOUT);

        // Cannot reliable assert as Task is often in a transient Stack ..
		assertTrue("Scheduler forgot about Task.", scheduler.isKnown(zombieTask));
        assertTrue("Zombie Task was not signaled to stop", zombieTask.getShouldStop());
        zombieTask.setAllowStop(true); // Allow Zombie to stop
        
        Thread.sleep(3 * TASK_SLEEP + TASK_TIMEOUT);
        Logger.configureStdout(); //***********
		assertTrue("Scheduler forgot about Task.", scheduler.isKnown(zombieTask));
		stopAndJoin();
    }

    /** Test handling of shutdown with a mixed basket of Batches and Thread.
     */
    public void testShutdown() throws InterruptedException {
        
        // Create a fast acting Scheduler
		createScheduler("testShutdown", TASK_SLEEP, TASK_TIMEOUT, 3);
        
		assertTrue(scheduler.getSchedulerThread().isDaemon()); // What the hell ;-)
        
		Calendar now = CalendarUtil.createCalendar();
        
        int curHour   = now.get(Calendar.HOUR_OF_DAY);
        int curMinute = now.get(Calendar.MINUTE);

        // add a infinitely runningTask
		ExampleTask deadTask = new ExampleTask("Dead", LegacySchedulesCommon.ONCE, 0, curHour, curMinute, INFINITLY);
        ExampleTask slowTask = new ExampleTask("SlowTask" , LegacySchedulesCommon.ONCE, 0, curHour, curMinute, LONG_SLEEP);
        ExampleTask fastTask = new ExampleTask("FastBatch", LegacySchedulesCommon.ONCE, 0, curHour, curMinute, SHORT_SLEEP);

		scheduler.addTask(deadTask);
		scheduler.addTask(slowTask);
		scheduler.addTask(fastTask);
		waitUntilStarted(deadTask, slowTask);
        Thread.sleep(SHORT_SLEEP); // Sleep a bit to get things going
               
        // Suppress ERROR which is quite OK in this case 
        Logger.configureStdout("FATAL");    //***********
		stopAndJoin();
        Logger.configureStdout();           //***********
        
        assertTrue(deadTask.getShouldStop());
		assertTrue("Ticket #11857: ", slowTask.getShouldStop());
        // assertTrue(fastTask.getShouldStop()); // to fast, well
        
    }

    /** Test Stopping of Task when Scheduler is stopped.
     */
    public void testStopping() throws InterruptedException {

		Calendar now = CalendarUtil.createCalendar();
        
        int curHour   = now.get(Calendar.HOUR_OF_DAY);
        int curMinute = now.get(Calendar.MINUTE);
        
		scheduler =
			TestingScheduler.newStartedScheduler("TestScheduler", TASK_SLEEP, TASK_TIMEOUT, 1000*60, 2);

        ExampleTask  slowTask  = new ExampleTask ("SlowTask",  LegacySchedulesCommon.ONCE, 0, curHour, curMinute, LONG_SLEEP);
        ExampleTask  fastTask  = new ExampleTask ("FastTask",  LegacySchedulesCommon.ONCE, 0, curHour, curMinute, 10);

		scheduler.addTask(slowTask);
		scheduler.addTask(fastTask);
		waitUntilStarted(slowTask);
        Thread.sleep(3 * TASK_SLEEP + TASK_TIMEOUT); // give some time for Tasks/Batches to run
        
		stopAndJoin();

        assertTrue("Fast Task needs not stop" , !fastTask.getShouldStop());
        assertTrue("Slow Task should stop"    ,  slowTask.getShouldStop());
    }

	/**
	 * {@link Scheduler#stopTask(Task) Stopping a task} ends a {@link CancelScope#sleep(long)} of
	 * its run at once.
	 */
	public void testStopTaskEndsSleep() throws InterruptedException {
		Calendar now = CalendarUtil.createCalendar();
		long sleep = TimeUnit.MINUTES.toMillis(1);
		// The run must not be stopped as overtime before the test stops it.
		scheduler = TestingScheduler.newStartedScheduler("testStopTaskEndsSleep", TASK_SLEEP, 2 * sleep, 1000 * 60, 1);
		ExampleTask task = new ExampleTask("SleepingTask", LegacySchedulesCommon.ONCE, 0,
			now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), sleep);
		scheduler.addTask(task);
		long startTimeout = System.currentTimeMillis() + START_TIMEOUT;
		while (task.getRunTimes() == 0 && System.currentTimeMillis() < startTimeout) {
			Thread.sleep(5);
		}
		assertEquals("The run has not reached its sleep in time.", 1, task.getRunTimes());

		long before = System.nanoTime();
		assertTrue(scheduler.stopTask(task));
		long timeout = System.currentTimeMillis() + START_TIMEOUT;
		while (task.isRunning() && System.currentTimeMillis() < timeout) {
			Thread.sleep(5);
		}
		assertFalse("The stop must end the sleep of the run.", task.isRunning());
		assertTrue(System.nanoTime() - before < TimeUnit.MILLISECONDS.toNanos(START_TIMEOUT));
		assertTrue("The sleep ends with the cancellation of the run's scope.", task.interrupted);
		assertTrue(task.getShouldStop());
	}

    /** Test Executing a task more than once.
     * 
	 *  (There was a big design flaw here)
     */
    public void testPeriodically() throws InterruptedException {

         // Create a very fast acting Scheduler
		createScheduler("testPeriodically", TASK_SLEEP, TASK_TIMEOUT, 1);
        
		Calendar now = CalendarUtil.createCalendar();
        
        int curHour   = now.get(Calendar.HOUR_OF_DAY);
        int curMinute = now.get(Calendar.MINUTE);

        ExampleTask periodTask = new ExampleTask(
            "PeriodicalTask", 
            LegacySchedulesCommon.DAILY | LegacySchedulesCommon.PERIODICALLY, 0,
            curHour, curMinute, TASK_SLEEP << 2, curHour + 1, curMinute, 10);  
            // May fail when run around midnight, well
		scheduler.addTask(periodTask);
		waitUntilStarted(periodTask);
        Thread.sleep(TASK_SLEEP << 4); // give some time for periodTask to run
        
		stopAndJoin();
        int runTimes = periodTask.getRunTimes();
        assertTrue("Should run more than 2 times, but was " + runTimes,
                    runTimes > 2);
    }

	public void testTaskEndResultUpdate() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier(getName(), schedulerBarrier);
		try {
			AssertNoErrorLogListener loglistener = new AssertNoErrorLogListener();
			try {
				waitUntilThreadsWaiting(schedulerBarrier, 1);

				AlwaysBarrierTestTask task = createAlwaysBarrierTestTask(getName(), true);
				scheduler.addTask(task);

				// Scheduler starts Task
				waitOnBarrier(schedulerBarrier);
				// Scheduler waits for task started
				waitUntilThreadsWaiting(schedulerBarrier, 1);
				// Task committed start
				waitOnBarrier(task.getBarrier());
				// Scheduler updates revision to "task started"
				waitOnBarrier(schedulerBarrier);
				// Scheduler waits for task stopped
				waitUntilThreadsWaiting(schedulerBarrier, 1);
				// Task stops
				waitOnBarrier(task.getBarrier());
				// Task stopped
				waitForEnd(task);
				// Wait for scheduler found problem, task is done
				waitOnBarrier(schedulerBarrier);
				// Wait for scheduler has written problem
				waitUntilThreadsWaiting(schedulerBarrier, 1);

				waitOnBarrier(schedulerBarrier);
				loglistener.assertNoErrorLogged("Task has been successfully completed.");
			} finally {
				loglistener.deactivate();
			}
		} finally {
			stopBarrierScheduler();
		}
	}

	private void waitForEnd(TaskImpl<?> task) {
		ScheduledThread taskThread = scheduler.getEntries().get(task).get().getThread();
		if (taskThread != null) {
			while (taskThread.getState() != State.TERMINATED) {
				try {
					Thread.sleep(10);
				} catch (InterruptedException ex) {
					throw new RuntimeException(ex);
				}
			}
		}
	}

	/**
	 * Waits until the scheduler has started the given tasks.
	 *
	 * <p>
	 * A time budget of a test starts with the runs of its tasks, not with the scheduler start:
	 * Starting the dispatch thread can take longer than the budget on a loaded machine.
	 * </p>
	 */
	private static void waitUntilStarted(ExampleTask... tasks) throws InterruptedException {
		long timeout = System.currentTimeMillis() + START_TIMEOUT;
		for (ExampleTask task : tasks) {
			while (!task.isRunning() && task.getRunTimes() == 0) {
				if (System.currentTimeMillis() > timeout) {
					fail("Task '" + task.getName() + "' has not been started within " + START_TIMEOUT + "ms.");
				}
				Thread.sleep(5);
			}
		}
	}

	private void waitUntilThreadsWaiting(CyclicBarrier barrier, int minNumberWaitingThreads) {
		while (barrier.getNumberWaiting() < minNumberWaitingThreads) {
			try {
				Thread.sleep(100);
			} catch (InterruptedException ex) {
				// ignore
			}
		}
	}

	/**
	 * A {@link Task} {@link Scheduler#addTask(Task) added to the Scheduler} is configured active and
	 * runs.
	 */
	public void testActiveOnAdd() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testActiveOnAdd", schedulerBarrier);
		try {
			AlwaysBarrierTestTask task = createAlwaysBarrierTestTask("testActiveOnAdd");
			scheduler.addTask(task);

			assertTrue(scheduler.isActive(task));
			assertTrue(scheduler.isConfiguredActive(task));
			assertFalse(scheduler.hasActiveOverride(task));
			// Scheduler entering dispatch:
			waitOnBarrier(schedulerBarrier);
			waitForTaskTerminated(task);
		} finally {
			stopBarrierScheduler();
		}
	}

	/**
	 * A {@link Task} {@link Scheduler#addDisabledTask(Task) added 'disabled' to the Scheduler} is
	 * configured inactive and does not run.
	 */
	public void testInactiveOnAddDisabled() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testInactiveOnAddDisabled", schedulerBarrier);
		try {
			AlwaysBarrierTestTask task = createAlwaysBarrierTestTask("testInactiveOnAddDisabled");
			scheduler.addDisabledTask(task);

			assertFalse(scheduler.isActive(task));
			assertFalse(scheduler.isConfiguredActive(task));
			assertFalse(scheduler.hasActiveOverride(task));
			assertSkippedTwoDispatches(schedulerBarrier, 0);
		} finally {
			stopBarrierScheduler();
		}
	}

	/**
	 * {@link Scheduler#deactivate(Task) Deactivate} a configured active {@link Task}: It is no
	 * longer run automatically.
	 */
	public void testDeactivateConfiguredActive() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testDeactivateConfiguredActive", schedulerBarrier);
		AlwaysBarrierTestTask task = createAlwaysBarrierTestTask("testDeactivateConfiguredActive");
		try {
			scheduler.addTask(task);

			scheduler.deactivate(task);
			assertFalse(scheduler.isActive(task));
			assertTrue(scheduler.isConfiguredActive(task));
			assertTrue(scheduler.hasActiveOverride(task));
			assertSkippedTwoDispatches(schedulerBarrier, 0);
		} finally {
			resetAndStop(task);
		}
	}

	/**
	 * {@link Scheduler#activate(Task) Activate} a configured inactive {@link Task}: It is run
	 * automatically.
	 */
	public void testActivateConfiguredInactive() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testActivateConfiguredInactive", schedulerBarrier);
		AlwaysBarrierTestTask task = createAlwaysBarrierTestTask("testActivateConfiguredInactive");
		try {
			scheduler.addDisabledTask(task);

			scheduler.activate(task);
			assertTrue(scheduler.isActive(task));
			assertFalse(scheduler.isConfiguredActive(task));
			assertTrue(scheduler.hasActiveOverride(task));
			// Scheduler entering dispatch:
			waitOnBarrier(schedulerBarrier);
			waitForTaskTerminated(task);
		} finally {
			resetAndStop(task);
		}
	}

	/**
	 * Round-trip: A running {@link Task} is {@link Scheduler#deactivate(Task) deactivated}, not
	 * run, and {@link Scheduler#activate(Task) activated} again, which restores its configured
	 * state and runs it.
	 */
	public void testDeactivateActivate() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testDeactivateActivate", schedulerBarrier);
		AlwaysBarrierTestTask task = createAlwaysBarrierTestTask("testDeactivateActivate");
		try {
			scheduler.addTask(task);

			// Scheduler entering dispatch:
			waitOnBarrier(schedulerBarrier);
			waitForTaskTerminated(task);

			scheduler.deactivate(task);
			assertFalse(scheduler.isActive(task));
			assertSkippedTwoDispatches(schedulerBarrier, 1);

			scheduler.activate(task);
			assertTrue(scheduler.isActive(task));
			// Activating a configured active task is a reset:
			assertFalse(scheduler.hasActiveOverride(task));
			// Scheduler entering dispatch:
			waitOnBarrier(schedulerBarrier);
			waitForTaskTerminated(task);
		} finally {
			resetAndStop(task);
		}
	}

	/**
	 * {@link Scheduler#resetActive(Task)} removes the override: The configured state applies again.
	 */
	public void testResetActive() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testResetActive", schedulerBarrier);
		AlwaysBarrierTestTask task = createAlwaysBarrierTestTask("testResetActive");
		try {
			scheduler.addTask(task);

			scheduler.deactivate(task);
			assertTrue(scheduler.hasActiveOverride(task));
			scheduler.resetActive(task);
			assertFalse(scheduler.hasActiveOverride(task));
			assertTrue(scheduler.isActive(task));
			// Scheduler entering dispatch:
			waitOnBarrier(schedulerBarrier);
			waitForTaskTerminated(task);
		} finally {
			resetAndStop(task);
		}
	}

	/**
	 * An override is dropped, when the configured state of the {@link Task} differs from the one
	 * the override was made against.
	 */
	public void testOverrideDroppedOnConfigurationChange() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testOverrideDroppedOnConfigurationChange", schedulerBarrier);
		String name = "testOverrideDroppedOnConfigurationChange";
		BarrierTestTask task = createNeverBarrierTestTask(name);
		try {
			scheduler.addTask(task);
			scheduler.deactivate(task);
			assertFalse(scheduler.isActive(task));
			assertTrue(scheduler.hasActiveOverride(task));
			scheduler.removeTask(task);

			// The configured state changes to inactive, the override is made against active.
			task = createNeverBarrierTestTask(name);
			scheduler.addDisabledTask(task);
			assertFalse(scheduler.hasActiveOverride(task));
			assertFalse(scheduler.isActive(task));
			scheduler.removeTask(task);

			// The override has been removed: It does not apply, when the configured state changes
			// back.
			task = createNeverBarrierTestTask(name);
			scheduler.addTask(task);
			assertFalse(scheduler.hasActiveOverride(task));
			assertTrue(scheduler.isActive(task));
		} finally {
			resetAndStop(task);
		}
	}

	/**
	 * A {@link Scheduler#removeTask(Task)} while the {@link Task} is being
	 * {@link Task#attachTo(Scheduler) attached} waits for the attaching to complete and detaches
	 * the {@link Task} afterwards.
	 */
	public void testRemoveTaskWaitsForAttach() throws InterruptedException {
		String name = "testRemoveTaskWaitsForAttach";
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier(name, schedulerBarrier);
		AttachHookTestTask task = createAttachHookTestTask(name);
		CountDownLatch attachEntered = new CountDownLatch(1);
		CountDownLatch attachRelease = new CountDownLatch(1);
		task.setAttachHook(() -> {
			attachEntered.countDown();
			awaitLatch(attachRelease);
		});
		AtomicReference<Throwable> attachProblem = new AtomicReference<>();
		AtomicReference<Throwable> removeProblem = new AtomicReference<>();
		AtomicBoolean removeResult = new AtomicBoolean();
		CountDownLatch removed = new CountDownLatch(1);
		Thread attacher = new Thread(() -> {
			try {
				scheduler.addTask(task);
			} catch (Throwable ex) {
				attachProblem.set(ex);
			}
		}, name + "-attach");
		Thread remover = new Thread(() -> {
			try {
				removeResult.set(scheduler.removeTask(task));
			} catch (Throwable ex) {
				removeProblem.set(ex);
			} finally {
				removed.countDown();
			}
		}, name + "-remove");
		try {
			// Scheduler has attached its tasks and waits for dispatching, so addTask() attaches.
			waitUntilThreadsWaiting(schedulerBarrier, 1);

			attacher.start();
			assertTrue("Attaching the task did not start.", attachEntered.await(START_TIMEOUT, TimeUnit.MILLISECONDS));

			remover.start();
			// The remover blocks on the lock of the entry that the attaching thread holds.
			waitUntilBlocked(remover);
			assertEquals("Removing must wait for the attaching to complete.", 1, removed.getCount());
			assertNotNull("The task is attached, until the removal completes.", task.getLog());

			attachRelease.countDown();
			attacher.join(START_TIMEOUT);
			remover.join(START_TIMEOUT);
			assertFalse("Attaching did not complete.", attacher.isAlive());
			assertFalse("Removing did not complete.", remover.isAlive());
			assertNull("Attaching failed.", attachProblem.get());
			assertNull("Removing failed.", removeProblem.get());
			assertTrue(removeResult.get());
			assertFalse(scheduler.isKnown(task));
			assertNull("The removed task must be detached.", task.getLog());
		} finally {
			attachRelease.countDown();
			attacher.join(START_TIMEOUT);
			remover.join(START_TIMEOUT);
			resetAndStop(task);
		}
	}

	/**
	 * An entry removed after attaching has begun, but before the {@link Task} is
	 * {@link Task#attachTo(Scheduler) attached}, is not attached at all.
	 * 
	 * <p>
	 * Drives the steps of {@link SchedulerEntry} in the order in which a
	 * {@link Scheduler#removeTask(Task)} interleaves with the attaching in another thread.
	 * </p>
	 */
	public void testRemoveBeforeAttachPreventsAttach() {
		String name = "testRemoveBeforeAttachPreventsAttach";
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier(name, schedulerBarrier);
		AttachHookTestTask task = createAttachHookTestTask(name);
		AtomicBoolean attachCalled = new AtomicBoolean();
		task.setAttachHook(() -> attachCalled.set(true));
		try {
			SchedulerEntry entry = new SchedulerEntry(task, false, true);
			assertTrue(entry.beginAttach());
			assertEquals(SchedulerEntry.Attachment.ATTACHING, entry.getAttachment());

			entry.remove();
			assertTrue(entry.isRemoved());

			entry.completeAttach(scheduler);
			assertFalse("A removed entry must not be attached.", attachCalled.get());
			assertNull(task.getLog());
			assertEquals(SchedulerEntry.Attachment.DETACHED, entry.getAttachment());
			assertFalse("A removed entry must not be attached again.", entry.beginAttach());
		} finally {
			stopBarrierScheduler();
		}
	}

	private static void awaitLatch(CountDownLatch latch) {
		try {
			if (!latch.await(START_TIMEOUT, TimeUnit.MILLISECONDS)) {
				throw new IllegalStateException("Timeout waiting for the test to release the latch.");
			}
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

	/**
	 * Waits until the given {@link Thread} is {@link State#BLOCKED blocked} on a monitor.
	 * 
	 * <p>
	 * Spins on {@link Thread#getState()} for at most {@link #START_TIMEOUT} milliseconds.
	 * </p>
	 */
	private static void waitUntilBlocked(Thread thread) {
		long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(START_TIMEOUT);
		while (thread.getState() != State.BLOCKED) {
			if (!thread.isAlive()) {
				fail("Thread '" + thread.getName() + "' ended instead of blocking.");
			}
			if (System.nanoTime() > deadline) {
				fail("Thread '" + thread.getName() + "' did not block, state: " + thread.getState());
			}
			Thread.onSpinWait();
		}
	}

	/**
	 * A stored block is taken over as override on first read and is deleted then.
	 */
	public void testTakeOverStoredBlock() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testTakeOverStoredBlock", schedulerBarrier);
		BarrierTestTask blocked = createNeverBarrierTestTask("testTakeOverStoredBlock-blocked");
		BarrierTestTask unblocked = createNeverBarrierTestTask("testTakeOverStoredBlock-unblocked");
		BarrierTestTask redundant = createNeverBarrierTestTask("testTakeOverStoredBlock-redundant");
		try {
			storeBlock(blocked.getName(), true);
			storeBlock(unblocked.getName(), false);
			storeBlock(redundant.getName(), false);
			scheduler.addTask(blocked);
			scheduler.addDisabledTask(unblocked);
			scheduler.addTask(redundant);

			assertFalse(scheduler.isActive(blocked));
			assertTrue(scheduler.hasActiveOverride(blocked));
			assertNull(fetchBlock(blocked.getName()));

			assertTrue(scheduler.isActive(unblocked));
			assertTrue(scheduler.hasActiveOverride(unblocked));
			assertNull(fetchBlock(unblocked.getName()));

			// An unblocked, configured active task needs no override.
			assertTrue(scheduler.isActive(redundant));
			assertFalse(scheduler.hasActiveOverride(redundant));
			assertNull(fetchBlock(redundant.getName()));
		} finally {
			resetAndStop(blocked, unblocked, redundant);
		}
	}

	/**
	 * Waits for two dispatches of the scheduler and checks that the number of started tasks is
	 * still the expected one.
	 */
	private void assertSkippedTwoDispatches(CyclicBarrier schedulerBarrier, int expectedStartedTasks) {
		// Scheduler entering dispatch:
		waitOnBarrier(schedulerBarrier);
		// Scheduler skips the task, as it is inactive.
		// Scheduler entering dispatch, again:
		waitOnBarrier(schedulerBarrier);
		// One dispatch is guaranteed to have completed, check that nothing has been started:
		assertEquals(expectedStartedTasks, scheduler.getStartedTasks());
	}

	/**
	 * Stops the scheduler and then removes the active state overrides of the given tasks.
	 *
	 * <p>
	 * The scheduler is stopped first: Resetting a configured active task wakes the scheduler, which
	 * would otherwise start the task in its last round, so that the task would still run into the
	 * next test.
	 * </p>
	 */
	private void resetAndStop(Task... tasks) {
		stopBarrierScheduler(tasks);
	}

	/**
	 * Stores a block of the task with the given name in the format the {@link Scheduler} takes
	 * over.
	 * 
	 * @param blocked
	 *        Whether the task is blocked, <code>null</code> to remove the block.
	 */
	private static void storeBlock(String taskName, Boolean blocked) {
		dbProperties().setProperty(blockPropertyName(taskName), blocked == null ? null : blocked.toString());
	}

	private static String fetchBlock(String taskName) {
		return dbProperties().getProperty(blockPropertyName(taskName));
	}

	private static String blockPropertyName(String taskName) {
		return Scheduler.class.getName() + "." + taskName;
	}

	private static DBProperties dbProperties() {
		return new DBProperties(ConnectionPoolRegistry.getDefaultConnectionPool());
	}

	private void waitForTaskTerminated(BarrierTestTask task) {
		// Task starts:
		waitOnBarrier(task.getBarrier());
		// Task is finished:
		waitOnBarrier(task.getBarrier());
		// Wait for termination of task
		waitForEnd(task);
	}

	public void testForceRun() {
		CyclicBarrier startWaitBarrier = new CyclicBarrier(2);
		CyclicBarrier endWaitBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testForceRun", startWaitBarrier, endWaitBarrier);
		waitOnBarrier(startWaitBarrier);
		try {
			BarrierTestTask task = createNeverBarrierTestTask("testForceRun");
			scheduler.addTask(task);
			assertForceRun(task);
		} finally {
			stopBarrierScheduler();
		}
	}

	public void testForceRunWithDisabledTask() {
		CyclicBarrier startWaitBarrier = new CyclicBarrier(2);
		CyclicBarrier endWaitBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testForceRunWithDisabledTask", startWaitBarrier, endWaitBarrier);
		waitOnBarrier(startWaitBarrier);
		try {
			BarrierTestTask task = createNeverBarrierTestTask("testForceRunWithDisabledTask");
			scheduler.addDisabledTask(task);
			assertForceRun(task);
		} finally {
			stopBarrierScheduler();
		}
	}

	private void assertForceRun(BarrierTestTask task) {
		assertSchedulerStartsNothing();

		scheduler.startTask(task);
		assertSchedulerStartsTask(task);
		assertSchedulerStartsNothing();

		scheduler.startTask(task);
		assertSchedulerStartsTask(task);
		assertSchedulerStartsNothing();
	}

	public void testForceRunWithDeactivatedTask() {
		CyclicBarrier startWaitBarrier = new CyclicBarrier(2);
		CyclicBarrier endWaitBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testForceRunWithDeactivatedTask", startWaitBarrier, endWaitBarrier);
		waitOnBarrier(startWaitBarrier);
		BarrierTestTask task = createNeverBarrierTestTask("testForceRunWithDeactivatedTask");
		try {
			scheduler.addTask(task);
			scheduler.deactivate(task);
			// Inactive tasks are started manually like active ones:
			assertForceRun(task);
		} finally {
			resetAndStop(task);
		}
	}

	/**
	 * {@link Scheduler#startTask(Task) Starting a task manually} starts it right away, not after
	 * the polling interval of an idle scheduler.
	 */
	public void testStartTaskImmediately() throws InterruptedException {
		createIdleScheduler("testStartTaskImmediately");
		BarrierTestTask task = createNeverBarrierTestTask("testStartTaskImmediately");
		scheduler.addTask(task);

		scheduler.startTask(task);
		// Fails with a timeout, if the task starts only in the next regular round:
		waitForTaskTerminated(task);
	}

	/**
	 * The cluster lock of a {@link Task} that runs once in the cluster is cleared right after its
	 * run, not after the polling interval of an idle scheduler.
	 */
	public void testClusterLockClearedAfterRun() throws InterruptedException {
		createIdleScheduler("testClusterLockClearedAfterRun");
		BarrierTestTask task = createNeverClusterGlobalTask("testClusterLockClearedAfterRun");
		scheduler.addTask(task);
		TaskLogWrapper log = (TaskLogWrapper) task.getLog();
		CountDownLatch runProcessed = new CountDownLatch(1);

		scheduler.startTask(task);
		// Task starts:
		waitOnBarrier(task.getBarrier());
		assertTrue(isClusterLockSet(log));
		scheduler.runAfterTaskDone(task, runProcessed::countDown);
		// Task finishes:
		waitOnBarrier(task.getBarrier());

		assertTrue("The end of the run has not been processed in time.",
			runProcessed.await(BARRIER_TIMEOUT, TimeUnit.MILLISECONDS));
		assertFalse(isClusterLockSet(log));
	}

	/**
	 * An {@link InstructableTestTask} configured to {@link InstructableTestTask.Config#isWriteLogFile()
	 * write a log file} records the log file of its run, which contains the progress of the run.
	 */
	public void testInstructableTestTaskWritesLogFile() throws InterruptedException, IOException {
		createIdleScheduler("testInstructableTestTaskWritesLogFile");
		@SuppressWarnings({ "rawtypes", "unchecked" })
		InstructableTestTask.Config taskConfig = TypedConfiguration.newConfigItem(InstructableTestTask.Config.class);
		taskConfig.setImplementationClass(InstructableTestTask.class);
		taskConfig.setName("testInstructableTestTaskWritesLogFile");
		taskConfig.update(taskConfig.descriptor().getProperty(InstructableTestTask.Config.WRITE_LOG_FILE),
			Boolean.TRUE);
		Task task = (Task) getInstantiationContext().getInstance(taskConfig);
		scheduler.addTask(task);
		CountDownLatch runProcessed = new CountDownLatch(1);

		scheduler.runAfterTaskDone(task, runProcessed::countDown);
		scheduler.startTask(task);

		assertTrue("The run has not ended in time.", runProcessed.await(BARRIER_TIMEOUT, TimeUnit.MILLISECONDS));
		File logFile = task.getLog().getLastResult().getLogFile();
		assertNotNull("No log file recorded.", logFile);
		try {
			String content = new String(Files.readAllBytes(logFile.toPath()), StandardCharsets.UTF_8);
			assertTrue(content, content.contains("Finished."));
		} finally {
			logFile.delete();
		}
	}

	/**
	 * The result and the duration of each run are measured, and the delay of its start.
	 */
	public void testMetrics() throws InterruptedException {
		SimpleMeterRegistry metrics = new SimpleMeterRegistry();
		Metrics.addRegistry(metrics);
		try {
			createIdleScheduler(getName());
			long delay = 5000;
			CallbackTestTask failing = createCallbackTask(getName() + "Failing", null);
			failing.setCallback(t -> {
				throw new ExpectedFailure("Failing run.");
			});
			runMeasured(failing, System.currentTimeMillis() - delay);
			CallbackTestTask successful = createCallbackTask(getName() + "Successful", null);
			successful.setCallback(t -> sleep(50));
			runMeasured(successful, System.currentTimeMillis());

			assertEquals(1, runs(metrics, failing, ResultType.ERROR).count());
			assertEquals(0, metrics.find(Scheduler.TASK_RUNS_METRIC)
				.tags(Scheduler.TASK_TAG, failing.getName(), Scheduler.RESULT_TAG, "success").timers().size());
			Timer failingDelay =
				metrics.get(Scheduler.TASK_DELAY_METRIC).tag(Scheduler.TASK_TAG, failing.getName()).timer();
			assertEquals(1, failingDelay.count());
			assertTrue(failingDelay.totalTime(TimeUnit.MILLISECONDS) >= delay);

			Timer success = runs(metrics, successful, ResultType.SUCCESS);
			assertEquals(1, success.count());
			assertTrue(success.totalTime(TimeUnit.MILLISECONDS) >= 40);
		} finally {
			Metrics.removeRegistry(metrics);
			metrics.close();
		}
	}

	private void runMeasured(CallbackTestTask task, long plannedStart) throws InterruptedException {
		CountDownLatch runProcessed = new CountDownLatch(1);
		scheduler.runAfterTaskDone(task, runProcessed::countDown);
		task.forceRun(plannedStart);
		scheduler.addTask(task);
		assertTrue("The run has not ended in time.", runProcessed.await(START_TIMEOUT, TimeUnit.MILLISECONDS));
	}

	private static Timer runs(MeterRegistry metrics, Task task, ResultType result) {
		return metrics.get(Scheduler.TASK_RUNS_METRIC)
			.tags(Scheduler.TASK_TAG, task.getName(), Scheduler.RESULT_TAG, result.name().toLowerCase(Locale.ROOT))
			.timer();
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

	/**
	 * A task is started at its date, not at the end of the polling interval.
	 */
	public void testStartOnTime() throws InterruptedException {
		createIdleScheduler(getName());
		waitUntilIdle();
		long date = System.currentTimeMillis() + 300;
		AtomicLong start = new AtomicLong();
		CallbackTestTask task = createCallbackTask(getName(), onceAt(date));
		task.setCallback(t -> start.set(System.currentTimeMillis()));
		scheduler.addTask(task);

		waitForRuns(task, 1);
		assertTrue("Started too early.", start.get() == 0 || start.get() >= date);
		waitUntilIdle();
		assertEquals(1, task.getRuns());
	}

	/**
	 * A task added while the scheduler is waiting is started right away, if it is due.
	 */
	public void testStartOfAddedTask() throws InterruptedException {
		createIdleScheduler(getName());
		waitUntilIdle();
		AlwaysBarrierTestTask task = createAlwaysBarrierTestTask(getName());
		scheduler.addTask(task);

		waitForTaskTerminated(task);
	}

	/**
	 * A task whose date comes after the end of a suspension is started on time.
	 */
	public void testStartAfterResume() throws InterruptedException {
		createIdleScheduler(getName());
		scheduler.suspend();
		waitUntilIdle();
		CallbackTestTask missed = createCallbackTask(getName() + "Missed", onceAt(System.currentTimeMillis() + 100));
		CallbackTestTask task = createCallbackTask(getName(), onceAt(System.currentTimeMillis() + 1000));
		scheduler.addTask(missed);
		scheduler.addTask(task);
		waitUntilIdle();
		int rounds = scheduler.getRounds();
		Thread.sleep(200);
		assertTrue("A date during the suspension must not keep the scheduler busy.",
			scheduler.getRounds() - rounds <= MAX_IDLE_ROUNDS);

		scheduler.resume();
		waitForRuns(task, 1);
		assertEquals("A schedule missed during the suspension is skipped.", 0, missed.getRuns());
	}

	/**
	 * A due task waiting for the end of another one starts, when that one has ended. Until then, the
	 * scheduler is idle.
	 */
	public void testStartWhenSlotIsFree() throws InterruptedException {
		scheduler = TestingScheduler.newStartedScheduler(getName(), LONG_POLLING_INTERVAL, LONG_POLLING_INTERVAL, 1000, 1);
		scheduler.awaitThreadInitialized(START_TIMEOUT);
		CountDownLatch end = new CountDownLatch(1);
		CallbackTestTask first = createCallbackTask(getName() + "First", null);
		first.setCallback(t -> awaitLatch(end));
		CallbackTestTask second = createCallbackTask(getName() + "Second", onceAt(System.currentTimeMillis() + 200));
		try {
			scheduler.addTask(first);
			scheduler.startTask(first);
			waitForRuns(first, 1);
			scheduler.addTask(second);

			assertIdle();
			assertEquals(0, second.getRuns());
		} finally {
			end.countDown();
		}
		waitForRuns(second, 1);
	}

	/**
	 * A failed start is repeated after the {@link SchedulerConfig#getWaitAfterFailTime() configured
	 * time}, although the polling interval is much longer.
	 */
	public void testStartRepeatedAfterFailure() throws InterruptedException {
		createSchedulerWithFailTime(300);
		waitUntilIdle();
		FailingStartTask task = createTask(getName(), FailingStartTask.class, onceAt(System.currentTimeMillis() + 100));
		task.failStarts(2);
		long begin = System.nanoTime();
		int rounds = scheduler.getRounds();
		scheduler.addTask(task);

		waitForRuns(task, 1);
		assertTrue("The scheduler must wait after each failure.",
			System.nanoTime() - begin >= TimeUnit.MILLISECONDS.toNanos(600));
		assertTrue("The scheduler must not be busy between the attempts.",
			scheduler.getRounds() - rounds <= MAX_IDLE_ROUNDS);
	}

	/**
	 * An inactive task that is due all the time does not keep the scheduler busy, and starts at once
	 * when it is activated.
	 */
	public void testInactiveTaskWithoutPause() throws InterruptedException {
		createIdleScheduler(getName());
		CallbackTestTask task = createCallbackTask(getName(), TaskTestUtil.newAlwaysSchedule());
		try {
			scheduler.addDisabledTask(task);
			assertIdle();
			assertEquals(0, task.getRuns());

			scheduler.activate(task);
			waitForRuns(task, 1);
		} finally {
			stopAndJoin(task);
		}
	}

	/**
	 * A task that is activated, while the scheduler is just skipping it as inactive, starts at once.
	 */
	public void testActivateWhileSkipped() throws InterruptedException {
		createIdleScheduler(getName());
		HookTestTask task = createTask(getName(), HookTestTask.class, TaskTestUtil.newAlwaysSchedule());
		CountDownLatch skipped = new CountDownLatch(1);
		// The scheduler has found the task inactive, when it calculates the date following the skipped one.
		task.setCalculationHook(scheduler.getSchedulerThread(), () -> {
			scheduler.activate(task);
			skipped.countDown();
		});
		try {
			scheduler.addDisabledTask(task);
			assertTrue("The task was not skipped.", skipped.await(START_TIMEOUT, TimeUnit.MILLISECONDS));
			waitForRuns(task, 1);
		} finally {
			stopAndJoin(task);
		}
	}

	/**
	 * After a scheduler has been stopped, another one can run a task with the same name. Both tasks
	 * have the same persistent log.
	 */
	public void testSameNameInNextScheduler() throws InterruptedException {
		createIdleScheduler(getName());
		BarrierTestTask first = createHourlyClusterGlobalTask(getName());
		scheduler.addTask(first);
		TaskLogWrapper log = (TaskLogWrapper) first.getLog();
		stopAndJoin();

		createIdleScheduler(getName());
		BarrierTestTask second = createHourlyClusterGlobalTask(getName());
		scheduler.addTask(second);
		assertSame(log, second.getLog());
	}

	/**
	 * A task that is started manually, while its previous manual start is just failing, starts at
	 * once.
	 */
	public void testManualStartWhileStartFails() throws InterruptedException {
		createIdleScheduler(getName());
		FailingStartTask task = createTask(getName(), FailingStartTask.class, null);
		scheduler.addTask(task);
		task.failStarts(1);
		task.setFailureHook(() -> scheduler.startTask(task));

		scheduler.startTask(task);
		waitForRuns(task, 1);
	}

	/**
	 * A task that is started manually in the very millisecond, in which the scheduler has found it
	 * inactive, starts at once.
	 */
	public void testManualStartWhileSkipped() throws InterruptedException {
		createIdleScheduler(getName());
		// The clock stands still, so that a start after any delay would never happen.
		scheduler.accelCal = calendar(11, 0);
		CallbackTestTask task = createCallbackTask(getName(), onceAt(calendar(11, 0).getTimeInMillis()));
		task.setClock(scheduler::now);
		scheduler.setAfterActiveCheckHook(() -> scheduler.startTask(task));
		scheduler.addDisabledTask(task);

		waitForRuns(task, 1);
		waitUntilIdle();
		assertEquals("The inactive task is started only manually.", 1, task.getRuns());
	}

	/**
	 * A manual start that is requested during the calculation of the next schedule is not replaced
	 * by the calculated one.
	 */
	public void testManualStartDuringCalculation() throws ConfigurationException {
		CallbackTestTask task = createCallbackTask(getName(),
			TypedConfiguration.createConfigItemForImplementationClass(HookSchedule.class));
		long start = calendar(11, 0).getTimeInMillis();
		HookSchedule.HOOK.set(() -> task.forceRun(start));

		assertEquals(start, task.calcNextShed(calendar(10, 0).getTimeInMillis()));
		assertEquals(start, task.getNextShed());
	}

	/**
	 * Resuming the scheduler skips the schedules missed during the suspension, but not a manual
	 * start.
	 */
	public void testManualStartWhileSuspended() throws InterruptedException {
		createIdleScheduler(getName());
		scheduler.accelCal = calendar(11, 0);
		CallbackTestTask task = createCallbackTask(getName(), null);
		task.setClock(scheduler::now);
		scheduler.addTask(task);
		scheduler.suspend();
		scheduler.startTask(task);
		waitUntilIdle();
		assertEquals(0, task.getRuns());

		scheduler.accelCal = calendar(11, 5);
		scheduler.resume();
		waitForRuns(task, 1);
	}

	/**
	 * A manual start is executed, even if another cluster node has run the task after the request.
	 */
	public void testManualStartDespiteLaterRunOfOtherNode() throws InterruptedException {
		createIdleScheduler(getName());
		BarrierTestTask task = createHourlyClusterGlobalTask(getName());
		scheduler.addTask(task);
		Date otherRun = new Date(System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(30));
		Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
		try {
			TaskResultWrapper result = ((TaskLogWrapper) task.getLog()).createTaskResult(ResultType.SUCCESS,
				ResultType.SUCCESS.getMessageI18N(), otherRun, otherRun, null);
			result.tHandle().setAttributeValue(TaskResultWrapper.PROPERTY_CLUSTER_NAME, OTHER_NODE);
			tx.commit();
		} finally {
			tx.rollback();
		}

		scheduler.startTask(task);
		waitForTaskTerminated(task);
	}

	/**
	 * A task is not started before it is completely {@link Task#attachTo(Scheduler) attached} by the
	 * thread adding it. Until then, it may have no {@link Task#getLog() log}.
	 */
	public void testNoStartBeforeAttached() throws InterruptedException {
		createIdleScheduler(getName());
		AttachHookTestTask task = createAttachHookTestTask(getName());
		CountDownLatch attachEntered = new CountDownLatch(1);
		CountDownLatch attachRelease = new CountDownLatch(1);
		task.setAttachHook(() -> {
			attachEntered.countDown();
			awaitLatch(attachRelease);
		});
		Thread attacher = new Thread(() -> scheduler.addTask(task), getName() + "-attach");
		attacher.start();
		try {
			assertTrue("Attaching the task did not start.", attachEntered.await(START_TIMEOUT, TimeUnit.MILLISECONDS));
			int rounds = scheduler.getRounds();
			scheduler.startTask(task);
			CallbackTestTask other = createCallbackTask(getName() + "Other", null);
			scheduler.addTask(other);
			scheduler.startTask(other);
			waitForRuns(other, 1);
			waitUntilIdle();
			assertTrue(scheduler.getRounds() > rounds);
			assertEquals("Only the other task is started.", 1, scheduler.getStartedTasks());
		} finally {
			attachRelease.countDown();
			attacher.join(START_TIMEOUT);
		}
		waitForTaskTerminated(task);
	}

	/**
	 * Wake-ups of the scheduler do not postpone the check of its plan.
	 */
	public void testPlanCheckedDespiteFrequentRounds() throws InterruptedException {
		scheduler = TestingScheduler.newStartedScheduler(getName(), 1000, 5000, 1000, 10);
		scheduler.awaitThreadInitialized(START_TIMEOUT);
		scheduler.accelCal = calendar(10, 45);
		CallbackTestTask hourly = createCallbackTask(getName() + "Hourly", hourly());
		scheduler.addTask(hourly);
		assertEquals(calendar(11, 0).getTimeInMillis(), hourly.getNextShed());
		CallbackTestTask frequent = createCallbackTask(getName(), null);
		scheduler.addTask(frequent);

		scheduler.accelCal = calendar(8, 45);
		long timeout = System.currentTimeMillis() + START_TIMEOUT;
		while (hourly.getNextShed() != calendar(9, 0).getTimeInMillis()) {
			assertTrue("The plan has not been checked.", System.currentTimeMillis() < timeout);
			scheduler.startTask(frequent);
			Thread.sleep(20);
		}
	}

	/**
	 * A task running too long is signaled to stop when its time is over, not at the end of the
	 * polling interval.
	 */
	public void testStopSignalOnTime() throws InterruptedException {
		scheduler = TestingScheduler.newStartedScheduler(getName(), LONG_POLLING_INTERVAL, 300, LONG_POLLING_INTERVAL, 1);
		scheduler.awaitThreadInitialized(START_TIMEOUT);
		CallbackTestTask task = createCallbackTask(getName(), null);
		AtomicBoolean stopped = new AtomicBoolean();
		AtomicLong runTime = new AtomicLong();
		task.setCallback(t -> {
			long begin = System.nanoTime();
			stopped.set(awaitStopSignal(t));
			runTime.set(System.nanoTime() - begin);
		});
		scheduler.addTask(task);
		CountDownLatch runProcessed = new CountDownLatch(1);
		scheduler.runAfterTaskDone(task, runProcessed::countDown);
		scheduler.startTask(task);

		assertTrue(runProcessed.await(2 * START_TIMEOUT, TimeUnit.MILLISECONDS));
		assertTrue("The task has not been signaled to stop.", stopped.get());
		assertTrue("The task has been signaled too early.", runTime.get() >= TimeUnit.MILLISECONDS.toNanos(200));
	}

	/**
	 * While a task does not react to its stop signal, others are started. The task is reported once,
	 * after the {@link SchedulerConfig#getTimeToKill() time to react} has ended.
	 */
	public void testStartWhileTaskIgnoresStopSignal() throws InterruptedException {
		scheduler = TestingScheduler.newStartedScheduler(getName(), LONG_POLLING_INTERVAL, 200, 1500, 2);
		scheduler.awaitThreadInitialized(START_TIMEOUT);
		CountDownLatch end = new CountDownLatch(1);
		CountDownLatch signaled = new CountDownLatch(1);
		CallbackTestTask stubborn = createCallbackTask(getName() + "Stubborn", null);
		stubborn.setCallback(t -> {
			if (awaitStopSignal(t)) {
				signaled.countDown();
			}
			awaitLatch(end);
		});
		CallbackTestTask other = createCallbackTask(getName() + "Other", null);
		CollectingLogListener errors = new CollectingLogListener(AssertNoErrorLogListener.ERROR_AND_ABOVE, true);
		try {
			scheduler.addTask(stubborn);
			scheduler.addTask(other);
			scheduler.startTask(stubborn);
			assertTrue("No stop signal.", signaled.await(START_TIMEOUT, TimeUnit.MILLISECONDS));

			scheduler.startTask(other);
			waitForRuns(other, 1);
			assertEquals("The other task must not wait for the end of the time to react.",
				0, countErrors(errors, stubborn));

			long timeout = System.currentTimeMillis() + START_TIMEOUT;
			while (countErrors(errors, stubborn) == 0) {
				assertTrue("The task ignoring the signal is not reported.", System.currentTimeMillis() < timeout);
				Thread.sleep(10);
			}
			assertIdle();
			assertEquals("The task must be reported once.", 1, countErrors(errors, stubborn));
		} finally {
			errors.deactivate();
			end.countDown();
		}
	}

	private static long countErrors(CollectingLogListener errors, Task task) {
		return errors.getLogEntries().stream().filter(entry -> entry.getMessage().contains(task.getName())).count();
	}

	/** Polls for the stop signal, so that the wait does not depend on the reaction to the signal. */
	private static boolean awaitStopSignal(Task task) {
		long timeout = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(START_TIMEOUT);
		while (!task.shouldStop()) {
			if (System.nanoTime() > timeout) {
				return false;
			}
			try {
				Thread.sleep(5);
			} catch (InterruptedException ex) {
				throw new RuntimeException(ex);
			}
		}
		return true;
	}

	private void createSchedulerWithFailTime(long waitAfterFailTime) throws InterruptedException {
		TestingSchedulerConfig config = TestingScheduler.createSchedulerConfiguration(
			getName(), LONG_POLLING_INTERVAL, 5000, 1000, 1000);
		config.update(config.descriptor().getProperty("wait-after-fail-time"), Long.valueOf(waitAfterFailTime));
		scheduler = TestingScheduler.createAndStartScheduler(config);
		scheduler.awaitThreadInitialized(START_TIMEOUT);
	}

	/** Waits until the dispatch thread has no work left and waits for the next date. */
	private void waitUntilIdle() throws InterruptedException {
		long timeout = System.currentTimeMillis() + START_TIMEOUT;
		int rounds;
		do {
			assertTrue("The scheduler does not become idle.", System.currentTimeMillis() < timeout);
			rounds = scheduler.getRounds();
			Thread.sleep(50);
		} while (rounds != scheduler.getRounds() || scheduler.getSchedulerThread().getState() != State.TIMED_WAITING);
	}

	private void assertIdle() throws InterruptedException {
		int rounds = scheduler.getRounds();
		Thread.sleep(OBSERVATION_TIME);
		int additionalRounds = scheduler.getRounds() - rounds;
		assertTrue("The scheduler is busy: " + additionalRounds + " rounds.", additionalRounds <= MAX_IDLE_ROUNDS);
	}

	private static void waitForRuns(CallbackTestTask task, int runs) throws InterruptedException {
		long timeout = System.currentTimeMillis() + START_TIMEOUT;
		while (task.getRuns() < runs) {
			assertTrue("Task '" + task.getName() + "' has not been started.", System.currentTimeMillis() < timeout);
			Thread.sleep(5);
		}
	}

	private static CallbackTestTask createCallbackTask(String name,
			PolymorphicConfiguration<? extends SchedulingAlgorithm> schedule) {
		return createTask(name, CallbackTestTask.class, schedule);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static <T extends CallbackTestTask> T createTask(String name, Class<T> type,
			PolymorphicConfiguration<? extends SchedulingAlgorithm> schedule) {
		CallbackTestTask.Config config = TypedConfiguration.newConfigItem(CallbackTestTask.Config.class);
		config.setImplementationClass(type);
		config.setName(name);
		TaskTestUtil.setSchedulingAlgorithm(config, schedule);
		return type.cast(getInstantiationContext().getInstance(config));
	}

	private static OnceSchedule.Config<?> onceAt(long date) {
		OnceSchedule.Config<?> schedule = TypedConfiguration.newConfigItem(OnceSchedule.Config.class);
		schedule.update(schedule.descriptor().getProperty(OnceSchedule.Config.TIME), new Date(date));
		return schedule;
	}

	/**
	 * {@link CallbackTestTask} whose start fails.
	 */
	public static class FailingStartTask extends CallbackTestTask {

		private final AtomicInteger _failingStarts = new AtomicInteger();

		private final AtomicReference<Runnable> _failureHook = new AtomicReference<>();

		/**
		 * Creates a {@link FailingStartTask} from configuration.
		 */
		@CalledByReflection
		public FailingStartTask(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		/** Lets the given number of following starts fail. */
		public void failStarts(int count) {
			_failingStarts.set(count);
		}

		/** Sets code that runs once during the next failing start. */
		public void setFailureHook(Runnable hook) {
			_failureHook.set(hook);
		}

		@Override
		public boolean needsMaintenanceMode() {
			if (_failingStarts.getAndUpdate(count -> Math.max(0, count - 1)) > 0) {
				Runnable hook = _failureHook.getAndSet(null);
				if (hook != null) {
					hook.run();
				}
				throw new IllegalStateException("Simulated failure of a start.");
			}
			return super.needsMaintenanceMode();
		}

	}

	/**
	 * {@link SchedulingAlgorithm} without a schedule that runs code during its calculation.
	 */
	public static class HookSchedule extends NeverSchedule {

		/** Code that runs once during the next calculation. */
		static final AtomicReference<Runnable> HOOK = new AtomicReference<>();

		/** Creates a {@link HookSchedule}. */
		public HookSchedule() {
			super();
		}

		@Override
		public long nextSchedule(long notBefore, long lastSchedule) {
			Runnable hook = HOOK.getAndSet(null);
			if (hook != null) {
				hook.run();
			}
			return super.nextSchedule(notBefore, lastSchedule);
		}

	}

	/**
	 * {@link CallbackTestTask} that runs code before the calculation of its next schedule.
	 */
	public static class HookTestTask extends CallbackTestTask {

		private volatile Thread _hookThread;

		private final AtomicReference<Runnable> _calculationHook = new AtomicReference<>();

		/**
		 * Creates a {@link HookTestTask} from configuration.
		 */
		@CalledByReflection
		public HookTestTask(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		/** Sets code that runs once before the next calculation in the given thread. */
		public void setCalculationHook(Thread thread, Runnable hook) {
			_calculationHook.set(hook);
			_hookThread = thread;
		}

		@Override
		public long calcNextShed(long notBefore) {
			if (Thread.currentThread() == _hookThread) {
				Runnable hook = _calculationHook.getAndSet(null);
				if (hook != null) {
					hook.run();
				}
			}
			return super.calcNextShed(notBefore);
		}

	}

	private static boolean isClusterLockSet(TaskLogWrapper log) {
		// See the cluster lock changes committed by other threads.
		try {
			HistoryUtils.updateSessionRevision();
		} catch (MergeConflictException ex) {
			throw new KnowledgeBaseRuntimeException(ex);
		}
		return log.isClusterLockSet();
	}

	/**
	 * Creates a started {@link TestingScheduler} that waits for {@link #LONG_POLLING_INTERVAL}
	 * between its regular rounds, and has attached its tasks.
	 */
	private void createIdleScheduler(String name) throws InterruptedException {
		scheduler = TestingScheduler.newStartedScheduler(name, LONG_POLLING_INTERVAL, 5000, 1000, 1000);
		scheduler.awaitThreadInitialized(BARRIER_TIMEOUT);
	}

	/**
	 * The cluster lock of a {@link Task} can be {@link Scheduler#releaseClusterLock(Task) released}
	 * only while it is set, and only for a {@link Task} running once in the cluster.
	 */
	public void testReleaseClusterLock() throws KnowledgeBaseException {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier("testReleaseClusterLock", schedulerBarrier);
		try {
			// Scheduler has attached its tasks and waits for dispatching:
			waitUntilThreadsWaiting(schedulerBarrier, 1);

			AlwaysBarrierTestTask localTask = createAlwaysBarrierTestTask("testReleaseClusterLockLocal");
			scheduler.addDisabledTask(localTask);
			assertNull(Scheduler.getClusterLockHolder(localTask));
			assertReleaseClusterLockRefused(localTask);

			AlwaysBarrierTestTask task = createClusterGlobalTask("testReleaseClusterLock", AlwaysBarrierTestTask.class);
			scheduler.addDisabledTask(task);
			TaskLogWrapper log = (TaskLogWrapper) task.getLog();
			assertNull(Scheduler.getClusterLockHolder(task));
			assertReleaseClusterLockRefused(task);

			Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
			try {
				log.setClusterLock();
				tx.commit();
			} finally {
				tx.rollback();
			}
			assertTrue(scheduler.canReleaseClusterLock(task));
			assertNull(scheduler.getClusterLockReleaseProblem(task));
			assertEquals(log.getClusterLockName() + " (" + log.getClusterLockId() + ")",
				Scheduler.getClusterLockHolder(task));

			scheduler.releaseClusterLock(task);
			assertFalse(log.isClusterLockSet());
			assertNull(Scheduler.getClusterLockHolder(task));
			assertReleaseClusterLockRefused(task);
		} finally {
			stopBarrierScheduler();
		}
	}

	/**
	 * The cluster lock of a {@link Task} held by this cluster node for a run in progress here is
	 * not {@link Scheduler#releaseClusterLock(Task) released}; the run releases it when it ends.
	 */
	public void testReleaseClusterLockOfRunningTask() throws MergeConflictException {
		createScheduler("testReleaseClusterLockOfRunningTask", TASK_SLEEP, TASK_TIMEOUT, 1);
		try {
			BarrierTestTask task = createClusterGlobalTask("testReleaseClusterLockOfRunningTask", BarrierTestTask.class);
			scheduler.addTask(task);
			// The scheduler thread attaches the task when it has started:
			long attachTimeout = System.currentTimeMillis() + BARRIER_TIMEOUT;
			while (task.getLog() == null && System.currentTimeMillis() < attachTimeout) {
				Thread.sleep(10);
			}
			TaskLogWrapper log = (TaskLogWrapper) task.getLog();
			assertNotNull("Task not attached to the scheduler.", log);
			scheduler.startTask(task);

			// Task is running and waits for the test:
			waitOnBarrier(task.getBarrier());
			// See the lock the scheduler has committed when starting the run:
			HistoryUtils.updateSessionRevision();
			assertTrue(log.hasClusterLock());
			assertNotNull(Scheduler.getClusterLockHolder(task));
			ResKey problem = assertReleaseClusterLockRefused(task);
			assertEquals(
				com.top_logic.util.sched.I18NConstants.ERROR_CLUSTER_LOCK_TASK_RUNNING_HERE__TASK.fill(task.getName()),
				problem);
			assertTrue("The refused release must leave the lock in place.", log.hasClusterLock());

			// Task ends its run:
			waitOnBarrier(task.getBarrier());
			waitForEnd(task);
			long timeout = System.currentTimeMillis() + BARRIER_TIMEOUT;
			while (log.isClusterLockSet() && System.currentTimeMillis() < timeout) {
				Thread.sleep(10);
				HistoryUtils.updateSessionRevision();
			}
			assertFalse("The run releases the lock when it ends.", log.isClusterLockSet());
			assertEquals(
				com.top_logic.util.sched.I18NConstants.ERROR_CLUSTER_LOCK_NOT_SET__TASK.fill(task.getName()),
				assertReleaseClusterLockRefused(task));
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		} finally {
			stopScheduler();
		}
	}

	/**
	 * A due {@link Task} running once in the cluster is not started, if another node has executed it
	 * for the same due date.
	 */
	public void testRunOfOtherNodeForSameDate() {
		assertClusterRun(calendar(11, 0), calendar(11, 0), false);
		assertClusterRun(calendar(11, 0), calendar(11, 5), false);
	}

	/**
	 * A run before the due date, e.g. one started manually, does not prevent the due run, no matter
	 * how late the due {@link Task} is started.
	 */
	public void testEarlierRunDoesNotReplaceDueRun() {
		assertClusterRun(calendar(10, 30), calendar(11, 0), true);
		assertClusterRun(calendar(10, 30), calendar(11, 5), true);
	}

	/**
	 * A run shortly before the due date does not replace the due run, no matter which node has
	 * executed it.
	 */
	public void testRunShortlyBeforeDate() {
		assertClusterRun(OTHER_NODE, afterEleven(-50), calendar(11, 0), true);
		assertClusterRun(afterEleven(-50), calendar(11, 0), true);
	}

	/**
	 * A run of another node, whose clock is ahead of the one of this node, replaces the due run.
	 */
	public void testRunOfOtherNodeWithClockAhead() {
		assertClusterRun(OTHER_NODE, afterEleven(TimeUnit.SECONDS.toMillis(30)), calendar(11, 0), false);
	}

	/**
	 * A recorded run in the future has been executed before the clock was set back. It does not
	 * prevent the due run.
	 */
	public void testRecordedRunInFuture() {
		assertClusterRun(OTHER_NODE, afterEleven(TimeUnit.MINUTES.toMillis(2)), calendar(11, 0), true);
		assertClusterRun(calendar(14, 0), calendar(11, 0), true);
	}

	/**
	 * A small correction of the clock after a run makes the {@link Scheduler} wait for the next date
	 * without checking its plan all the time.
	 */
	public void testIdleAfterSmallCorrection() throws InterruptedException {
		createIdleScheduler(getName());
		scheduler.accelCal = calendar(11, 0);
		CallbackTestTask task = createCallbackTask(getName(), periodically(5 * 1000));
		task.setClock(scheduler::now);
		scheduler.addTask(task);
		waitForRuns(task, 1);
		waitUntilIdle();

		scheduler.accelCal = afterEleven(TimeUnit.SECONDS.toMillis(-30));
		CallbackTestTask other = createCallbackTask(getName() + "Other", null);
		scheduler.addTask(other);
		scheduler.startTask(other);
		waitForRuns(other, 1);
		assertIdle();
		assertEquals(1, task.getRuns());
		assertEquals(afterEleven(5 * 1000).getTimeInMillis(), task.getNextShed());
	}

	/**
	 * A run in progress on another node replaces the run due at the same time, also in the very
	 * millisecond of the due date.
	 */
	public void testDueWhileRunningOnOtherNode() {
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier(getName(), schedulerBarrier);
		try {
			waitUntilThreadsWaiting(schedulerBarrier, 1);
			scheduler.accelCal = calendar(10, 45);
			BarrierTestTask task = createHourlyClusterGlobalTask(getName());
			scheduler.addTask(task);
			TaskLogWrapper log = (TaskLogWrapper) task.getLog();
			Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
			try {
				log.createTaskResult(ResultType.NOT_FINISHED, ResultType.NOT_FINISHED.getMessageI18N(),
					calendar(10, 50).getTime(), null, null);
				log.tHandle().setAttributeValue(TaskLogWrapper.PROPERTY_CLUSTER_NAME, OTHER_NODE);
				log.tHandle().setAttributeValue(TaskLogWrapper.PROPERTY_CLUSTER_ID, Long.valueOf(4711));
				tx.commit();
			} finally {
				tx.rollback();
			}

			scheduler.accelCal = calendar(11, 0);
			// Scheduler starts dispatching:
			waitOnBarrier(schedulerBarrier);
			// Scheduler has finished dispatching:
			waitUntilThreadsWaiting(schedulerBarrier, 1);

			assertEquals(0, scheduler.getStartedTasks());
			assertEquals(calendar(12, 0).getTimeInMillis(), task.getNextShed());
		} finally {
			stopBarrierScheduler();
		}
	}

	private static Calendar afterEleven(long millis) {
		return CalendarUtil.createCalendar(calendar(11, 0).getTimeInMillis() + millis);
	}

	private void assertClusterRun(Calendar otherRun, Calendar now, boolean expectStart) {
		assertClusterRun(TaskCommon.getCurrentClusterNodeName(), otherRun, now, expectStart);
	}

	/**
	 * Checks a {@link Task} scheduled for each full hour that is due at 11:00.
	 *
	 * @param nodeName
	 *        Name of the cluster node of the last run.
	 * @param otherRun
	 *        Start of the last run that is recorded in the log of the task.
	 * @param now
	 *        The time of the round, in which the task is due.
	 * @param expectStart
	 *        Whether the task must be started in this round.
	 */
	private void assertClusterRun(String nodeName, Calendar otherRun, Calendar now, boolean expectStart) {
		String name = getName() + "-" + nodeName + "-" + otherRun.getTimeInMillis() + "-" + now.getTimeInMillis();
		CyclicBarrier schedulerBarrier = new CyclicBarrier(2);
		createSchedulerWaitingOnBarrier(name, schedulerBarrier);
		try {
			waitUntilThreadsWaiting(schedulerBarrier, 1);

			scheduler.accelCal = calendar(10, 45);
			BarrierTestTask task = createHourlyClusterGlobalTask(name);
			scheduler.addTask(task);
			assertEquals(calendar(11, 0).getTimeInMillis(), task.getNextShed());

			Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
			try {
				TaskResultWrapper result = ((TaskLogWrapper) task.getLog()).createTaskResult(ResultType.SUCCESS,
					ResultType.SUCCESS.getMessageI18N(), otherRun.getTime(), otherRun.getTime(), null);
				result.tHandle().setAttributeValue(TaskResultWrapper.PROPERTY_CLUSTER_NAME, nodeName);
				tx.commit();
			} finally {
				tx.rollback();
			}

			scheduler.accelCal = now;
			// Scheduler starts dispatching:
			waitOnBarrier(schedulerBarrier);
			if (expectStart) {
				waitForTaskTerminated(task);
			}
			// Scheduler has finished dispatching:
			waitUntilThreadsWaiting(schedulerBarrier, 1);

			assertEquals(expectStart ? 1 : 0, scheduler.getStartedTasks());
			if (!expectStart) {
				assertEquals(calendar(12, 0).getTimeInMillis(), task.getNextShed());
			}
		} finally {
			stopBarrierScheduler();
		}
	}

	private static Calendar calendar(int hour, int minute) {
		return CalendarUtil.createCalendar(
			new GregorianCalendar(2000, Calendar.JANUARY, 1, hour, minute).getTimeInMillis());
	}

	private static BarrierTestTask createHourlyClusterGlobalTask(String name) {
		BarrierTestTaskConfig taskConfig = newClusterGlobalTaskConfig(name, BarrierTestTask.class);
		TaskTestUtil.setSchedulingAlgorithm(taskConfig, hourly());
		return getInstantiationContext().getInstance(taskConfig);
	}

	private static DailyPeriodicallySchedule.Config<?> hourly() {
		return periodically(60 * 60 * 1000);
	}

	private static DailyPeriodicallySchedule.Config<?> periodically(int interval) {
		DailyPeriodicallySchedule.Config<?> schedule =
			TypedConfiguration.newConfigItem(DailyPeriodicallySchedule.Config.class);
		schedule.update(schedule.descriptor().getProperty(DailyPeriodicallySchedule.Config.PROPERTY_NAME_INTERVAL),
			Integer.valueOf(interval));
		return schedule;
	}

	private ResKey assertReleaseClusterLockRefused(Task task) {
		assertFalse(scheduler.canReleaseClusterLock(task));
		ResKey problem = scheduler.getClusterLockReleaseProblem(task);
		assertNotNull(problem);
		try {
			scheduler.releaseClusterLock(task);
			fail("Releasing the cluster lock of task '" + task.getName() + "' must be refused.");
		} catch (TopLogicException ex) {
			assertEquals(problem, ex.getErrorKey());
		}
		return problem;
	}

	private void assertSchedulerStartsTask(BarrierTestTask task) {
		int oldStartedTasks = scheduler.getStartedTasks();
		// Scheduler starts dispatching:
		waitOnBarrier(scheduler.getEndWaitBarrier());
		// Scheduler finishes dispatching:
		waitOnBarrier(scheduler.getBarrier());
		waitForTaskTerminated(task);
		assertEquals(oldStartedTasks + 1, scheduler.getStartedTasks());
	}

	private void assertSchedulerStartsNothing() {
		int oldStartedTasks = scheduler.getStartedTasks();
		// Scheduler starts dispatching:
		waitOnBarrier(scheduler.getEndWaitBarrier());
		// Scheduler finishes dispatching:
		waitOnBarrier(scheduler.getBarrier());
		// No tasks have been started:
		assertEquals(oldStartedTasks, scheduler.getStartedTasks());
	}

	private void stopBarrierScheduler(Task... tasksToReset) {
		stopScheduler();
		CyclicBarrier startWaitBarrier = scheduler.getStartWaitBarrier();
		CyclicBarrier endWaitBarrier = scheduler.getEndWaitBarrier();
		if (startWaitBarrier != null) {
			scheduler.setStartWaitBarrier(null);
			assertEquals(2, startWaitBarrier.getParties());
			if (startWaitBarrier.getNumberWaiting() == 1) {
				waitOnBarrier(startWaitBarrier);
			}
			// The scheduler might be waiting, stop that.
			// It might cause an exception in the scheduler thread, but that is okay here.
			startWaitBarrier.reset();
		}
		if (endWaitBarrier != null) {
			scheduler.setEndWaitBarrier(null);
			assertEquals(2, endWaitBarrier.getParties());
			if (endWaitBarrier.getNumberWaiting() == 1) {
				waitOnBarrier(endWaitBarrier);
			}
			// dito
			endWaitBarrier.reset();
		}
		try {
			joinScheduler(tasksToReset);
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

	public static int waitOnBarrier(CyclicBarrier schedulerBarrier) {
		try {
			return schedulerBarrier.await(BARRIER_TIMEOUT, TimeUnit.MILLISECONDS);
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		} catch (BrokenBarrierException ex) {
			throw new RuntimeException(ex);
		} catch (TimeoutException ex) {
			throw new RuntimeException(ex);
		}
	}

	private static AlwaysBarrierTestTask createAlwaysBarrierTestTask(String name) {
		return createAlwaysBarrierTestTask(name, false);
	}

	private static AlwaysBarrierTestTask createAlwaysBarrierTestTask(String name,
			boolean persistent) {
		BarrierTestTask.BarrierTestTaskConfig taskConfig =
			TypedConfiguration.newConfigItem(BarrierTestTask.BarrierTestTaskConfig.class);
		taskConfig.setImplementationClass(AlwaysBarrierTestTask.class);
		taskConfig.setName(name);
		taskConfig.setFirstBarrierTimeout(BARRIER_TIMEOUT);
		taskConfig.setSecondBarrierTimeout(BARRIER_TIMEOUT);
		taskConfig.setPersistent(persistent);
		return (AlwaysBarrierTestTask) getInstantiationContext().getInstance(taskConfig);
	}

	private static <T extends BarrierTestTask> T createClusterGlobalTask(String name, Class<T> type) {
		return type.cast(getInstantiationContext().getInstance(newClusterGlobalTaskConfig(name, type)));
	}

	private static BarrierTestTask createNeverClusterGlobalTask(String name) {
		return createClusterGlobalTask(name, BarrierTestTask.class);
	}

	private static BarrierTestTaskConfig newClusterGlobalTaskConfig(String name,
			Class<? extends BarrierTestTask> type) {
		BarrierTestTaskConfig taskConfig = TypedConfiguration.newConfigItem(BarrierTestTaskConfig.class);
		taskConfig.setImplementationClass(type);
		taskConfig.setName(name);
		taskConfig.setFirstBarrierTimeout(BARRIER_TIMEOUT);
		taskConfig.setSecondBarrierTimeout(BARRIER_TIMEOUT);
		taskConfig.setPersistent(true);
		taskConfig.setNodeLocal(false);
		return taskConfig;
	}

	private static AttachHookTestTask createAttachHookTestTask(String name) {
		BarrierTestTaskConfig taskConfig = TypedConfiguration.newConfigItem(BarrierTestTaskConfig.class);
		taskConfig.setImplementationClass(AttachHookTestTask.class);
		taskConfig.setName(name);
		taskConfig.setFirstBarrierTimeout(BARRIER_TIMEOUT);
		taskConfig.setSecondBarrierTimeout(BARRIER_TIMEOUT);
		return (AttachHookTestTask) getInstantiationContext().getInstance(taskConfig);
	}

	private static BarrierTestTask createNeverBarrierTestTask(String name) {
		BarrierTestTaskConfig taskConfig = TypedConfiguration.newConfigItem(BarrierTestTaskConfig.class);
		taskConfig.setImplementationClass(BarrierTestTask.class);
		taskConfig.setName(name);
		taskConfig.setFirstBarrierTimeout(BARRIER_TIMEOUT);
		taskConfig.setSecondBarrierTimeout(BARRIER_TIMEOUT);
		return getInstantiationContext().getInstance(taskConfig);
	}

	/**
	 * @see #createSchedulerWaitingOnBarrier(String, CyclicBarrier, CyclicBarrier)
	 */
	private void createSchedulerWaitingOnBarrier(String name, CyclicBarrier barrier) {
		createSchedulerWaitingOnBarrier(name, barrier, null);
	}

	/**
	 * Creates a {@link TestingScheduler} which is already started and will wait on the barrier in
	 * {@link Scheduler#dispatch()}.
	 */
	private void createSchedulerWaitingOnBarrier(String name,
			CyclicBarrier startWaitBarrier, CyclicBarrier endWaitBarrier) {
		SchedulerConfig config = TestingScheduler.createSchedulerConfiguration(
			/* thread name: */"Schedulder[" + name + "]",
			/* polling interval: */10,
			/* max task time: */5000,
			/* time before task kill: */1000,
			/* max tasks: */1000);
		scheduler = (TestingScheduler) getInstantiationContext().getInstance(config);
		scheduler.setBarrier(startWaitBarrier);
		scheduler.setEndWaitBarrier(endWaitBarrier);
		scheduler.accessibleStartUp();
	}

	private static InstantiationContext getInstantiationContext() {
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;
	}

    /** 
     * Return the suite of tests to execute.
     */
    public static Test suite () {
		return TestingScheduler.wrapSchedulerDependenciesSetup(TestScheduler.class);
	}

	/**
	 * creates a new {@link TestingScheduler} with the given properties
	 * 
	 * @param name
	 *        Name of the scheduler
	 * @param pollingInterval
	 *        Sleeping time between checks.
	 * @param maxTasktime
	 *        maximum time a task or batch may run until it will be forcefully stopped.
	 * @param maxTask
	 *        Maximum concurrent number of tasks to execute.
	 */
	public void createScheduler(String name, long pollingInterval, long maxTasktime, int maxTask) {
		scheduler = TestingScheduler.newStartedScheduler(name, pollingInterval, maxTasktime, 1000, maxTask);
    }

	/**
	 * The current time, guaranteed to leave enough headroom until the end of the minute for a
	 * {@link LegacySchedulesCommon#ONCE ONCE} task scheduled for the returned
	 * {@link Calendar#HOUR_OF_DAY} and {@link Calendar#MINUTE} to still be dispatched within that
	 * same minute.
	 * <p>
	 * {@link LegacyOnceSchedule} schedules a task for a fixed hour and minute and runs it today only
	 * if the scheduler's first dispatch falls in that exact minute; otherwise the task is postponed
	 * to the next day (and thus never runs during the test). Re-reading the current time right
	 * before scheduling each task -- and waiting out the tail of a minute when it is nearly over --
	 * removes the wall-clock minute-boundary race that made {@link #testTasks()} flaky.
	 * </p>
	 */
	private static Calendar nowWithinStableMinute() throws InterruptedException {
		Calendar now = CalendarUtil.createCalendar();
		int secondsIntoMinute = now.get(Calendar.SECOND);
		int minHeadroomSeconds = 10;
		if (secondsIntoMinute > 60 - minHeadroomSeconds) {
			Thread.sleep((60 - secondsIntoMinute) * 1000L + 100);
			now = CalendarUtil.createCalendar();
		}
		return now;
	}

	private void stopAndJoin(Task... tasksToReset) throws InterruptedException {
		stopScheduler();
		joinScheduler(tasksToReset);
	}

	private void stopScheduler() {
		if (scheduler != null) {
			scheduler.signalStop();
		}
	}
	
	/**
	 * Waits for the end of the stopped scheduler, {@link Scheduler#resetActive(Task) resets} the
	 * given tasks, and removes all tasks.
	 */
	private void joinScheduler(Task... tasksToReset) throws InterruptedException {
		if (scheduler != null) {
			scheduler.getSchedulerThread().join();
			for (Task task : tasksToReset) {
				if (scheduler.isKnown(task)) {
					scheduler.resetActive(task);
				}
			}
			scheduler.removeAllTasks();
			scheduler = null;
		}
	}

}
