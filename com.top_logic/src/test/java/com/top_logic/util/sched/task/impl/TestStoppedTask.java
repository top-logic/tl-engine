/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.impl;

import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.RunningModuleSystemSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.util.sched.model.CallbackTestTask;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.composite.CompositeTaskImpl;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * How the run of a {@link TaskImpl} ends whose work ends with an exception after the task was asked to
 * stop.
 */
public class TestStoppedTask extends BasicTestCase {

	/** The work ends with the cancellation of its scope: the task did what it was asked to. */
	public void testCancellationOfTheScope() {
		TaskResult result = run(task -> {
			task.signalStop();
			task.getCancelScope().checkCancelled();
		});

		assertEquals(ResultType.CANCELED, result.getResultType());
		assertNull("A stop is no failure.", result.getExceptionDump());
	}

	/** A layer of the work has wrapped the cancellation. */
	public void testWrappedCancellation() {
		assertEquals(ResultType.CANCELED, run(task -> {
			task.signalStop();
			throw new IllegalStateException("Step failed.",
				new RuntimeException(new AbortExecutionException("Aborted.", null)));
		}).getResultType());
	}

	/** The cancellation of a scope that uses the exception of {@link java.util.concurrent}. */
	public void testCancellationException() {
		assertEquals(ResultType.CANCELED, run(task -> {
			task.signalStop();
			throw new CancellationException("Cancelled.");
		}).getResultType());
	}

	/** A failure is reported, also if the task was asked to stop before. */
	public void testFailureOfAStoppedTask() {
		TaskResult result = run(task -> {
			task.signalStop();
			throw new IllegalStateException("Real failure.");
		});

		assertEquals(ResultType.ERROR, result.getResultType());
		assertTrue(result.getExceptionDump(), result.getExceptionDump().contains("Real failure."));
	}

	/** Work that was cancelled by something else than a stop of the task has failed. */
	public void testCancellationWithoutStop() {
		TaskResult result = run(task -> {
			CancelScope timeLimit = new CancelScope();
			timeLimit.cancel("It took too long.");
			timeLimit.checkCancelled();
		});

		assertEquals(ResultType.ERROR, result.getResultType());
		assertTrue(result.getExceptionDump(), result.getExceptionDump().contains("It took too long."));
	}

	/** Stopping a composite task stops its child, and both are stopped. */
	public void testStoppedComposite() {
		CallbackTestTask[] child = new CallbackTestTask[1];
		CompositeTaskImpl<?> composite = composite(child);
		child[0].setCallback(task -> {
			composite.signalStop();
			CancelScope.current().checkCancelled();
		});

		assertResults(ResultType.CANCELED, composite, child[0]);
	}

	/** The failure of a child is a failure of the composite task, also if that was asked to stop. */
	public void testFailureInAStoppedComposite() {
		CallbackTestTask[] child = new CallbackTestTask[1];
		CompositeTaskImpl<?> composite = composite(child);
		child[0].setCallback(task -> {
			composite.signalStop();
			throw new IllegalStateException("Real failure.");
		});

		assertResults(ResultType.ERROR, composite, child[0]);
	}

	private static TaskResult run(Consumer<CallbackTestTask> work) {
		CallbackTestTask task = TaskTestUtil.initTaskLog((CallbackTestTask) TaskTestUtil.createInstance(config("task")));
		task.setCallback(work);
		task.run();
		return lastResult(task);
	}

	/**
	 * Runs the composite task and checks how it and its child end.
	 *
	 * <p>
	 * A composite task runs only those children that its scheduler knows to be active.
	 * </p>
	 */
	private static void assertResults(ResultType expected, CompositeTaskImpl<?> composite, Task child) {
		Scheduler scheduler = Scheduler.getSchedulerInstance();
		scheduler.addTask(composite);
		try {
			composite.run();

			assertEquals(expected, lastResult(child).getResultType());
			assertEquals(expected, lastResult(composite).getResultType());
		} finally {
			scheduler.removeTask(composite);
		}
	}

	private static CallbackTestTask.Config<?> config(String name) {
		CallbackTestTask.Config<?> result = TypedConfiguration.newConfigItem(CallbackTestTask.Config.class);
		result.setName(TestStoppedTask.class.getSimpleName() + "." + name);
		return result;
	}

	/** A composite task with one child, which is stored in the given array. */
	private static CompositeTaskImpl<?> composite(CallbackTestTask[] child) {
		CompositeTaskImpl.Config<?> config =
			TaskTestUtil.createCompositeTaskImplConfig(TestStoppedTask.class.getSimpleName() + ".composite");
		config.getTasks().add(config("child"));
		CompositeTaskImpl<?> result =
			(CompositeTaskImpl<?>) TaskTestUtil.initTaskLog((Task) TaskTestUtil.createInstance(config));
		child[0] = (CallbackTestTask) result.getChildren().get(0);
		return result;
	}

	private static TaskResult lastResult(Task task) {
		return task.getLog().getLastResult();
	}

	/** Suite of the tests. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(
			RunningModuleSystemSetup.setup(TestStoppedTask.class), Scheduler.Module.INSTANCE));
	}

}
