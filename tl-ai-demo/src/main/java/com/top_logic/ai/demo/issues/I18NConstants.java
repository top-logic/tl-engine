/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.issues;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;

/**
 * Texts of the demo's own issue tracker.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Issues of this demo application
	 * @de Issues dieser Demo-Anwendung
	 */
	public static ResKey DEMO_TRACKER;

	static {
		initConstants(I18NConstants.class);
	}

}
