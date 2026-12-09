/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.script;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants of the TL-Script functions of the search index.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The search index is not active in this application.
	 */
	public static ResKey ERROR_SEARCH_INDEX_NOT_ACTIVE;

	/**
	 * @en The search mode "{0}" does not exist; use "hybrid", "words" or "meaning".
	 */
	public static ResKey1 ERROR_UNKNOWN_SEARCH_MODE__MODE;

	static {
		initConstants(I18NConstants.class);
	}

}
