/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants of the {@link SearchIndexService}.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en There is no embedder "{0}", the index searches words only. Configured embedders: {1}.
	 */
	public static ResKey2 ERROR_NO_EMBEDDER__NAME_CONFIGURED;

	/**
	 * @en The model files of the embedder "{0}" are not installed in {1}, the index searches words
	 *     only. Download them with the command "Download embedding model" on the page of the search
	 *     index in the administration (Administration > System > Services), or put them there by
	 *     hand.
	 */
	public static ResKey2 ERROR_MODEL_FILES_MISSING__NAME_DIR;

	/**
	 * @en The embedder "{0}" cannot be created, the index searches words only: {1}
	 */
	public static ResKey2 ERROR_EMBEDDER_NOT_CREATED__NAME_CAUSE;

	static {
		initConstants(I18NConstants.class);
	}

}
