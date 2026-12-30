/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en One of the objects {0} could not be deleted, because it is used by the following objects:
	 *     {1}
	 */
	public static ResKey2 DELETE_FAILED_REFERER_HAS_VETO__ITEMS_REFERERS;

	/**
	 * @en "{0}" cannot be deleted, because it is used by the following objects: {1}
	 */
	public static ResKey2 DELETE_FAILED_REFERER_HAS_VETO__ITEM_REFERERS;

	/**
	 * @en "{0}" cannot be deleted, because it is used by "{1}".
	 */
	public static ResKey2 DELETE_FAILED_REFERER_HAS_VETO__ITEM_REFERER;

	/**
	 * @en Nothing was saved, because the step "{0}" was rolled back.
	 */
	public static ResKey1 NESTED_TRANSACTION_ROLLED_BACK__COMMIT;

	/**
	 * @en Nothing was saved, because the step "{0}" was rolled back: {1}
	 */
	public static ResKey2 NESTED_TRANSACTION_ROLLED_BACK__COMMIT_REASON;

	/**
	 * @en The changes cannot be saved, because the application failed to react to them.
	 */
	public static ResKey REACTION_TO_CHANGES_FAILED;

	/**
	 * @en Illegal modification access. Currently no changes are allowed. Arguments: {0}
	 */
	public static ResKey1 ACCESS_TO_IMMUTABLE_CONTEXT__ARGS;

	/**
	 * @en History compacted.
	 */
	public static ResKey HISTORY_COMPACTED;

	static {
		initConstants(I18NConstants.class);
	}

}
