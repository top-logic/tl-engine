/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.impl;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.RunningModuleSystemSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.util.sched.TestingScheduler;
import test.com.top_logic.util.sched.TestingScheduler.TestingSchedulerConfig;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.task.log.TaskLogWrapper;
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

	/** The work waits, and is stopped then. */
	public void testStopEndsTheWait() throws Exception {
		assertEnd(false, ResultType.CANCELED);
	}

	/** The work fails after its wait was ended by the stop. */
	public void testFailureAfterTheStop() throws Exception {
		assertEnd(true, ResultType.ERROR);
	}

	private void assertEnd(boolean failing, ResultType expected) throws Exception {
		String name = TestStoppedClusterTask.class.getSimpleName() + "-" + failing;
		TestingSchedulerConfig config = TestingScheduler.createSchedulerConfiguration("Scheduler[" + name + "]",
			TimeUnit.HOURS.toMillis(1), TIMEOUT, TIMEOUT, 4);
		WaitingTask.Config<?> taskConfig = TypedConfiguration.newConfigItem(WaitingTask.Config.class);
		taskConfig.setName(name);
		taskConfig.getSchedules().add(TypedConfiguration.createConfigItemForImplementationClass(OnStartup.class));
		taskConfig.setFailing(failing);
		config.getTasks().put(name, taskConfig);

		TestingScheduler[] scheduler = new TestingScheduler[1];
		inSystemContext(() -> scheduler[0] = TestingScheduler.createAndStartScheduler(config));
		try {
			WaitingTask task = (WaitingTask) scheduler[0].getTaskByName(name);
			assertFalse("The task runs once in the cluster.", task.isNodeLocal());
			assertTrue("The task has not started.", task._waiting.await(TIMEOUT, TimeUnit.MILLISECONDS));

			inSystemContext(task::signalStop);

			assertTrue("The task has not ended.", task._ended.await(TIMEOUT, TimeUnit.MILLISECONDS));
			HistoryUtils.updateSessionRevision();
			TaskResult[] result = new TaskResult[1];
			inSystemContext(() -> result[0] = TaskLogWrapper.getLogForTask(task).getCurrentResult());
			assertEquals(expected, result[0].getResultType());
		} finally {
			scheduler[0].stopAndJoin(TIMEOUT);
		}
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
		}

		final CountDownLatch _waiting = new CountDownLatch(1);

		final CountDownLatch _ended = new CountDownLatch(1);

		private final boolean _failing;

		/** Creates a {@link WaitingTask} from configuration. */
		@CalledByReflection
		public WaitingTask(InstantiationContext context, Config<?> config) {
			super(context, config);
			_failing = config.isFailing();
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
