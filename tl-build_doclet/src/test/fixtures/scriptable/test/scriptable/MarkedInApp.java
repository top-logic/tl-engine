/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

import com.top_logic.basic.annotation.InApp;

/**
 * Interface MarkedInApp.
 */
@InApp
public interface MarkedInApp {

	/**
	 * Operation of MarkedInApp.
	 *
	 * @param input
	 *        The input of MarkedInApp.
	 * @return The result of MarkedInApp.
	 */
	Object runMarkedInApp(Object input);

}
