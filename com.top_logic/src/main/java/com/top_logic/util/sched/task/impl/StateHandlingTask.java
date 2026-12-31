/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.impl;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.composite.CompositeTaskImpl;
import com.top_logic.util.sched.task.impl.StateHandlingTask.Config;
import com.top_logic.util.sched.task.log.TaskLog;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * {@link TaskImpl} that takes care of the code of the task being executed in a system context and
 * storing whether the {@link Task} succeeded or failed.
 * <p>
 * <b>This is the recommended superclass for implementing a new {@link Task},</b> as it takes
 * already care of stuff that is easily forgotten to implement.
 * </p>
 * 
 * @implNote The code of {@link #runHook()} is executed in a
 *           {@link ThreadContext#inSystemContext(Class, com.top_logic.basic.util.ComputationEx2)
 *           system context}.
 * 
 * @author <a href="mailto:Jan Stolzenburg@top-logic.com">Jan Stolzenburg</a>
 */
public abstract class StateHandlingTask<T extends Config<?>> extends TaskImpl<T> {

	/**
	 * Typed configuration for the {@link StateHandlingTask}.
	 * <p>
	 * Empty for now. Introduced as there are only a few implementations of
	 * {@link StateHandlingTask} now, and introducing it later when there are more would be more
	 * work and require a code migration.
	 * </p>
	 */
	public static interface Config<I extends StateHandlingTask<?>> extends TaskImpl.Config<I> {

		// See JavaDoc

	}

	private final T _config;

	/** Used by the typed configuration to instantiate the {@link CompositeTaskImpl}. */
	@CalledByReflection
	public StateHandlingTask(InstantiationContext context, T config) {
		super(context, config);
		_config = config;
	}

	/** Getter for the {@link Config} that was used to instantiate this {@link StateHandlingTask}. */
	protected final T getConfig() {
		return _config;
	}

	@Override
	public final void run() {
		super.run();
		runWithResultProtocol(this::runHook);
	}

	/**
	 * The actual work of the task. Everything else is just management stuff.
	 * <p>
	 * Runs in a
	 * {@link ThreadContext#inSystemContext(Class, com.top_logic.basic.util.ComputationEx2) thread
	 * context}.
	 * </p>
	 * 
	 * <p>
	 * Before this method is called, {@link TaskLog#taskStarted()} is called, and when it returns
	 * {@link TaskLog#taskEnded(ResultType, ResKey)} is called. More precisely: <br/>
	 * When this method returns or throws any {@link Throwable} and the current result is not
	 * {@link ResultType#NOT_FINISHED}, the result is untouched. (The {@link ResultType} cannot be
	 * changed, once it is set.) A {@link Throwable} thrown in that state is logged as error.
	 * </p>
	 * 
	 * <p>
	 * Otherwise:
	 * </p>
	 * <ul>
	 * <li>When the task was asked to stop and this method returns, or throws the cancellation of the
	 * {@link #getCancelScope() scope} of the run, the result is set to
	 * {@link ResultType#CANCELED}.</li>
	 * <li>When this method returns and there are no warnings, the result is set to
	 * {@link ResultType#SUCCESS}.</li>
	 * <li>When this method returns and there are warnings, the result is set to
	 * {@link ResultType#WARNING}.</li>
	 * <li>When this method throws any other {@link Throwable}, the result is set to
	 * {@link ResultType#ERROR}, also if the task was asked to stop.</li>
	 * </ul>
	 * <p>
	 * An implementation that catches failures of its work to report them itself calls
	 * {@link #endIfStopped(Throwable)} first.
	 * </p>
	 * <p>
	 * The thrown exception is only logged if it's a {@link RuntimeException}.
	 * </p>
	 */
	protected abstract void runHook();

}
