/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.Date;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.util.sched.TestingScheduler;

import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.sched.task.duedate.EmptyDueDateTask;

/**
 * Test of the functions of {@link SchedulerFunctions} about the position of a task.
 */
@SuppressWarnings("javadoc")
public class TestSchedulerFunctions extends BasicTestCase {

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

	public void testReset() throws Exception {
		EmptyDueDateTask task = addTask(true);
		assertTrue(SchedulerFunctions.positionRemembered(task));
		assertEquals(task.getPosition(), SchedulerFunctions.position(task));
		assertNull(SchedulerFunctions.positionResetProblem(task));

		Date before = new Date(SchedulerFunctions.position(task).getTime() - 1000);
		SchedulerFunctions.resetPosition(task, before);
		assertFalse(SchedulerFunctions.position(task).before(before));

		try {
			SchedulerFunctions.resetPosition(task, null);
			fail("Missing time.");
		} catch (TopLogicException ex) {
			// Expected.
		}

		_scheduler.deactivate(task);
		assertEquals(task.getPositionResetProblem(), SchedulerFunctions.positionResetProblem(task));
		assertNotNull(SchedulerFunctions.positionResetProblem(task));
	}

	public void testWithoutPosition() throws Exception {
		EmptyDueDateTask task = addTask(false);
		assertFalse(SchedulerFunctions.positionRemembered(task));
		assertNull(SchedulerFunctions.position(task));
		assertNull("The command is not displayed.", SchedulerFunctions.positionResetProblem(task));

		assertFalse(SchedulerFunctions.positionRemembered(null));
		assertNull(SchedulerFunctions.position(null));
		assertNull(SchedulerFunctions.positionResetProblem(null));
	}

	public static Test suite() {
		return TestingScheduler.wrapSchedulerDependenciesSetup(TestSchedulerFunctions.class);
	}

}
