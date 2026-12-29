/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.changelog;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The user canceled the undo due to conflicting changes.
	 */
	public static ResKey UNDO_CANCELED_BY_USER;

	/**
	 * @en The business objects have been modified since "{0}". Should the original change still be
	 *     reverted?
	 */
	public static ResKey1 CONFLICTS_WHEN_UNDO_REVISION__REV;

	/**
	 * @en Cannot redo: a regular change has been made after the most recent undo.
	 */
	public static ResKey ERROR_CANNOT_REDO_CHAIN_BROKEN;

	/**
	 * @en The change of {0} cannot be reverted, because it contains changes that you are not allowed
	 *     to see or that cannot be read.
	 */
	public static ResKey1 ERROR_REVERT_INCOMPLETE_CHANGE_SET__DATE;

	/**
	 * @en The change cannot be reverted, because you are not allowed to modify the attribute "{1}"
	 *     of "{0}".
	 */
	public static ResKey2 ERROR_REVERT_NO_WRITE_ACCESS__OBJECT_ATTRIBUTE;

	/**
	 * @en The change cannot be reverted, because you are not allowed to delete "{0}".
	 */
	public static ResKey1 ERROR_REVERT_NO_DELETE_ACCESS__OBJECT;

	/**
	 * @en The change cannot be reverted, because you are not allowed to create "{0}" of type "{1}"
	 *     again.
	 */
	public static ResKey2 ERROR_REVERT_NO_CREATE_ACCESS__OBJECT_TYPE;

	/**
	 * @en The change cannot be reverted, because the original value of the attribute "{1}" of "{0}"
	 *     cannot be read: {2}
	 */
	public static ResKey3 ERROR_REVERT_UNREADABLE_VALUE__OBJECT_ATTRIBUTE_REASON;

	/**
	 * @en Value cannot be read: {0}
	 */
	public static ResKey1 UNREADABLE_VALUE__REASON;

	static {
		initConstants(I18NConstants.class);
	}
}
