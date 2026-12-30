/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.currency;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;
import com.top_logic.layout.ResPrefix;

/**
 * Internationalization constants for this package.
 *
 * @see ResPrefix
 * @see ResKey
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResPrefix UNITS = legacyPrefix("tl.unit.name.");

	/**
	 * @en The currency "{0}" cannot be deleted, because it is the system currency. It is configured in
	 *     the service "Currency system".
	 */
	public static ResKey1 ERROR_SYSTEM_CURRENCY_CANNOT_BE_DELETED__CODE;

	static {
		initConstants(I18NConstants.class);
	}
}
