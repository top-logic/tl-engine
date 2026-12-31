/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout;

import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.util.sched.TestingScheduler;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.execution.ExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.sched.layout.table.TaskAccessor;
import com.top_logic.util.sched.task.duedate.EmptyDueDateTask;

/**
 * Test of the executability of {@link ResetTaskPositionCommand}.
 */
@SuppressWarnings("javadoc")
public class TestResetTaskPositionCommand extends BasicTestCase {

	private static final long TIMEOUT = 10_000;

	private TestingScheduler _scheduler;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scheduler = TestingScheduler.createAndStartScheduler(TestingScheduler
			.createSchedulerConfiguration("Scheduler[" + getName() + "]", TIMEOUT * 100, TIMEOUT, 1000, 4));
	}

	@Override
	protected void tearDown() throws Exception {
		_scheduler.stopAndJoin(TIMEOUT);
		super.tearDown();
	}

	private EmptyDueDateTask addTask(boolean rememberPosition) throws InterruptedException {
		EmptyDueDateTask result = EmptyDueDateTask.create(getName() + rememberPosition, rememberPosition);
		_scheduler.addTask(result);
		if (rememberPosition) {
			long timeout = System.currentTimeMillis() + TIMEOUT;
			while (result.getPosition() == null) {
				assertTrue("Timeout.", System.currentTimeMillis() < timeout);
				Thread.sleep(10);
			}
		}
		return result;
	}

	public void testWithPosition() throws Exception {
		EmptyDueDateTask task = addTask(true);
		assertTrue(state(task).isExecutable());
		assertEquals(task.getPosition(), TaskAccessor.INSTANCE.getValue(task, TaskAccessor.POSITION));

		_scheduler.deactivate(task);
		ExecutableState inactive = state(task);
		assertTrue(inactive.isDisabled());
		assertFalse(inactive.isExecutable());
		assertEquals(task.getPositionResetProblem(), inactive.getI18NReasonKey());
	}

	public void testHidden() throws Exception {
		EmptyDueDateTask task = addTask(false);
		assertTrue(state(task).isHidden());
		assertNull(TaskAccessor.INSTANCE.getValue(task, TaskAccessor.POSITION));
		assertTrue(state(null).isHidden());
	}

	private static ExecutableState state(Object model) {
		ResetTaskPositionCommand.Config config = TypedConfiguration.newConfigItem(ResetTaskPositionCommand.Config.class);
		config.update(config.descriptor().getProperty(CommandHandler.Config.ID_PROPERTY),
			ResetTaskPositionCommand.COMMAND_ID);
		return new TestedCommand(config).intrinsicExecutability().isExecutable(null, model, Map.of());
	}

	/** Makes the executability accessible without a component. */
	private static class TestedCommand extends ResetTaskPositionCommand {

		TestedCommand(Config config) {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		}

		@Override
		protected ExecutabilityRule intrinsicExecutability() {
			return super.intrinsicExecutability();
		}
	}

	public static Test suite() {
		return TestingScheduler.wrapSchedulerDependenciesSetup(TestResetTaskPositionCommand.class);
	}

}
