/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.util;

import java.util.concurrent.atomic.AtomicInteger;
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
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.LockService;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.sched.task.TaskState;
import com.top_logic.util.sched.task.log.TaskLog;
import com.top_logic.util.sched.task.log.TaskLogWrapper;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * Tests the coordination of the cluster nodes and the results of a {@link TokenBasedTask}.
 */
@SuppressWarnings("javadoc")
public class TestTokenBasedTask extends BasicTestCase {

	/** Operation defined in the configuration of the test. */
	private static final String LOCK_OPERATION = "testTokenBasedTask";

	private static final long TIMEOUT = 20_000;

	/**
	 * {@link TokenBasedTask} doing the work given by the test.
	 */
	public static class TestTask extends TokenBasedTask<TestTask.Config<?>> {

		public interface Config<I extends TestTask> extends TokenBasedTask.Config<I> {

			@Override
			@ClassDefault(TestTask.class)
			Class<? extends I> getImplementationClass();

			boolean isPersistent();

			void setPersistent(boolean value);

		}

		private final boolean _persistent;

		private final AtomicInteger _runs = new AtomicInteger();

		private volatile BooleanSupplier _work = () -> true;

		private volatile String _lockOperation = LOCK_OPERATION;

		@CalledByReflection
		public TestTask(InstantiationContext context, Config<?> config) {
			super(context, config);
			_persistent = config.isPersistent();
		}

		@Override
		protected boolean perform() {
			_runs.incrementAndGet();
			return _work.getAsBoolean();
		}

		@Override
		protected String getLockOperation() {
			return _lockOperation;
		}

		@Override
		public boolean isPersistent() {
			return _persistent;
		}

	}

	/**
	 * Task that decides nothing about the coordination of the nodes.
	 */
	public static class DefaultTask extends TokenBasedTask<TokenBasedTask.Config<?>> {

		@CalledByReflection
		public DefaultTask(InstantiationContext context, TokenBasedTask.Config<?> config) {
			super(context, config);
		}

		@Override
		protected boolean perform() {
			return true;
		}

		@Override
		protected String getLockOperation() {
			return LOCK_OPERATION;
		}

	}

	private TestingScheduler _scheduler;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scheduler = TestingScheduler.newStartedScheduler(getName());
		_scheduler.awaitThreadInitialized(TIMEOUT);
	}

	@Override
	protected void tearDown() throws Exception {
		_scheduler.stopAndJoin(TIMEOUT);
		super.tearDown();
	}

	/** Without a persistent log, the task runs on each node. */
	public void testNodeLocalByDefault() throws Exception {
		DefaultTask task = (DefaultTask) TaskTestUtil
			.createInstance(TypedConfiguration.createConfigItemForImplementationClass(DefaultTask.class));
		assertFalse(task.isPersistent());
		assertTrue(task.isNodeLocal());
	}

	public void testSuccess() throws Exception {
		assertSuccess(false, true);
		assertSuccess(true, true);
	}

	/** The result is written, also if the changes of the work are not committed. */
	public void testNothingToCommit() throws Exception {
		assertSuccess(false, false);
		assertSuccess(true, false);
	}

	private void assertSuccess(boolean persistent, boolean commit) throws Exception {
		TestTask task = createTask(persistent);
		task._work = () -> commit;
		TaskResult result = run(task);
		assertEquals(ResultType.SUCCESS, result.getResultType());
		assertEquals(1, task._runs.get());
	}

	public void testFailure() throws Exception {
		for (boolean persistent : new boolean[] { false, true }) {
			TestTask task = createTask(persistent);
			task._work = () -> {
				throw new IllegalStateException("Simulated failure of the work.");
			};
			assertEquals(ResultType.ERROR, run(task).getResultType());
		}
	}

	/** A run, whose lock is held by someone else, ends with a result that is not an error. */
	public void testLockHeldByOther() throws Exception {
		Lock lock = LockService.getInstance().createLock(LOCK_OPERATION, (Object) null);
		lock.lock();
		try {
			for (boolean persistent : new boolean[] { false, true }) {
				TestTask task = createTask(persistent);
				TaskResult result = run(task);
				assertEquals(ResultType.SUCCESS, result.getResultType());
				assertEquals(ResKey.encode(I18NConstants.TASK_SKIPPED_LOCK_HELD), ResKey.encode(result.getMessage()));
				assertEquals(0, task._runs.get());
			}
		} finally {
			lock.unlock();
		}
	}

	/** A lock that cannot be requested is an error. */
	public void testLockRequestFails() throws Exception {
		TestTask task = createTask(false);
		task._lockOperation = null;
		assertEquals(ResultType.ERROR, run(task).getResultType());
		assertEquals(0, task._runs.get());
	}

	/** A persistent task does not run, while another node holds its cluster lock. */
	public void testClusterLock() throws Exception {
		TestTask.Config<?> config = createConfig(true);
		TaskTestUtil.setSchedulingAlgorithm(config, TaskTestUtil.newAlwaysSchedule());
		TestTask task = createTask(config);
		assertFalse(task.isNodeLocal());
		TaskLogWrapper log = TaskLogWrapper.getLogForTask(task);
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			log.tHandle().setAttributeValue(TaskLogWrapper.PROPERTY_CLUSTER_NAME, "otherNode");
			log.tHandle().setAttributeValue(TaskLogWrapper.PROPERTY_CLUSTER_ID, Long.valueOf(4711));
			tx.commit();
		}
		_scheduler.addTask(task);
		int rounds = _scheduler.getRounds() + 5;
		waitFor(() -> _scheduler.getRounds() >= rounds);
		assertEquals(0, task._runs.get());
		assertNull(log.getLastResult());
	}

	private TaskResult run(TestTask task) throws Exception {
		_scheduler.addTask(task);
		_scheduler.startTask(task);
		waitFor(() -> {
			TaskLog log = task.getLog();
			return log != null && log.getCurrentResult() != null && log.getState() == TaskState.INACTIVE
				&& _scheduler.getNumRunningTasks() == 0;
		});
		return task.getLog().getLastResult();
	}

	private static void waitFor(BooleanSupplier condition) throws Exception {
		long timeout = System.currentTimeMillis() + TIMEOUT;
		while (true) {
			HistoryUtils.updateSessionRevision();
			if (condition.getAsBoolean()) {
				return;
			}
			assertTrue("Timeout.", System.currentTimeMillis() < timeout);
			Thread.sleep(10);
		}
	}

	private TestTask createTask(boolean persistent) {
		TestTask task = createTask(createConfig(persistent));
		assertEquals(!persistent, task.isNodeLocal());
		return task;
	}

	private TestTask.Config<?> createConfig(boolean persistent) {
		TestTask.Config<?> config = TypedConfiguration.newConfigItem(TestTask.Config.class);
		config.setName(getName() + "-" + persistent);
		config.setPersistent(persistent);
		return config;
	}

	private static TestTask createTask(TestTask.Config<?> config) {
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/** The test suite. */
	public static Test suite() {
		Test test = RunningModuleSystemSetup.setup(TestTokenBasedTask.class);
		test = ServiceTestSetup.createSetup(test, MaintenanceWindowManager.Module.INSTANCE,
			PersonManager.Module.INSTANCE, LockService.Module.INSTANCE);
		String customConfig = CustomPropertiesDecorator.createFileName(TestTokenBasedTask.class);
		test = TestUtils.doNotMerge(new CustomPropertiesSetup(test, customConfig, true));
		return KBSetup.getSingleKBTest(test);
	}

}
