/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.scripting.runtime.action;

import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for the script actions of this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The action expected to fail ("failure-action") must be a single atomic action, but is
	 *     "{0}" at {1}. Action chains, included scripts and script templates are not allowed there.
	 *     Write the preceding steps as regular actions in front of the expected failure and wrap
	 *     exactly the step that is expected to fail.
	 */
	public static ResKey2 ERROR_COMPOSITE_FAILURE_ACTION__ACTION__LOCATION;

	static {
		initConstants(I18NConstants.class);
	}

}
