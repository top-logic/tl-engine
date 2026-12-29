/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.embed;

import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants of the embedders and their model files.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The model file "{0}" was not downloaded: its SHA-256 checksum is {2}, expected is {1}.
	 */
	public static ResKey3 ERROR_MODEL_FILE_CHECKSUM__FILE_EXPECTED_ACTUAL;

	/**
	 * @en The model file "{0}" cannot be downloaded from {1}: the server answers with status {2}.
	 */
	public static ResKey3 ERROR_MODEL_FILE_HTTP_STATUS__FILE_URL_STATUS;

	/**
	 * @en The model file "{0}" cannot be downloaded from {1} into the directory {2}.
	 */
	public static ResKey3 ERROR_MODEL_FILE_DOWNLOAD__FILE_URL_DIR;

	static {
		initConstants(I18NConstants.class);
	}

}
