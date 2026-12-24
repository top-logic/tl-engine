/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants of the administration of the search index.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The search index is being rebuilt; the current index answers searches meanwhile.
	 */
	public static ResKey REBUILDING;

	/**
	 * @en The search index has been rebuilt; it holds every change up to revision {0}.
	 */
	public static ResKey1 REBUILT__REVISION;

	/**
	 * @en The rebuild of the search index failed: {0}
	 */
	public static ResKey1 ERROR_REBUILD_FAILED__ERROR;

	/**
	 * @en The search index was stopped before its rebuild ended.
	 */
	public static ResKey ERROR_INDEX_STOPPED;

	/**
	 * @en The model files are installed.
	 */
	public static ResKey MODEL_FILES_INSTALLED;

	/**
	 * @en Downloading the model file {0}: {1} of {2} MB.
	 */
	public static ResKey3 DOWNLOADING_MODEL_FILE__FILE_DONE_TOTAL;

	/**
	 * @en Downloading the model file {0}: {1} MB.
	 */
	public static ResKey2 DOWNLOADING_MODEL_FILE__FILE_DONE;

	/**
	 * @en The model files of the embedder {0} are installed in {1}.
	 */
	public static ResKey2 MODEL_INSTALLED__EMBEDDER_DIR;

	/**
	 * @en The embedder {0} of the search index reads no model files.
	 */
	public static ResKey1 ERROR_NO_MODEL_FILES__EMBEDDER;

	/**
	 * @en The download of the model files ended because the search index was stopped.
	 */
	public static ResKey ERROR_DOWNLOAD_STOPPED;

	static {
		initConstants(I18NConstants.class);
	}

}
