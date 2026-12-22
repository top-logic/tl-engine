/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;

/**
 * Configuration of a table that offers the attributes of its row type it does not show in its
 * column selection.
 *
 * @see ColumnDeclarations#offeredColumns(java.util.Collection, java.util.List)
 */
public interface OfferColumnsConfig extends ConfigurationItem {

	/** Configuration name for {@link #getOfferColumns()}. */
	String OFFER_COLUMNS = "offer-columns";

	/**
	 * Whether the column selection offers the attributes of the row type that no column of the
	 * table names, and the type of the row where it can be one of several.
	 *
	 * <p>
	 * An offered column starts out hidden, and the user shows it through the column selection. An
	 * attribute the model marks as hidden is never offered. To keep a single attribute out of the
	 * selection, the table declares its column with <code>exists-if="false"</code>; with
	 * <code>false</code> here, the table has its declared columns only.
	 * </p>
	 */
	@Name(OFFER_COLUMNS)
	@BooleanDefault(true)
	boolean getOfferColumns();

}
