/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.config.annotation.Label;

/**
 * Typed arguments of the command {@link DataListControl#CMD_SELECT}: the row to select, none to clear
 * the selection.
 *
 * <p>
 * The {@link Label} doubles as the {@link com.top_logic.layout.form.values.edit.ConfigLabelProvider}
 * template that renders a recorded step for humans.
 * </p>
 */
@Label("Select list row '{id}'")
public interface SelectListRowArguments extends ListRowArguments {
	// Only the label of the step differs.
}
