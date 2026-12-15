/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.scripting.recorder.ref;

import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The object "{0}" cannot be described, because its type "{1}" is not a class of the
	 *     application model.
	 */
	public static ResKey2 ERROR_TYPE_NOT_RESOLVABLE__OBJECT_TYPE;

	/**
	 * @en The value "{2}" of the attribute "{1}" of the object "{0}" can neither be referenced nor
	 *     described by its attributes.
	 */
	public static ResKey3 ERROR_VALUE_WITHOUT_NAME__OBJECT_ATTRIBUTE_VALUE;

	/**
	 * @en The object "{0}" cannot be described, because the object "{2}" in its reverse reference
	 *     "{1}" cannot be reached through its other attributes.
	 */
	public static ResKey3 ERROR_REFERER_NOT_DESCRIBED__OBJECT_ATTRIBUTE_REFERER;

	static {
		initConstants(I18NConstants.class);
	}

}
