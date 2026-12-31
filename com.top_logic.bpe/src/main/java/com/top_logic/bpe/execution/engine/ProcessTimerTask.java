/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.engine;

import java.util.Collection;
import java.util.Date;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.module.ServiceDependency;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.bpe.execution.model.TlBpeExecutionFactory;
import com.top_logic.bpe.execution.model.Token;
import com.top_logic.model.TLStructuredType;
import com.top_logic.util.sched.task.duedate.DueDateTask;

/**
 * Task that continues the running processes when a timer expires.
 *
 * <p>
 * The task starts exactly when the next timer expires. A process that waits at a gateway is checked,
 * when it is changed, and otherwise in the
 * {@link com.top_logic.util.sched.Scheduler.SchedulerConfig#getPollingInterval() safety interval},
 * since the condition may depend on arbitrary data.
 * </p>
 *
 * <p>
 * Without an active {@link ExecutionEngine}, there is nothing to do. Timers that expire in the
 * meantime are processed when it is started.
 * </p>
 *
 * @see ExecutionEngine#getDueDate(Token)
 */
public class ProcessTimerTask<C extends ProcessTimerTask.Config<?>> extends DueDateTask<ProcessExecution, C> {

	/**
	 * Configuration options for {@link ProcessTimerTask}.
	 */
	public interface Config<I extends ProcessTimerTask<?>> extends DueDateTask.Config<I> {

		@Override
		@ClassDefault(ProcessTimerTask.class)
		Class<? extends I> getImplementationClass();

	}

	private final ServiceDependency<ExecutionEngine> _engineDependency = new ServiceDependency<>() {
		@Override
		public void onConnect(ExecutionEngine service) {
			requestSchedule();
		}

		@Override
		public void onDisconnect(ExecutionEngine service) {
			// Checked in each run.
		}
	};

	/**
	 * Creates a {@link ProcessTimerTask} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ProcessTimerTask(InstantiationContext context, C config) {
		super(context, config);
	}

	@Override
	protected void onAttachToScheduler() {
		super.onAttachToScheduler();
		ExecutionEngine.Module.INSTANCE.addServiceDependency(_engineDependency);
	}

	@Override
	protected void onDetachFromScheduler() {
		ExecutionEngine.Module.INSTANCE.removeServiceDependency(_engineDependency);
		super.onDetachFromScheduler();
	}

	/**
	 * A new timer is noticed by the {@link ProcessExecution}: Its {@link Token} becomes one of the
	 * {@link ProcessExecution#getActiveTokens() active tokens}.
	 */
	@Override
	protected Collection<? extends TLStructuredType> getObservedTypes() {
		return isEngineActive() ? List.of(TlBpeExecutionFactory.getProcessExecutionType()) : List.of();
	}

	@Override
	protected Collection<? extends ProcessExecution> getObjects() {
		return isEngineActive() ? ExecutionEngine.getInstance().getAllExecutions() : List.of();
	}

	/**
	 * The earliest date of the tokens that the {@link ExecutionEngine} can process without a user.
	 */
	@Override
	protected Date getDueDate(ProcessExecution execution) {
		if (!isEngineActive()) {
			return null;
		}
		Date result = null;
		for (Token token : ExecutionEngine.getAutomaticTokens(execution)) {
			Date date = ExecutionEngine.getDueDate(token);
			if (date != null && (result == null || date.before(result))) {
				result = date;
			}
		}
		return result;
	}

	@Override
	protected void process(ProcessExecution execution) {
		if (isEngineActive()) {
			ExecutionEngine.getInstance().update(execution);
		}
	}

	private static boolean isEngineActive() {
		return ExecutionEngine.Module.INSTANCE.isActive();
	}

}
