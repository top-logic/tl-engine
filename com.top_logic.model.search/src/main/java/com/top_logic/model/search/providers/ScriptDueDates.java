/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.duedate.DueDateSource;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.interpreter.ResultTypes;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.script.ScriptImplementation;
import com.top_logic.util.model.ModelService;

/**
 * {@link DueDateSource} whose objects and dates are determined by <i>TL-Script</i> expressions.
 *
 * <p>
 * The expressions can use additional variables, whose values the owner provides.
 * </p>
 */
public class ScriptDueDates implements DueDateSource<TLObject> {

	/**
	 * Configuration of the expressions, to be inherited by the configuration of the owner.
	 */
	@Abstract
	public interface Config extends ConfigurationItem {

		/** Configuration name for {@link #getObjects()}. */
		String OBJECTS = "objects";

		/** Configuration name for {@link #getDate()}. */
		String DATE = "date";

		/**
		 * Expression without arguments delivering the objects that may have a date.
		 *
		 * <p>
		 * This is a preselection, e.g. <code>all(`my.module:Order`)</code>. Whether there is something to
		 * do for an object should be decided by the date.
		 * </p>
		 */
		@Name(OBJECTS)
		@Mandatory
		Expr getObjects();

		/**
		 * Function delivering the date, at which something has to be done for the object given as
		 * argument.
		 *
		 * <p>
		 * If there is nothing to do, the result must be empty. A date without time is reached at 0:00 in
		 * the time zone of the application. The function is also called for former versions of the
		 * object, therefore it should only read values of the object.
		 * </p>
		 */
		@Name(DATE)
		@Mandatory
		Expr getDate();

	}

	private final QueryExecutor _objects;

	private final QueryExecutor _date;

	private final List<String> _variables;

	private final Function<String, ?> _values;

	private volatile Set<TLStructuredType> _foundTypes = Set.of();

	/**
	 * Creates {@link ScriptDueDates} without additional variables.
	 *
	 * @param config
	 *        The expressions.
	 * @param withoutSecurity
	 *        Whether the expressions are evaluated without checking the access rights of the current
	 *        user.
	 */
	public ScriptDueDates(Config config, boolean withoutSecurity) {
		this(config, withoutSecurity, List.of(), name -> null);
	}

	/**
	 * Creates {@link ScriptDueDates}.
	 *
	 * @param config
	 *        The expressions.
	 * @param withoutSecurity
	 *        Whether the expressions are evaluated without checking the access rights of the current
	 *        user.
	 * @param variables
	 *        The names of the variables that both expressions can use without declaring them.
	 * @param values
	 *        Delivers the current value of the variable with the given name. Called for each
	 *        evaluation.
	 */
	public ScriptDueDates(Config config, boolean withoutSecurity, List<String> variables,
			Function<String, ?> values) {
		_variables = List.copyOf(variables);
		_values = values;
		_objects = compile(config.getObjects(), withoutSecurity);
		_date = compile(config.getDate(), withoutSecurity);
	}

	private ScriptDueDates(ScriptDueDates original, Function<String, ?> values) {
		_variables = original._variables;
		_values = values;
		_objects = original._objects;
		_date = original._date;
	}

	/**
	 * The same expressions with other values of the variables.
	 *
	 * <p>
	 * The expressions are not compiled again. The result can be used independently of this instance.
	 * </p>
	 *
	 * @param values
	 *        Delivers the current value of the variable with the given name. Called for each
	 *        evaluation.
	 */
	public ScriptDueDates withValues(Function<String, ?> values) {
		return new ScriptDueDates(this, values);
	}

	private QueryExecutor compile(Expr expr, boolean withoutSecurity) {
		return ScriptImplementation.compile(Expr.Define.withVariables(_variables, expr), withoutSecurity);
	}

	/**
	 * The types of the objects that {@link #getObjects()} can deliver.
	 *
	 * <p>
	 * These are the types that result from the expression, and those of the objects found by the last
	 * evaluation. A type that does not result from the expression is therefore missing, as long as
	 * there are no objects of it.
	 * </p>
	 */
	public Collection<TLStructuredType> getTypes() {
		Set<TLStructuredType> result = new LinkedHashSet<>(
			ResultTypes.of(ModelService.getApplicationModel(), _objects.getSearch()));
		result.addAll(_foundTypes);
		return result;
	}

	@Override
	public Collection<TLObject> getObjects() {
		Set<TLObject> result = new LinkedHashSet<>();
		Set<TLStructuredType> types = new LinkedHashSet<>();
		for (Object element : SearchExpression.asCollection(_objects.executeWith(arguments()))) {
			TLObject object = SearchExpression.asTLObject(_objects.getSearch(), element);
			if (object != null) {
				result.add(object);
				types.add(object.tType());
			}
		}
		_foundTypes = types;
		return result;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * For a user who must not read the date, the object has none.
	 * </p>
	 */
	@Override
	public Date getDueDate(TLObject object) {
		SearchExpression search = _date.getSearch();
		Object date = search.asSingleElement(_date.executeWithOr(arguments(object), null));
		return date == null ? null : search.asDate(date);
	}

	private Args arguments(Object... arguments) {
		List<Object> result = new ArrayList<>();
		for (String variable : _variables) {
			result.add(SearchExpression.normalizeValue(_values.apply(variable)));
		}
		result.addAll(List.of(arguments));
		return Args.some(result.toArray());
	}

}
