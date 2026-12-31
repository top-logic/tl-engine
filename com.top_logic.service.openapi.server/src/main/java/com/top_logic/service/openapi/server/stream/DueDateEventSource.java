/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.providers.ScriptDueDates;
import com.top_logic.model.search.ui.ScriptContextVariables;
import com.top_logic.service.openapi.server.impl.OperationParameterVariables;

/**
 * {@link EventSource} for dates in the data of the application that are reached.
 */
@Label("Due dates")
public class DueDateEventSource extends EventSource<DueDateEventSource.Config> {

	/**
	 * Configuration options for {@link DueDateEventSource}.
	 */
	@TagName("due-dates")
	@DisplayOrder({
		Config.NAME,
		Config.DESCRIPTION,
		Config.OBJECTS,
		Config.DATE,
		Config.CONTENT,
		Config.SCHEMA,
		Config.EXAMPLE,
	})
	public interface Config extends EventSource.Config<DueDateEventSource>, ScriptDueDates.Config {

		@Override
		@ScriptContextVariables(OperationParameterVariables.class)
		Expr getObjects();

		/** Setter for {@link #getObjects()}. */
		void setObjects(Expr value);

		@Override
		@ScriptContextVariables(OperationParameterVariables.class)
		Expr getDate();

		/** Setter for {@link #getDate()}. */
		void setDate(Expr value);

		/**
		 * {@inheritDoc}
		 *
		 * <p>
		 * The argument is the object whose date is reached.
		 * </p>
		 */
		@Override
		Expr getContent();

	}

	private ScriptDueDates _dates;

	/**
	 * Creates a {@link DueDateEventSource} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DueDateEventSource(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	void compile(List<String> parameters, boolean withoutSecurity) {
		super.compile(parameters, withoutSecurity);
		_dates = new ScriptDueDates(getConfig(), withoutSecurity, parameters, name -> null);
		for (TLStructuredType type : _dates.getTypes()) {
			ChangeEventSource.checkHistory(type);
		}
	}

	/**
	 * The objects and dates for a request with the given parameters.
	 */
	ScriptDueDates getDates(Map<String, Object> parameters) {
		return _dates.withValues(parameters::get);
	}

}
