/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The action can only be used inside an {@literal <object-list>} template.
	 */
	public static ResKey ERROR_NO_OBJECT_LIST_SCOPE;

	/**
	 * @en The {@literal <object-list>} has no link function configured.
	 */
	public static ResKey ERROR_NO_LINK_FUNCTION;

	/**
	 * @en The {@literal <object-list>} has no remove function configured.
	 */
	public static ResKey ERROR_NO_REMOVE_FUNCTION;

	/**
	 * @en The new element cannot be attached: an input of the list holds no value.
	 */
	public static ResKey ERROR_MISSING_INPUT_VALUE;

	/**
	 * @en The width of the column "{0}" must be a positive number of pixels, but is: {1}
	 */
	public static ResKey2 ERROR_INVALID_COLUMN_WIDTH__COLUMN_WIDTH;

	/**
	 * @en Added list element: {0}
	 */
	public static ResKey1 ADDED_LIST_ELEMENT__ELEMENT;

	/**
	 * @en Removed list element: {0}
	 */
	public static ResKey1 REMOVED_LIST_ELEMENT__ELEMENT;

	/**
	 * @en The list cannot show the attribute "{1}" of the row "{0}", since the row is not a model
	 *     object. Compute the text from the row with "value" instead.
	 */
	public static ResKey2 ERROR_ROW_WITHOUT_ATTRIBUTES__ROW_ATTRIBUTE;

	static {
		initConstants(I18NConstants.class);
	}
}
