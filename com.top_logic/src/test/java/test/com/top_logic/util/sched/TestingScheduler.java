/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.util.sched;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.AssertionFailedError;
import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.ReflectionUtils;
import test.com.top_logic.basic.module.RunningModuleSystemSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.util.sched.model.TestScheduler;

import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.merge.MergeConflictException;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.entry.SchedulerEntry;
import com.top_logic.util.sched.entry.SchedulerEntryStorage;
import com.top_logic.util.sched.task.Task;

/**
 * Scheduler for Testing only.
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TestingScheduler extends Scheduler {

	public interface TestingSchedulerConfig extends SchedulerConfig {

		@Override
		@ClassDefault(TestingScheduler.class)
		Class<? extends Scheduler> getImplementationClass();
	}
    
	/** Calendar we use to accelerate Things a bit ;-) */
    public volatile Calendar accelCal;

	private int _startedTasks = 0;

	private final AtomicInteger _rounds = new AtomicInteger();

	private volatile CyclicBarrier _startWaitBarrier;

	private volatile CyclicBarrier _endWaitBarrier;

	private final CountDownLatch _threadInitialized = new CountDownLatch(1);

	private final AtomicReference<Runnable> _beforeStartTasksHook = new AtomicReference<>();

	private final AtomicReference<Runnable> _afterActiveCheckHook = new AtomicReference<>();

	public TestingScheduler(InstantiationContext context, TestingScheduler.TestingSchedulerConfig config) {
    	super(context, config);
    }

	/** @see #getStartWaitBarrier() */
	public CyclicBarrier getBarrier() {
		return getStartWaitBarrier();
	}

	/**
	 * If the barrier is not null, the {@link TestingScheduler} waits on it at the beginning of
	 * {@link #waitForWork()}.
	 */
	public CyclicBarrier getStartWaitBarrier() {
		return _startWaitBarrier;
	}

	/** @see #setStartWaitBarrier(CyclicBarrier) */
	public void setBarrier(CyclicBarrier barrier) {
		setStartWaitBarrier(barrier);
	}

	/**
	 * See: {@link #getStartWaitBarrier()}
	 * <p>
	 * Set to null if the {@link TestingScheduler} should not wait.
	 * </p>
	 */
	public void setStartWaitBarrier(CyclicBarrier barrier) {
		_startWaitBarrier = barrier;
	}

	/**
	 * If the barrier is not null, the {@link TestingScheduler} waits on it at the end of
	 * {@link #waitForWork()}.
	 */
	public CyclicBarrier getEndWaitBarrier() {
		return _endWaitBarrier;
	}

	/**
	 * See: {@link #getEndWaitBarrier()}
	 * <p>
	 * Set to null if the {@link TestingScheduler} should not wait.
	 * </p>
	 */
	public void setEndWaitBarrier(CyclicBarrier barrier) {
		_endWaitBarrier = barrier;
	}

    /**
	 * Overridden to use the accelerated calendar.
     */
    @Override
	public long now() {
    	if (accelCal != null) {
    		return accelCal.getTimeInMillis();
    	}
    	return super.now();
     }

    /**
     * Make function visible for testing.
     */
    @Override
	public void dispatch() {
        super.dispatch();
    }

	@Override
	protected void dispatchWithThreadContext() {
		/* Updates the session revision here: This should actually be unnecessary and a noop,
		 * but by an implementation detail the session revision is lazy created, i.e. on the
		 * first access it is installed and the last revision of the knowledge base. For some
		 * tests it is necessary the the session revision is determined when the sub session is
		 * installed, therefore this method is called because it pins the session revision. */
		try {
			HistoryUtils.updateSessionRevision();
		} catch (MergeConflictException ex) {
			throw new KnowledgeBaseRuntimeException(ex);
		}
		super.dispatchWithThreadContext();
	}

	@Override
	protected void initThreadWithThreadContext() {
		super.initThreadWithThreadContext();
		_threadInitialized.countDown();
	}

	/**
	 * Waits until the dispatch thread has initialized itself, i.e. has attached the tasks known so
	 * far. Tasks added afterwards are attached immediately.
	 * 
	 * @param timeout
	 *        Milliseconds to wait at most.
	 * @throws AssertionFailedError
	 *         If the dispatch thread has not initialized itself within the timeout.
	 */
	public void awaitThreadInitialized(long timeout) throws InterruptedException {
		if (!_threadInitialized.await(timeout, TimeUnit.MILLISECONDS)) {
			throw new AssertionFailedError("Scheduler '" + getName() + "' has not initialized its thread within "
				+ timeout + "ms.");
		}
	}

	@Override
	protected void waitForWork() {
		_rounds.incrementAndGet();
		super.waitForWork();
		CyclicBarrier startWaitBarrier = _startWaitBarrier;
		if (startWaitBarrier != null) {
			TestScheduler.waitOnBarrier(startWaitBarrier);
		}
		CyclicBarrier endWaitBarrier = _endWaitBarrier;
		if (endWaitBarrier != null) {
			TestScheduler.waitOnBarrier(endWaitBarrier);
		}
	}

	/**
	 * Sets code that the dispatch thread runs once in its next round, after it has updated its
	 * session revision and before it looks for the tasks to start.
	 */
	public void setBeforeStartTasksHook(Runnable hook) {
		_beforeStartTasksHook.set(hook);
	}

	@Override
	protected void checkRunning() {
		super.checkRunning();
		Runnable hook = _beforeStartTasksHook.getAndSet(null);
		if (hook != null) {
			hook.run();
		}
	}

	/**
	 * Sets code that the dispatch thread runs once, directly after it has checked whether a task is
	 * active.
	 */
	public void setAfterActiveCheckHook(Runnable hook) {
		_afterActiveCheckHook.set(hook);
	}

	@Override
	protected boolean isActive(SchedulerEntry entry) {
		boolean result = super.isActive(entry);
		if (Thread.currentThread() == getSchedulerThread()) {
			Runnable hook = _afterActiveCheckHook.getAndSet(null);
			if (hook != null) {
				hook.run();
			}
		}
		return result;
	}

	@Override
	protected synchronized void startTask(SchedulerEntry entry) {
		_startedTasks += 1;
		super.startTask(entry);
	}

	/** The number of rounds the dispatch thread has begun, including the one it is waiting in. */
	public int getRounds() {
		return _rounds.get();
	}

	/** The number of times the {@link Scheduler} started a {@link Task}. */
	public synchronized int getStartedTasks() {
		return _startedTasks;
	}

    /**
     * Make function visible for testing.
     */
    public final void accessibleStartUp() {
    	super.startUp();
    }

	/**
	 * Make {@link #shutDown()} visible for testing.
	 */
	public final void accessibleShutDown() {
		super.shutDown();
	}

	@Override
	public SchedulerEntryStorage getEntries() {
		return super.getEntries();
	}

	/**
	 * Stops this scheduler, waits until thread has been stopped and {@link #removeAllTasks()
	 * removes all tasks}.
	 * 
	 * @param timeout
	 *        Expected time in milliseconds which are necessary to stop the scheduler thread. If it
	 *        does not stop within these timeout, an {@link AssertionFailedError} is thrown.
	 */
	public void stopAndJoin(long timeout) throws InterruptedException {
		signalStop();
		Thread schedulerThread = getSchedulerThread();
		schedulerThread.join(timeout);
		if (schedulerThread.isAlive()) {
			throw new AssertionFailedError("Scheduler '" + getName() + "' does not stop within " + timeout + "ms.");
		}
		removeAllTasks();
	}

	/**
	 * Removes all tasks from this stopped scheduler, like its shutdown does.
	 *
	 * <p>
	 * The persistent log of a task belongs to the name of the task. A task that stays attached
	 * would prevent attaching another one with the same name, e.g. in the next test.
	 * </p>
	 */
	public void removeAllTasks() {
		ThreadContext.inSystemContext(TestingScheduler.class, () -> getKnownTopLevelTasks().forEach(this::removeTask));
	}

	/**
	 * Returns the {@link Thread} used by this {@link TestingScheduler}.
	 */
	public Thread getSchedulerThread() {
		return getThread(this);
	}

	/** Reflective access to the scheduler-thread field in the {@link Scheduler}. */
	public static final Thread getThread(Scheduler sc) {
		return (Thread) ReflectionUtils.getValue(sc, "schedulerThread");
	}

	/**
	 * Wrap a setup around the given test class that starts the dependencies of the
	 * {@link Scheduler} needed for tests, but not the {@link Scheduler} itself.
	 * 
	 * <p>
	 * The tests run in a running module system, so that a started {@link Scheduler} dispatches its
	 * tasks.
	 * </p>
	 * 
	 * @see RunningModuleSystemSetup
	 */
	public static Test wrapSchedulerDependenciesSetup(Class<? extends Test> testClass) {
		Test innerSetup = ServiceTestSetup.createSetup(RunningModuleSystemSetup.setup(testClass),
			MaintenanceWindowManager.Module.INSTANCE);
		return KBSetup.getSingleKBTest(innerSetup);
	}

	/**
	 * creates a new {@link TestingScheduler} with the given properties
	 *
	 */
	public static TestingScheduler newStartedScheduler(String name) {
		return newStartedScheduler(name, 10, TestScheduler.TASK_TIMEOUT, 1000*60, 4);
	}

	/**
	 * creates a new {@link TestingScheduler} with the given properties
	 * 
	 * @param name
	 *        Part of the name of the scheduler.
	 * @param pollingInterval
	 *        Sleeping time between checks.
	 * @param maxTasktime
	 *        maximum time a task or batch may run until it will be forcefully stopped.
	 * @param timeToKill
	 *        Default maximum time a {@link Task} may use to react to stop.
	 * @param maxTask
	 *        Maximum concurrent number of tasks to execute.
	 */
	public static TestingScheduler newStartedScheduler(String name, long pollingInterval, long maxTasktime,
			long timeToKill, int maxTask) {
		TestingSchedulerConfig config =
			createSchedulerConfiguration(
				"Schedulder[" + name + "]", pollingInterval, maxTasktime, timeToKill, maxTask);
		return createAndStartScheduler(config);
	}

	/**
	 * Creates a new started {@link TestingScheduler}.
	 * 
	 * @param config
	 *        Configuration of the result.
	 */
	public static TestingScheduler createAndStartScheduler(TestingSchedulerConfig config) {
		DefaultInstantiationContext context = new DefaultInstantiationContext(new AssertProtocol());
		TestingScheduler scheduler = (TestingScheduler) context.getInstance(config);
		try {
			context.checkErrors();
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
		scheduler.accessibleStartUp();
		return scheduler;
	}

	/**
	 * Creates a {@link TestingSchedulerConfig} with given values.
	 * 
	 * @param threadName
	 *        See {@link TestingSchedulerConfig#getThreadName()}.
	 * @param pollingInterval
	 *        See {@link TestingSchedulerConfig#getPollingInterval()}.
	 * @param maxTasktime
	 *        See {@link TestingSchedulerConfig#getMaxTasktime()}.
	 * @param timeToKill
	 *        See {@link TestingSchedulerConfig#getTimeToKill()}.
	 * @param maxTask
	 *        See {@link TestingSchedulerConfig#getMaxTask()}.
	 */
	public static TestingSchedulerConfig createSchedulerConfiguration(String threadName, long pollingInterval,
			long maxTasktime, long timeToKill, int maxTask) {
		Map<String, String> initialValues = new HashMap<>();
		initialValues.put("polling-interval", Long.toString(pollingInterval));
		initialValues.put("max-tasktime", Long.toString(maxTasktime));
		initialValues.put("time-to-kill", Long.toString(timeToKill));
		initialValues.put("max-task", Integer.toString(maxTask));
		initialValues.put("thread-name", threadName);
		try {
			return TypedConfiguration.newConfigItem(TestingSchedulerConfig.class, initialValues.entrySet());
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
	}

}
