/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

import com.top_logic.basic.config.script.NoScriptImplementation;

/**
 * Interface that accepts no script, neither do its sub-interfaces.
 */
@NoScriptImplementation
public interface ExcludedBase {

	/**
	 * Operation of ExcludedBase.
	 *
	 * @param input
	 *        The input of ExcludedBase.
	 * @return The result of ExcludedBase.
	 */
	Object runExcludedBase(Object input);

}
