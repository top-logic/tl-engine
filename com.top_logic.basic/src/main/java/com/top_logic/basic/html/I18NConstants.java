/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.html;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResKey NO_JAVASCRIPT_ALLOWED;

	public static ResKey2 INVALID_ATTRIBUTE_NAME;

	public static ResKey1 INVALID_TAG_NAME;

	public static ResKey1 UNEXPECTED_STRUCTURE;

	public static ResKey1 INVALID_INPUT_STRUCTURE;

	public static ResKey1 MISSING_END_TAG;

	public static ResKey OPEN_END;

	static {
		initConstants(I18NConstants.class);
	}
}
