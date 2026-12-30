/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta.expression;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The stored entry "{0}" can no longer be opened. It uses something that no longer exists,
	 *     for example a function, a search option, or a type. Delete the entry and create it again
	 *     if you still need it. You can still open the other entries.
	 */
	public static ResKey1 ERROR_STORED_EXPRESSION_UNREADABLE__NAME;

	static {
		initConstants(I18NConstants.class);
	}
}
