/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.model.search.expr.config.ScriptScope;

/**
 * Computes the TL-Script variables that are in scope at a given cursor position.
 *
 * @see ScriptScope
 */
public class TLScriptVariableScope {

	/**
	 * The variable names (without the leading <code>$</code>) that are in scope at the end of the
	 * given text.
	 *
	 * @param textToCursor
	 *        The script source from the beginning up to (and including) the cursor position. A
	 *        trailing, partially typed variable reference (e.g. <code>$fo</code>) defines nothing.
	 * @return The in-scope variable names, de-duplicated. Never <code>null</code>.
	 */
	public static List<String> inScopeVariables(String textToCursor) {
		return new ArrayList<>(ScriptScope.atEndOf(textToCursor).variables());
	}

}
