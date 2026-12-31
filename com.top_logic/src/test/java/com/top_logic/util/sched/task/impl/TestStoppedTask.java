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
import test.com.top_logic.util.sched.model.CallbackTestTask.StartPhase;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.TaskState;
import com.top_logic.util.sched.task.composite.CompositeTaskImpl;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * How the run of a {@link TaskImpl} ends whose work ends with an exception after the task was asked to
 * stop.
 */
public class TestStoppedTask extends BasicTestCase {

	private static final long TIMEOUT = 30_000;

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

	/**
	 * A stop while the composite task starts its child keeps the child from doing its work, also if the
	 * child has been run before.
	 */
	public void testStopWhileChildStarts() {
		for (StartPhase phase : StartPhase.values()) {
			CallbackTestTask[] child = new CallbackTestTask[1];
			CompositeTaskImpl<?> composite = composite(child);
			assertStoppedAtStart(phase, composite, composite, child[0]);
		}
	}

	/** The same, if the child belongs to a composite task that is the child of the stopped one. */
	public void testStopWhileNestedChildStarts() {
		for (StartPhase phase : StartPhase.values()) {
			CompositeTaskImpl<?> outer = nested(true);
			CompositeTaskImpl<?> inner = (CompositeTaskImpl<?>) outer.getChildren().get(0);
			assertStoppedAtStart(phase, outer, inner, (CallbackTestTask) inner.getChildren().get(0));
		}
	}

	/** A composite task that must not be stopped completes its children, also as a child itself. */
	public void testStopOfUnstoppableNestedComposite() {
		for (StartPhase phase : StartPhase.values()) {
			CompositeTaskImpl<?> outer = nested(false);
			CallbackTestTask child =
				(CallbackTestTask) ((CompositeTaskImpl<?>) outer.getChildren().get(0)).getChildren().get(0);
			withScheduler(outer, () -> {
				child.setStartCallback(phase, () -> stopInOtherThread(outer));
				start(outer);
				assertEquals(phase.name(), 1, child.getRuns());
				assertEquals(phase.name(), ResultType.SUCCESS, lastResult(child).getResultType());
				assertEquals(phase.name(), ResultType.CANCELED, lastResult(outer).getResultType());
			});
		}
	}

	/** A stop that is written to the log after the run has ended does not leave the task as canceling. */
	public void testStopAfterTheEnd() {
		CallbackTestTask task = TaskTestUtil.initTaskLog((CallbackTestTask) TaskTestUtil.createInstance(config("task")));
		start(task);

		task.getLog().taskCanceling();

		assertEquals(TaskState.INACTIVE, task.getLog().getState());
	}

	private static void assertStoppedAtStart(StartPhase phase, CompositeTaskImpl<?> composite,
			CompositeTaskImpl<?> parent, CallbackTestTask child) {
		withScheduler(composite, () -> {
			start(composite);
			assertEquals(phase.name(), 1, child.getRuns());
			assertEquals(phase.name(), ResultType.SUCCESS, lastResult(composite).getResultType());

			child.setStartCallback(phase, () -> stopInOtherThread(composite));
			start(composite);
			assertEquals("Stopped at " + phase, 1, child.getRuns());
			assertEquals(phase.name(), ResultType.CANCELED, lastResult(parent).getResultType());
			assertEquals(phase.name(), ResultType.CANCELED, lastResult(composite).getResultType());

			start(composite);
			assertEquals("The stop does not affect the next run after " + phase, 2, child.getRuns());
			assertEquals(phase.name(), ResultType.SUCCESS, lastResult(composite).getResultType());
		});
	}

	private static void start(Task task) {
		task.started(System.currentTimeMillis());
		task.run();
	}

	/** Stops the task from another thread, as a user does, and waits until the request has returned. */
	private static void stopInOtherThread(Task task) {
		Thread thread = new Thread(
			() -> ThreadContext.inSystemContext(TestStoppedTask.class, () -> {
				task.signalStop();
			}), TestStoppedTask.class.getSimpleName() + "Stop");
		thread.start();
		try {
			thread.join(TIMEOUT);
		} catch (InterruptedException ex) {
			throw new IllegalStateException(ex);
		}
		assertFalse("The stop request is blocked by the start.", thread.isAlive());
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
		withScheduler(composite, () -> {
			composite.run();

			assertEquals(expected, lastResult(child).getResultType());
			assertEquals(expected, lastResult(composite).getResultType());
		});
	}

	private static void withScheduler(CompositeTaskImpl<?> composite, Runnable test) {
		Scheduler scheduler = Scheduler.getSchedulerInstance();
		scheduler.addTask(composite);
		try {
			test.run();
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

	/** A composite task, whose child is a composite task with one child. */
	private static CompositeTaskImpl<?> nested(boolean innerStoppable) {
		String name = TestStoppedTask.class.getSimpleName();
		CompositeTaskImpl.Config<?> inner = TaskTestUtil.createCompositeTaskImplConfig(name + ".inner");
		inner.update(inner.descriptor().getProperty("stoppable"), Boolean.valueOf(innerStoppable));
		inner.getTasks().add(config("child"));
		CompositeTaskImpl.Config<?> outer = TaskTestUtil.createCompositeTaskImplConfig(name + ".outer");
		outer.getTasks().add(inner);
		return (CompositeTaskImpl<?>) TaskTestUtil.initTaskLog((Task) TaskTestUtil.createInstance(outer));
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
