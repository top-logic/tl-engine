/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.engine;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants of the search engine over the search index.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Name of the {@link IndexSearchEngine} in the configuration of the search service.
	 *
	 * @en Search index
	 */
	public static ResKey SEARCH_ENGINE_NAME;

	static {
		initConstants(I18NConstants.class);
	}

}
