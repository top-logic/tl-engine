/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.datagrid;

import com.top_logic.basic.config.ExternallyNamed;

/**
 * How wide the columns of a {@link ReactDataGridControl} are that have no width of their own.
 *
 * @see ReactDataGridControl#setColumnSizing(ColumnSizing)
 */
public enum ColumnSizing implements ExternallyNamed {

	/**
	 * The columns share the available width equally, within a smallest and a greatest width.
	 */
	FILL("fill"),

	/**
	 * Each column is as wide as its content: its widest card, or its header if that is wider.
	 */
	CONTENT("content");

	private final String _externalName;

	ColumnSizing(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

}
