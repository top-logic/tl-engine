/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ActionScopeDefinition;
import com.top_logic.layout.view.command.ViewCommand;

/**
 * Configuration of a column whose cell values run a command when pressed.
 *
 * @see CellCommand
 */
public interface CellCommandConfig extends ValueAsConfig, ActionScopeDefinition {

	/** Access to the default methods of this interface for the configuration proxy. */
	Lookup LOOKUP = MethodHandles.lookup();

	/** Configuration name for {@link #getOnActivate()}. */
	String ON_ACTIVATE = "on-activate";

	/**
	 * The command a press on the value of a cell runs, e.g. to open what the value is computed from.
	 *
	 * <p>
	 * Each value of the column is shown like a link and runs the command with a single click, or with
	 * Enter or Space while it has the focus. The selection of the table stays as it is, and a
	 * double-click beside the value still opens the row. A cell without a value, a cell whose value
	 * the user may not read, and the header row of a group offer no command.
	 * </p>
	 *
	 * <p>
	 * The main argument of the command is the value of the cell, as the variable
	 * {@value ValueAsConfig#DEFAULT_VALUE_AS}, or by the name given with
	 * {@value ValueAsConfig#VALUE_AS}. The row is the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or
	 * has the name the table gives it with {@value RowAsConfig#ROW_AS}.
	 * </p>
	 *
	 * <p>
	 * The executability rules of the command decide for each cell: where they hide the command, the
	 * cell only shows its value; where they disable it, the value cannot be pressed and names the
	 * reason in its tooltip. A cell that is being edited shows its input instead.
	 * </p>
	 */
	@Name(ON_ACTIVATE)
	@Options(fun = AllInAppImplementations.class)
	@TreeProperty
	@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
	@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
	PolymorphicConfiguration<? extends ViewCommand> getOnActivate();

	/**
	 * The names of the values a cell supplies to its {@link #getOnActivate() command}: the value of
	 * the cell, the row and, where the column stands for an object, that object.
	 */
	static List<String> suppliedNames(CellCommandConfig config) {
		return InputScript.suppliedNames(config, config.descriptor().getProperty(ON_ACTIVATE));
	}

	/**
	 * The {@link #getOnActivate() command} runs with the {@link #suppliedNames(CellCommandConfig)
	 * values of its cell}, the value of the cell being the default argument.
	 */
	@Override
	default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
		if (part != null && part == getOnActivate()) {
			List<String> names = suppliedNames(this);
			return ActionScope.of(names, names.get(0));
		}
		return outer;
	}

}
