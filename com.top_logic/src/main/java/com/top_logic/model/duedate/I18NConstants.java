/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.duedate;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Objects of the table "{0}" have no history. Therefore, it cannot be determined which of
	 *     their dates have been processed.
	 */
	public static ResKey1 ERROR_NO_HISTORY__TABLE;

	/**
	 * @en The object "{0}" is not stored. Only stored objects can have due dates.
	 */
	public static ResKey1 ERROR_NOT_PERSISTENT__OBJECT;

	static {
		initConstants(I18NConstants.class);
	}

}
