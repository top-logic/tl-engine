/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.rules;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The expression navigates through the derived attribute "{0}". A derived attribute
	 *     announces no changes, so the roles computed along it could not be kept up to date.
	 */
	public static ResKey1 ERROR_DERIVED_ATTRIBUTE_IN_PATH__ATTRIBUTE;

	static {
		initConstants(I18NConstants.class);
	}
}
