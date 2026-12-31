/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.impl;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.RunningModuleSystemSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.util.sched.TestingScheduler;
import test.com.top_logic.util.sched.TestingScheduler.TestingSchedulerConfig;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.composite.CompositeTaskImpl;
import com.top_logic.util.sched.task.log.TaskLogWrapper;
import com.top_logic.util.sched.task.TaskState;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;
import com.top_logic.util.sched.task.schedule.OnStartup;

/**
 * A cluster-wide task with a persistent log that the {@link Scheduler} runs is stopped while its work
 * waits: the wait ends with the cancellation of the scope of the task, and the run is
 * {@link ResultType#CANCELED}.
 */
public class TestStoppedClusterTask extends BasicTestCase {

	private static final long TIMEOUT = 30_000;

	/** Whether a {@link WaitingTask} is stopped before it gets the scope of its run. */
	static final AtomicBoolean STOP_ON_START = new AtomicBoolean();

	/** The work waits, and is stopped then. */
	public void testStopEndsTheWait() throws Exception {
		assertEnd(false, ResultType.CANCELED);
	}

	/** The work fails after its wait was ended by the stop. */
	public void testFailureAfterTheStop() throws Exception {
		assertEnd(true, ResultType.ERROR);
	}

	/** A stop after the scheduler has marked the task as running, and before its thread has started. */
	public void testStopBeforeTheThreadHasStarted() throws Exception {
		String name = TestStoppedClusterTask.class.getSimpleName() + "-start";
		STOP_ON_START.set(true);
		TestingScheduler scheduler = startScheduler(name, config(name, false));
		try {
			WaitingTask task = (WaitingTask) scheduler.getTaskByName(name);
			assertTrue("The task has not ended.", task._ended.await(TIMEOUT, TimeUnit.MILLISECONDS));

			assertEquals("The work was started.", 1, task._waiting.getCount());
			assertEquals(ResultType.CANCELED, currentResult(task).getResultType());
		} finally {
			STOP_ON_START.set(false);
			scheduler.stopAndJoin(TIMEOUT);
		}
	}

	/** The stop of a composite task ends the wait of its child, which has no cluster lock of its own. */
	public void testStopEndsTheWaitOfAChild() throws Exception {
		assertChildStopped("composite", Task::signalStop);
	}

	/**
	 * A stop requested on another cluster node arrives only in the log of the composite task. The child
	 * that checks whether it should stop learns of it.
	 */
	public void testRemoteStopReachesAChild() throws Exception {
		assertChildStopped("remote", composite -> {
			HistoryUtils.updateSessionRevision();
			KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
			try (Transaction tx = kb.beginTransaction()) {
				((TaskLogWrapper) composite.getLog()).setState(TaskState.CANCELING);
				tx.commit();
			}
		});
	}

	private void assertChildStopped(String suffix, Consumer<Task> stop) throws Exception {
		String name = TestStoppedClusterTask.class.getSimpleName() + "-" + suffix;
		WaitingTask.Config<?> childConfig = config(name + "-child", false);
		childConfig.setPolling(suffix.equals("remote"));
		CompositeTaskImpl.Config<?> compositeConfig = TaskTestUtil.createCompositeTaskImplConfig(name);
		compositeConfig.getTasks().add(childConfig);
		TestingScheduler scheduler = startScheduler(name, compositeConfig);
		try {
			CompositeTaskImpl<?> composite = (CompositeTaskImpl<?>) scheduler.getTaskByName(name);
			WaitingTask child = (WaitingTask) composite.getChildren().get(0);
			assertTrue("The task has not started.", child._waiting.await(TIMEOUT, TimeUnit.MILLISECONDS));

			inSystemContext(() -> stop.accept(composite));

			assertTrue("The task has not ended.", child._ended.await(TIMEOUT, TimeUnit.MILLISECONDS));
			assertEquals(ResultType.CANCELED, currentResult(child).getResultType());
		} finally {
			scheduler.stopAndJoin(TIMEOUT);
		}
	}

	private void assertEnd(boolean failing, ResultType expected) throws Exception {
		String name = TestStoppedClusterTask.class.getSimpleName() + "-" + failing;
		TestingScheduler scheduler = startScheduler(name, config(name, failing));
		try {
			WaitingTask task = (WaitingTask) scheduler.getTaskByName(name);
			assertFalse("The task runs once in the cluster.", task.isNodeLocal());
			assertTrue("The task has not started.", task._waiting.await(TIMEOUT, TimeUnit.MILLISECONDS));

			inSystemContext(task::signalStop);

			assertTrue("The task has not ended.", task._ended.await(TIMEOUT, TimeUnit.MILLISECONDS));
			assertEquals(expected, currentResult(task).getResultType());
		} finally {
			scheduler.stopAndJoin(TIMEOUT);
		}
	}

	private static WaitingTask.Config<?> config(String name, boolean failing) {
		WaitingTask.Config<?> result = TypedConfiguration.newConfigItem(WaitingTask.Config.class);
		result.setName(name);
		result.setFailing(failing);
		return result;
	}

	/** Starts a scheduler that runs the given task at once. */
	private static TestingScheduler startScheduler(String name, TaskImpl.Config<?> taskConfig)
			throws ConfigurationException {
		TestingSchedulerConfig config = TestingScheduler.createSchedulerConfiguration("Scheduler[" + name + "]",
			TimeUnit.HOURS.toMillis(1), TIMEOUT, TIMEOUT, 4);
		taskConfig.getSchedules().add(TypedConfiguration.createConfigItemForImplementationClass(OnStartup.class));
		config.getTasks().put(name, taskConfig);

		TestingScheduler[] scheduler = new TestingScheduler[1];
		inSystemContext(() -> scheduler[0] = TestingScheduler.createAndStartScheduler(config));
		return scheduler[0];
	}

	private static TaskResult currentResult(Task task) {
		HistoryUtils.updateSessionRevision();
		TaskResult[] result = new TaskResult[1];
		inSystemContext(() -> result[0] = TaskLogWrapper.getLogForTask(task).getCurrentResult());
		return result[0];
	}

	private static void inSystemContext(Runnable action) {
		ThreadContext.inSystemContext(TestStoppedClusterTask.class, action::run);
	}

	/** Cluster-wide task whose work waits until it is stopped. */
	public static class WaitingTask extends TaskImpl<WaitingTask.Config<?>> {

		/** Configuration options for {@link WaitingTask}. */
		public interface Config<I extends WaitingTask> extends TaskImpl.Config<I> {

			@Override
			@ClassDefault(WaitingTask.class)
			Class<? extends I> getImplementationClass();

			/** Whether the work fails after its wait has ended. */
			boolean isFailing();

			/** @see #isFailing() */
			void setFailing(boolean value);

			/** Whether the work asks repeatedly whether it should stop, instead of waiting for it. */
			boolean isPolling();

			/** @see #isPolling() */
			void setPolling(boolean value);
		}

		final CountDownLatch _waiting = new CountDownLatch(1);

		final CountDownLatch _ended = new CountDownLatch(1);

		private final boolean _failing;

		private final boolean _polling;

		/** Creates a {@link WaitingTask} from configuration. */
		@CalledByReflection
		public WaitingTask(InstantiationContext context, Config<?> config) {
			super(context, config);
			_failing = config.isFailing();
			_polling = config.isPolling();
		}

		@Override
		public void started(long when) {
			if (STOP_ON_START.getAndSet(false)) {
				inSystemContext(this::signalStop);
			}
			super.started(when);
		}

		@Override
		public boolean isNodeLocal() {
			return false;
		}

		@Override
		public void run() {
			super.run();
			try {
				runWithResultProtocol(this::work);
			} finally {
				_ended.countDown();
			}
		}

		private void work() {
			_waiting.countDown();
			if (_polling) {
				long deadline = System.currentTimeMillis() + TIMEOUT;
				while (!shouldStop()) {
					if (System.currentTimeMillis() > deadline) {
						throw new IllegalStateException("The task was not stopped.");
					}
					LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
					HistoryUtils.updateSessionRevision();
				}
				return;
			}
			try {
				CancelScope.sleep(TIMEOUT);
			} catch (InterruptedException ex) {
				throw new IllegalStateException("A stop does not interrupt the thread of the task.", ex);
			} catch (RuntimeException ex) {
				if (_failing) {
					throw new IllegalStateException("Real failure.");
				}
				throw ex;
			}
			throw new IllegalStateException("The task was not stopped.");
		}
	}

	/** Suite of the tests. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(
			RunningModuleSystemSetup.setup(TestStoppedClusterTask.class), Scheduler.Module.INSTANCE));
	}

}
