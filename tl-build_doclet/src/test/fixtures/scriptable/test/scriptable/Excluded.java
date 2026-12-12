/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

import com.top_logic.basic.config.script.NoScriptImplementation;

/**
 * Interface that accepts no script.
 */
@NoScriptImplementation
public interface Excluded {

	/**
	 * Operation of Excluded.
	 *
	 * @param input
	 *        The input of Excluded.
	 * @return The result of Excluded.
	 */
	Object runExcluded(Object input);

}
