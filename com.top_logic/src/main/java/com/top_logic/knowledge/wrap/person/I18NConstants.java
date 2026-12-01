/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResKey1 REFRESH_USERS_SUCCESS__DURATION;

	public static ResKey REFRESH_USERS_COMMIT_FAILED;

	public static ResKey1 INVALID_HOMEPAGE__HOMEPAGE;

	public static ResKey ERROR_NO_MORE_USERS;

	/**
	 * @en Updated account list.
	 */
	public static ResKey UPDATED_ACCOUNT_LIST;

	/**
	 * @en Stored personal configuration.
	 */
	public static ResKey STORED_PERSONAL_CONFIGURATION;

	/**
	 * @en Created root account.
	 */
	public static ResKey CREATED_ROOT_ACCOUNT;

	/**
	 * @en Created anonymous account.
	 */
	public static ResKey CREATED_ANONYMOUS_ACCOUNT;

	/**
	 * @en Reset password of root account.
	 */
	public static ResKey RESETTING_ROOT_PASSWORD;

	/**
	 * @en An account with the name "{0}" already exists (account names are case-insensitive).
	 */
	public static ResKey1 ERROR_DUPLICATE_ACCOUNT_NAME__NAME;

	/**
	 * @en The account name "{0}" is invalid. Allowed are letters, digits and the characters . @ + ~ - _ (no whitespace).
	 */
	public static ResKey1 ERROR_INVALID_ACCOUNT_NAME__NAME;

	/**
	 * @en The anonymous account cannot be deleted, it represents visitors that are not logged in.
	 */
	public static ResKey ERROR_ANONYMOUS_ACCOUNT_CANNOT_BE_DELETED;

	/**
	 * @en An agent account cannot be an administrator.
	 */
	public static ResKey ERROR_AGENT_ACCOUNT_IS_ADMINISTRATOR;

	/**
	 * @en The responsible person cannot be the agent account "{0}".
	 */
	public static ResKey1 ERROR_RESPONSIBLE_PERSON_IS_AGENT_ACCOUNT__ACCOUNT;

	/**
	 * @en The account is the responsible person of the account "{0}". An agent account cannot be a responsible person.
	 */
	public static ResKey1 ERROR_AGENT_ACCOUNT_IS_RESPONSIBLE_PERSON__ACCOUNT;

	/**
	 * @en An account cannot be its own responsible person.
	 */
	public static ResKey ERROR_RESPONSIBLE_PERSON_IS_ACCOUNT_ITSELF;

	/**
	 * @en Only an agent account has a responsible person.
	 */
	public static ResKey ERROR_RESPONSIBLE_PERSON_OF_NO_AGENT_ACCOUNT;

	/**
	 * @en The account has a responsible person, so it stays an agent account. Remove the responsible
	 *     person first.
	 */
	public static ResKey ERROR_AGENT_ACCOUNT_HAS_RESPONSIBLE_PERSON;

	static {
		initConstants(I18NConstants.class);
	}
}
