/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

/**
 * Fixture with the name of the annotation declaring the prefix of the functions of a class.
 */
public @interface ScriptPrefix {

	/** The prefix of the function names. */
	String value();

}
