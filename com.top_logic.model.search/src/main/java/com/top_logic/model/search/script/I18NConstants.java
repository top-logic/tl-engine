/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import com.top_logic.basic.util.ResKey5;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The script of property "{1}" implementing method "{2}" of "{0}" takes more parameters
	 *     than the method passes arguments. Expected parameters: {3}. Script: {4}
	 */
	public static ResKey5 ERROR_TOO_MANY_SCRIPT_PARAMETERS__TYPE_PROPERTY_METHOD_EXPECTED_SCRIPT;

	static {
		initConstants(I18NConstants.class);
	}

}
