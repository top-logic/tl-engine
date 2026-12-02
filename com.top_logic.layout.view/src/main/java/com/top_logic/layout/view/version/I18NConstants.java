/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.version;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for the {@link com.top_logic.layout.view.version} package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en About {0}
	 */
	public static ResKey1 ABOUT__APPLICATION;

	/**
	 * @en Licenses used
	 */
	public static ResKey LICENSES_USED;

	/**
	 * @en Name
	 */
	public static ResKey COLUMN_NAME;

	/**
	 * @en Version
	 */
	public static ResKey COLUMN_VERSION;

	/**
	 * @en Manufacturer
	 */
	public static ResKey ORGANIZATION;

	/**
	 * @en License
	 */
	public static ResKey LICENSE;

	/**
	 * @en No version information is available: the application was built without the version data
	 *     /license/version.json.
	 */
	public static ResKey NO_VERSION_DATA;

	static {
		initConstants(I18NConstants.class);
	}
}
