/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.table.FilterState;
import com.top_logic.table.filter.BooleanFilterState;
import com.top_logic.table.filter.OptionsFilterState;
import com.top_logic.table.filter.RangeFilterState;
import com.top_logic.table.filter.TextFilterState;
import com.top_logic.table.filter.TextMatchMode;

/**
 * A declared filter criterion whose value expressions are compiled, ready to be evaluated into the
 * {@link FilterState} the criterion selects.
 *
 * <p>
 * A criterion is declared once and applies to every session, while the values it selects by are
 * computed per session and per input: the expressions are therefore compiled when the declaration is
 * read, and evaluated whenever the table is built or one of its inputs changes. The arguments of an
 * evaluation are the input values of the table, in the order the table declares its inputs - the
 * same arguments its rows are computed from.
 * </p>
 *
 * @see FilterStateConfig The declaration this is compiled from.
 */
@FunctionalInterface
public interface FilterStateTemplate {

	/**
	 * The {@link FilterState} this criterion selects for the given input values.
	 *
	 * <p>
	 * An {@link FilterState#isEmpty() empty} state is the answer to values that select nothing,
	 * which leaves the column unfiltered rather than being an error: an input nothing is selected in
	 * yields no criterion.
	 * </p>
	 *
	 * @param inputs
	 *        The values of the inputs of the table.
	 */
	FilterState evaluate(InputValues inputs);

	/**
	 * Creates the value functions of the given declaration.
	 *
	 * @param context
	 *        The context creating the configured functions.
	 * @param config
	 *        The declaration of the criterion.
	 */
	static FilterStateTemplate compile(InstantiationContext context, FilterStateConfig config) {
		if (config instanceof FilterStateConfig.TextConfig text) {
			InputFunction pattern = context.getInstance(text.getPattern());
			boolean caseSensitive = text.getCaseSensitive();
			TextMatchMode mode = text.getRegexp() ? TextMatchMode.REGEXP : TextMatchMode.CONTAINS;
			boolean wholeField = text.getWholeField();
			return inputs -> new TextFilterState(SearchExpression.asString(pattern.compute(inputs)),
				caseSensitive, mode, wholeField);
		}
		if (config instanceof FilterStateConfig.RangeConfig range) {
			InputFunction primary = context.getInstance(range.getPrimary());
			InputFunction secondary = context.getInstance(range.getSecondary());
			return inputs -> new RangeFilterState<>(range.getOperator(), primary.compute(inputs),
				secondary == null ? null : secondary.compute(inputs));
		}
		if (config instanceof FilterStateConfig.OptionsConfig options) {
			InputFunction selected = context.getInstance(options.getSelected());
			return inputs -> new OptionsFilterState(values(selected.compute(inputs)));
		}
		if (config instanceof FilterStateConfig.BooleanConfig bool) {
			InputFunction accept = context.getInstance(bool.getAccept());
			return inputs -> booleanState(accept.compute(inputs));
		}
		throw new IllegalArgumentException("No filter criterion for declaration: " + config);
	}

	/**
	 * The values to select: the elements of a collection, or the single value itself.
	 *
	 * <p>
	 * A value that is not there selects nothing, so it is no value of its own.
	 * </p>
	 */
	private static Set<Object> values(Object value) {
		Set<Object> result = new LinkedHashSet<>();
		for (Object element : elements(value)) {
			if (element != null) {
				result.add(element);
			}
		}
		return result;
	}

	/**
	 * Which of the three logical values the given value accepts.
	 *
	 * <p>
	 * A value that is not there stands for the cells without a value; every other value is read as
	 * a truth value the way TL-Script reads one.
	 * </p>
	 */
	private static BooleanFilterState booleanState(Object value) {
		boolean acceptTrue = false;
		boolean acceptFalse = false;
		boolean acceptNull = false;
		for (Object element : elements(value)) {
			if (element == null) {
				acceptNull = true;
			} else if (SearchExpression.isTrue(element)) {
				acceptTrue = true;
			} else {
				acceptFalse = true;
			}
		}
		return new BooleanFilterState(acceptTrue, acceptFalse, acceptNull);
	}

	/**
	 * The declared values: the elements of a collection, or the given value as the single one.
	 */
	private static Collection<?> elements(Object value) {
		return value instanceof Collection<?> collection ? collection : Collections.singletonList(value);
	}

}
