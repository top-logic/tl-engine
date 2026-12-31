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
 * Configuration of a table or list whose rows are values computed anew with every update, identified by a
 * key computed from the row's object.
 *
 * @implNote {@link RowFunction#rowKey(com.top_logic.basic.config.InstantiationContext, RowKeyConfig)} compiles the configured expression, and
 *           {@link RowKeys#follow(com.top_logic.layout.view.channel.ViewChannel, java.util.Collection, java.util.function.Function)}
 *           moves the selection to the rows of the same key.
 */
public interface RowKeyConfig extends ConfigurationItem {

	/** Configuration name for {@link #getRowKey()}. */
	String ROW_KEY = "row-key";

	/**
	 * TL-Script expression computing what identifies a row, from the row's object.
	 *
	 * <p>
	 * The expression sees the row object as the variable {@value RowAsConfig#DEFAULT_ROW_AS}, or by
	 * the name the table gives it with {@value RowAsConfig#ROW_AS}, and the values of the table's
	 * inputs as variables named after their channels or by their <code>as</code> names.
	 * </p>
	 *
	 * <p>
	 * A row is the same row as before when it has the same key. When the table updates its rows,
	 * a selected row that is no longer among them is replaced in the selection by the new row of
	 * the same key, so the selection stays where it was, and the selection channel, if there is one,
	 * receives the new row object. A selected row whose key no row has any more leaves the selection.
	 * A table also updates its rows each time it is displayed again, e.g. when the user returns to
	 * its page or tab.
	 * </p>
	 *
	 * <p>
	 * Without a key, a row is identified by its object: a model object stays the same object
	 * across updates, while a value computed anew - a dictionary, say - is another row as soon as
	 * one of its entries changed, and leaves the selection.
	 * </p>
	 */
	@Name(ROW_KEY)
	@Nullable
	@Supplies(value = RowAsConfig.DEFAULT_ROW_AS, renamedBy = RowAsConfig.ROW_AS)
	PolymorphicConfiguration<? extends ItemFunction> getRowKey();

}
