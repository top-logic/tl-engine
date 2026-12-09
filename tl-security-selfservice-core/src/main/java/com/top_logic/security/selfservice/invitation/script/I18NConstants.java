/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation.script;

import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The value "{0}" is not an invitation in {1}.
	 */
	public static ResKey2 ERROR_NOT_AN_INVITATION__VAL_EXPR;

	/**
	 * @en You are not allowed to call the function "{0}" for "{1}": it requires the right to change
	 *     this object.
	 */
	public static ResKey2 ERROR_CHANGE_RIGHT_REQUIRED__FUNCTION_OBJECT;

	static {
		initConstants(I18NConstants.class);
	}
}
