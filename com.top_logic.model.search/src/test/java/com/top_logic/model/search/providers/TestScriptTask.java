/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.RunningModuleSystemSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.model.ModelService;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * How the run of a {@link ScriptTask} ends that is stopped while its script waits.
 */
public class TestScriptTask extends BasicTestCase {

	private static final long TIMEOUT = TimeUnit.SECONDS.toMillis(30);

	private static final String WAIT = "sleep(" + TIMEOUT + ")";

	/** The stop ends the script, and the run is canceled. */
	public void testStop() throws Exception {
		TaskResult result = runAndCancel(WAIT, true);

		assertEquals(ResultType.CANCELED, result.getResultType());
		assertNull("A stop is no failure.", result.getExceptionDump());
	}

	/** An error of the script is reported, also if the task was stopped before. */
	public void testFailureOfAStoppedTask() throws Exception {
		TaskResult result = runAndCancel("try(" + WAIT + ", e -> throw('Real failure.'))", true);

		assertEquals("The severity of throw().", ResultType.WARNING, result.getResultType());
		assertTrue(result.getExceptionDump(), result.getExceptionDump().contains("Real failure."));
	}

	/** A script that was cancelled by something else than a stop of the task has failed. */
	public void testCancellationWithoutStop() throws Exception {
		assertEquals(ResultType.ERROR, runAndCancel(WAIT, false).getResultType());
	}

	/**
	 * Runs the script in a task on a thread of its own, and cancels it there while it runs.
	 *
	 * @param stop
	 *        Whether to stop the task. Otherwise, another scope that the thread is bound to is cancelled.
	 */
	private static TaskResult runAndCancel(String script, boolean stop) throws Exception {
		ScriptTask.Config<?> config = TypedConfiguration.newConfigItem(ScriptTask.Config.class);
		config.setName("TestScriptTask");
		config.update(config.descriptor().getProperty("node-local"), Boolean.TRUE);
		config.update(config.descriptor().getProperty("script"), ExprFormat.INSTANCE.getValue("script", script));
		ScriptTask<?> task = TaskTestUtil.initTaskLog((ScriptTask<?>) TaskTestUtil.createInstance(config));

		CancelScope scope = stop ? task.getCancelScope() : new CancelScope();
		Thread runner = new Thread(() -> {
			try (ThreadLocalBinding<CancelScope>.Handle handle = CancelScope.bind(scope)) {
				task.run();
			}
		}, "TestScriptTask");
		runner.start();
		long limit = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT);
		while (runner.getState() != Thread.State.TIMED_WAITING || task.getLog().getCurrentResult() == null) {
			assertTrue("The script does not wait.", runner.isAlive() && System.nanoTime() < limit);
			Thread.sleep(5);
		}

		if (stop) {
			task.signalStop();
		} else {
			scope.cancel("It took too long.");
		}

		runner.join(TIMEOUT);
		assertFalse("The task did not end.", runner.isAlive());
		return task.getLog().getCurrentResult();
	}

	/** Suite of the tests. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(
			RunningModuleSystemSetup.setup(TestScriptTask.class), SearchBuilder.Module.INSTANCE,
			ModelService.Module.INSTANCE));
	}

}
