/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.model;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/** @en Created application model. */
	public static ResKey CREATING_TL_MODEL;

	/** @en Created global classifications. */
	public static ResKey CREATING_CLASSIFICATIONS;

	/**
	 * @en Cannot store, constraints violated.
	 */
	public static ResKey CONSTRAINTS_VIOLATED;

	/**
	 * Why a change is refused, if it violates a constraint at an object or a value that the user must
	 * not see: the message of the constraint would describe it.
	 *
	 * @en The change violates a rule of the application at an object or a value that you are not
	 *     allowed to see.
	 * @de Die Änderung verletzt eine Regel der Anwendung an einem Objekt oder einem Wert, den Sie
	 *     nicht sehen dürfen.
	 */
	public static ResKey ERROR_HIDDEN_RULE_VIOLATED;

	static {
		initConstants(I18NConstants.class);
	}
}
