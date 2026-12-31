/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;

/**
 * Typed arguments of the command {@link DataListControl#CMD_ROW_MENU}: the row whose commands are
 * offered, and the pixel position to open the menu at.
 *
 * <p>
 * The {@link Label} doubles as the {@link com.top_logic.layout.form.values.edit.ConfigLabelProvider}
 * template that renders a recorded step for humans.
 * </p>
 */
@Label("Open menu of list row '{id}'")
public interface ListRowMenuArguments extends ListRowArguments {

	/** @see #getX() */
	String X = "x";

	/** @see #getY() */
	String Y = "y";

	/**
	 * The horizontal pixel position to open the menu at.
	 */
	@Name(X)
	@Mandatory
	int getX();

	/**
	 * The vertical pixel position to open the menu at.
	 */
	@Name(Y)
	@Mandatory
	int getY();

}
