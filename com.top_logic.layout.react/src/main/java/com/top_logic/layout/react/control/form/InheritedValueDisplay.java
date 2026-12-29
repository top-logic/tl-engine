/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

/**
 * An input that shows the value its field inherits while the field holds none of its own.
 */
public interface InheritedValueDisplay {

	/**
	 * Shows the value the field inherits while it holds none of its own.
	 *
	 * @param fallback
	 *        The inherited value, {@code null} for none.
	 */
	void setFallbackValue(Object fallback);

}
