/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.model;

/**
 * Visibility of a column.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public enum DisplayMode {
	
	/**
	 * Column is displayed by default.
	 */
	visible(true),
	
	/**
	 * Column is hidden by default but can be chosen by the user.
	 */
	hidden(false),

	/**
	 * Column is {@link #visible} an cannot be removed by the user.
	 */
	mandatory(true),

	/**
	 * Column is hidden by default and cannot be chosen by the user.
	 */
	excluded(false),

	;

	private final boolean _displayed;

	private DisplayMode(boolean displayed) {
		_displayed = displayed;
	}

	/**
	 * Whether a column with this {@link DisplayMode} is actually shown.
	 */
	public boolean isDisplayed() {
		return _displayed;
	}
}
