/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;

/**
 * Configuration of a table that marks each of its rows with a CSS class computed from the row's
 * object.
 *
 * @implNote {@link RowFunction#rowClass(com.top_logic.basic.config.InstantiationContext, RowClassConfig)} compiles the configured expression for
 *           the rows of a table.
 */
public interface RowClassConfig extends ConfigurationItem {

	/** Configuration name for {@link #getRowClass()}. */
	String ROW_CLASS = "row-class";

	/**
	 * TL-Script expression computing the CSS class of a row from the row's object.
	 *
	 * <p>
	 * The expression sees the row object as the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or by
	 * the name the table gives it with {@value RowAsConfig#ROW_AS}, and the values of the table's
	 * inputs as variables named after their channels or by their <code>as</code> names.
	 * </p>
	 *
	 * <p>
	 * The result is put on the row: nothing or an empty string gives the row no class, a list
	 * gives it all of its members as classes, any other value its text. The class is a hook for
	 * the application's own stylesheet; a row is tinted by the color role its
	 * {@link RowRoleConfig#getRowRole() row role} computes.
	 * </p>
	 *
	 * <p>
	 * The class follows the row's data: it is computed again whenever the table updates its rows. A
	 * group header row gets no class.
	 * </p>
	 *
	 * <p>
	 * The script is evaluated with the rights of the user, like the value it styles: a class computed
	 * from data the user may not read would reveal that data. Where the script reads such a value,
	 * the row gets no class.
	 * </p>
	 */
	@Name(ROW_CLASS)
	@Nullable
	@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
	PolymorphicConfiguration<? extends ItemFunction> getRowClass();

}
