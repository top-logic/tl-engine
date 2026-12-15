/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view.document;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey1;

/**
 * I18N constants of the document view of the chat.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Label of the download command of a document with a sole format.
	 *
	 * @en Download {0}
	 * @de {0} herunterladen
	 */
	public static ResKey1 DOWNLOAD__FORMAT;

	static {
		initConstants(I18NConstants.class);
	}

}
