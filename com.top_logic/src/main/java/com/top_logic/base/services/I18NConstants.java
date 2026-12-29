/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.services;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/** @en Created groups. */
	public static ResKey CREATING_INITIAL_GROUPS;

	/** @en Created roles. */
	public static ResKey CREATING_INITIAL_ROLES;

	/**
	 * @en Started currency system.
	 */
	public static ResKey STARTED_CURRENCY_SYSTEM;

	/**
	 * @en The name of the currency "{0}" cannot be changed, because it is the system currency. The
	 *     service "Currency system" finds it by this name.
	 */
	public static ResKey1 ERROR_SYSTEM_CURRENCY_CANNOT_BE_RENAMED__CODE;

	static {
		initConstants(I18NConstants.class);
	}
}
