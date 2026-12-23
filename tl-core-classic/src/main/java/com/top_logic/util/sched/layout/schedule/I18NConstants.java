/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 *
 * @see I18NConstantsBase
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Display
	 */
	public static ResKey MISSING_DISPLAY_LABEL;

	/**
	 * @en The properties of this schedule cannot be displayed, because no display is configured for
	 *     its algorithm.
	 */
	public static ResKey MISSING_DISPLAY;

	static {
		initConstants(I18NConstants.class);
	}

}
