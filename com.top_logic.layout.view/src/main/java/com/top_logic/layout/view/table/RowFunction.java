/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.List;
import java.util.function.Function;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.annotate.ui.ToCssClass;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * A compiled function of a table or tree element computing something of a row or node from its
 * object, such as the {@link RowClassConfig#getRowClass() row class} or the
 * {@link RowRoleConfig#getRowRole() row role}.
 *
 * <p>
 * Compiled once per element configuration, and bound to the input channels of each display the
 * element creates.
 * </p>
 *
 * @param <T>
 *        The type of what the function computes for a row.
 */
public final class RowFunction<T> {

	/** The compiled function, {@code null} when the table configures none. */
	private final ItemFunction _function;

	/** The inputs of the table, which name the values the {@link #_function} sees. */
	private final List<InputRef> _inputs;

	/** Converts the result of the {@link #_function} to what the function computes. */
	private final Function<Object, T> _conversion;

	private RowFunction(ItemFunction function, List<InputRef> inputs, Function<Object, T> conversion) {
		_function = function;
		_inputs = inputs;
		_conversion = conversion;
	}

	/**
	 * Compiles the function computing the CSS class of a row.
	 *
	 * @param context
	 *        The context creating the configured function.
	 * @param config
	 *        The configuration of the table, holding no row class function for none.
	 * @return The compiled function, never {@code null}.
	 *
	 * @see ToCssClass#toCssClass(Object)
	 */
	public static RowFunction<String> rowClass(InstantiationContext context, RowClassConfig config) {
		return compile(context, config, RowClassConfig.ROW_CLASS, ToCssClass::toCssClass);
	}

	/**
	 * Compiles the function computing the color role of a row.
	 *
	 * @param context
	 *        The context creating the configured function.
	 * @param config
	 *        The configuration of the table, holding no row role function for none.
	 * @return The compiled function, never {@code null}.
	 *
	 * @see AbstractColumnDeclaration#valueColor(Object)
	 */
	public static RowFunction<ValueColor> rowRole(InstantiationContext context, RowRoleConfig config) {
		return compile(context, config, RowRoleConfig.ROW_ROLE, AbstractColumnDeclaration::valueColor);
	}

	/**
	 * Compiles the function computing the key identifying a row.
	 *
	 * @param context
	 *        The context creating the configured function.
	 * @param config
	 *        The configuration of the table, holding no row key function for none.
	 * @return The compiled function, never {@code null}.
	 */
	public static RowFunction<Object> rowKey(InstantiationContext context, RowKeyConfig config) {
		return compile(context, config, RowKeyConfig.ROW_KEY, Function.identity());
	}

	/**
	 * Compiles the row function in the given property of the given configuration.
	 *
	 * @param context
	 *        The context creating the configured function.
	 * @param config
	 *        The configuration of the table.
	 * @param property
	 *        The name of the property holding the {@link ItemFunction}, which sees the row object
	 *        and the values of the table's inputs.
	 * @param conversion
	 *        Converts a result of the expression to what the function computes.
	 * @return The compiled function, never {@code null}.
	 */
	public static <T> RowFunction<T> compile(InstantiationContext context, ConfigurationItem config,
			String property, Function<Object, T> conversion) {
		PropertyDescriptor descriptor = config.descriptor().getProperty(property);
		if (descriptor == null) {
			throw new IllegalArgumentException(
				"No property '" + property + "' in '" + config.getConfigurationInterface().getName() + "'.");
		}
		@SuppressWarnings("unchecked")
		PolymorphicConfiguration<? extends ItemFunction> function =
			(PolymorphicConfiguration<? extends ItemFunction>) config.value(descriptor);
		return new RowFunction<>(context.getInstance(function), InputScript.inputs(config, descriptor), conversion);
	}

	/**
	 * Whether the table configures an expression for this function.
	 */
	public boolean isDefined() {
		return _function != null;
	}

	/**
	 * The function computing the value for a row object in a table reading the given inputs.
	 *
	 * <p>
	 * Where the expression reads a value the user must not read ({@link ReadDenied}), the function
	 * computes what it computes for an expression result of {@code null}: no row class, no row
	 * role, a row that is not editable, a row without a key.
	 * </p>
	 *
	 * @param inputs
	 *        The table's input channels, whose current values are the values of the input variables
	 *        of every evaluation.
	 * @return The function answering the value for a row object (or {@code null} for none), or
	 *         {@code null} when the table configures no expression.
	 */
	public Function<Object, T> bind(List<ViewChannel> inputs) {
		ItemFunction function = _function;
		if (function == null) {
			return null;
		}
		Function<Object, T> conversion = _conversion;
		InputValues values = ChannelInputs.values(_inputs, inputs);
		return row -> conversion.apply(ReadDenied.orElse(() -> function.apply(values, row), null));
	}

}
