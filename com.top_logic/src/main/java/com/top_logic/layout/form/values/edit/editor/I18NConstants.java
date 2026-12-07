/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values.edit.editor;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;
import com.top_logic.layout.ResPrefix;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResPrefix LANGUAGE = legacyPrefix("language.");

	public static ResKey TRANSLATE;

	public static ResKey1 OPEN_SORT_DIALOG__PROPERTY;

	public static ResKey LESS_THAN_TWO_SELECTED;

	public static ResKey REMOVE_ELEMENT;

	public static ResKey1 ADD_ELEMENT__PROPERTY;

	public static ResKey CREATE_OBJECT;

	@CalledByReflection
	public static ResKey DELETE_OBJECT;

	public static ResKey NO_CONTENTS;

	public static ResKey ITEM_SELECTION_POPUP_EMPTY_ENTRY;

	public static ResKey MAP_KEY_LABEL;

	public static ResKey1 KEY_NOT_UNIQUE__KEY;

	public static ResKey MAP_VALUE_LABEL;

	public static ResKey1 CHANGES_IN__ATTRIBUTE;

	public static ResPrefix CREATE_MAP_ENTRY_DIALOG;

	public static ResKey DISPLAY_DERIVED_RESOURCES;

	public static ResKey HIDE_DERIVED_RESOURCES;

	public static ResKey DERIVED_RESOURCE_TOOLTIP;

	/**
	 * @en Illegal file type {0}. Allowed types: {1}
	 */
	public static ResKey2 ILLEGAL_FILE_TYPE__FILENAME__ALLOWED_TYPES;

	public static ResKey1 ERROR_MANDATORY_PROPERTY_NOT_SET__PROPERTY;

	/**
	 * @en Collapse all
	 */
	public static ResKey COLLAPSE_ALL_ENTRIES_IN_LIST;

	/**
	 * @en Expand all
	 */
	public static ResKey EXPAND_ALL_ENTRIES_IN_LIST;

	/**
	 * @en In the descriptor {0} there is no title property with name {1}.
	 */
	public static ResKey2 ERROR_NO_TITLE_PROPERTY_IN_DESCRIPTOR__DESCRIPTOR_PROPERTY;

	/**
	 * @en Enter the name of the secret first.
	 */
	public static ResKey TOKEN_NAME_MISSING;

	/**
	 * @en Update token
	 */
	public static ResKey UPDATE_TOKEN_DIALOG_TITLE;

	/**
	 * @en The token displayed is stored as secret "{0}" in the secret storage of the installation;
	 *     the configuration holds only this name. Make sure you copy the token now. It will no
	 *     longer be visible afterwards!
	 */
	public static ResKey1 STORE_TOKEN_DIALOG_MESSAGE__NAME;

	/**
	 * @en Token
	 */
	public static ResKey UPDATE_TOKEN_DIALOG_TOKEN_FIELD_LABEL;

	static {
		initConstants(I18NConstants.class);
	}
}
