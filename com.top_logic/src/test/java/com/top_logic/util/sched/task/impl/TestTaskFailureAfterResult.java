/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.impl;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.util.sched.model.CallbackTestTask;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * Tests that a failure of a {@link StateHandlingTask} does not get lost, when the task has already
 * reported the result of its run.
 */
public class TestTaskFailureAfterResult extends BasicTestCase {

	/**
	 * A task that reports success and fails afterwards (e.g. while releasing a resource) keeps its
	 * result, and the failure is logged.
	 */
	public void testFailureAfterResultIsLogged() {
		IllegalStateException failure = new IllegalStateException("Failure after the result was reported.");
		CallbackTestTask task = newTask();
		task.setCallback(self -> {
			self.getLog().taskEnded(ResultType.SUCCESS, ResultType.SUCCESS.getMessageI18N());
			throw failure;
		});

		CollectingLogListener errors = new CollectingLogListener(AssertNoErrorLogListener.ERROR_AND_ABOVE, true);
		try {
			task.run();
		} finally {
			errors.deactivate();
		}

		assertEquals(ResultType.SUCCESS, task.getLog().getLastResult().getResultType());
		assertLogged(failure, errors.getLogEntries());
	}

	/**
	 * A task failing before it reported a result ends with an error result.
	 */
	public void testFailureWithoutResultEndsWithError() {
		CallbackTestTask task = newTask();
		task.setCallback(self -> {
			throw new IllegalStateException("Failure without a result.");
		});

		task.run();

		assertEquals(ResultType.ERROR, task.getLog().getLastResult().getResultType());
	}

	private static void assertLogged(Throwable failure, List<LogEntry> entries) {
		for (LogEntry entry : entries) {
			if (entry.getException().getElse(null) == failure) {
				return;
			}
		}
		fail("The failure of the task was not logged: " + entries);
	}

	private static CallbackTestTask newTask() {
		CallbackTestTask.Config<?> config = TypedConfiguration.newConfigItem(CallbackTestTask.Config.class);
		config.setName(TestTaskFailureAfterResult.class.getSimpleName());
		return TaskTestUtil.initTaskLog((CallbackTestTask) TaskTestUtil.createInstance(config));
	}

	/**
	 * Suite of the tests.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(new TestSuite(TestTaskFailureAfterResult.class));
	}

}
