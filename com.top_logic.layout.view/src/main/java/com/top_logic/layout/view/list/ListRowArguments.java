/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.identity.DisplayedObjectId;
import com.top_logic.layout.react.state.DataListState;

/**
 * Typed arguments of a {@link DataListControl} command naming a row of the list.
 *
 * <p>
 * The row is given by the id the list displays it under, which a recorded step carries as the
 * business key of the row, see {@link DisplayedObjectId}.
 * </p>
 */
public interface ListRowArguments extends ReactCommand {

	/** @see #getId() */
	String ID = "id";

	/**
	 * The {@link DataListState.Row#getId() id} of the row, empty for none.
	 *
	 * @see DataListControl#objectIdentities()
	 */
	@Name(ID)
	@DisplayedObjectId
	String getId();

}
