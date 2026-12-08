/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.citation;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;

/**
 * I18N constants of the citations an answer shows.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * What a cited web page is called in the sources of an answer.
	 *
	 * @en Web page
	 * @de Webseite
	 */
	public static ResKey SOURCE_KIND_WEB;

	/**
	 * What a cited object is called in the sources of an answer when its type is not known.
	 *
	 * @en Object
	 * @de Objekt
	 */
	public static ResKey SOURCE_KIND_OBJECT;

	static {
		initConstants(I18NConstants.class);
	}
}
