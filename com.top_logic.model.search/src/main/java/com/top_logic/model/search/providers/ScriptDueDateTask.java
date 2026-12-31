/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.Collection;
import java.util.Date;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.script.ScriptImplementation;
import com.top_logic.util.sched.task.duedate.DueDateTask;

/**
 * Task that executes a script for each object whose date is reached.
 *
 * <p>
 * The objects and their dates come from the data of the application. The task starts by itself at the
 * earliest date and needs no schedule. When an object is changed, the start is moved forward, if
 * necessary.
 * </p>
 *
 * <p>
 * All scripts run without checking access rights.
 * </p>
 */
@InApp
@Label("Script at due dates")
public class ScriptDueDateTask<C extends ScriptDueDateTask.Config<?>> extends DueDateTask<TLObject, C> {

	/**
	 * Configuration options for {@link ScriptDueDateTask}.
	 */
	public interface Config<I extends ScriptDueDateTask<?>> extends DueDateTask.Config<I>, ScriptDueDates.Config {

		/** Configuration name for {@link #getAction()}. */
		String ACTION = "action";

		@Override
		@ClassDefault(ScriptDueDateTask.class)
		Class<? extends I> getImplementationClass();

		/**
		 * Function that is called for each object whose date is reached.
		 *
		 * <p>
		 * The function gets the object as single argument, its result is ignored. Each object is
		 * processed in a transaction of its own. If the function fails, e.g. by calling
		 * <code>throw()</code>, its changes are rolled back, and the failure is handled as configured.
		 * </p>
		 */
		@Name(ACTION)
		@Mandatory
		Expr getAction();

	}

	private final ScriptDueDates _dueDates;

	private final QueryExecutor _action;

	/**
	 * Creates a {@link ScriptDueDateTask} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public ScriptDueDateTask(InstantiationContext context, C config) {
		super(context, config);
		// There is no user whose access rights could be checked.
		_dueDates = new ScriptDueDates(config, true);
		_action = ScriptImplementation.compile(config.getAction(), true);
	}

	@Override
	protected Collection<? extends TLStructuredType> getObservedTypes() {
		return _dueDates.getTypes();
	}

	@Override
	protected Collection<? extends TLObject> getObjects() {
		return _dueDates.getObjects();
	}

	@Override
	protected Date getDueDate(TLObject object) {
		return _dueDates.getDueDate(object);
	}

	@Override
	protected void process(TLObject object) {
		_action.execute(object);
	}

}
