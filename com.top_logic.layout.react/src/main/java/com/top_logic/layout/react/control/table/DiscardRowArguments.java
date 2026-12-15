/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.table;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.identity.DisplayedObjectId;

/**
 * Typed arguments of the {@link TableViewControl} command {@link TableViewControl#CMD_DISCARD_ROW}:
 * which row the user discards the changes of by pressing {@code Escape} in an editor of the row.
 *
 * <p>
 * The row is given by the id the table displays it under, which a recorded step carries as the
 * business key of the row's object, see {@link DisplayedObjectId}.
 * </p>
 */
@Label("Discard row '{rowId}'")
public interface DiscardRowArguments extends ReactCommand {

	/** @see #getRowId() */
	String ROW_ID = SelectRowArguments.ROW_ID;

	/**
	 * The id of the row, as the table published it with the row.
	 *
	 * @see TableViewControl#objectIdentities()
	 */
	@Name(ROW_ID)
	@Mandatory
	@DisplayedObjectId
	String getRowId();

	/** @see #getColumn() */
	String COLUMN = "column";

	/**
	 * The name of the column of the editor the key was pressed in, {@code null} if unknown.
	 *
	 * <p>
	 * The focus returns to the editor of this column once the rows are shown again.
	 * </p>
	 */
	@Name(COLUMN)
	String getColumn();

}
