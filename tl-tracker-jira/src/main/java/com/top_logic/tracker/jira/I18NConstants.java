/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.jira;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Jira Cloud
	 */
	public static ResKey JIRA_CLOUD;

	/**
	 * @en Jira Data Center / Server
	 */
	public static ResKey JIRA_DATA_CENTER;

	/**
	 * @en The connection to Jira Cloud needs the e-mail address of the Atlassian account the API
	 *     token belongs to. Enter it as user name.
	 */
	public static ResKey ERROR_MISSING_EMAIL;

	/**
	 * @en "{0}" is not the e-mail address of an Atlassian account.
	 */
	public static ResKey1 ERROR_INVALID_EMAIL__EMAIL;

	/**
	 * @en {0} is a site of Jira Cloud. Choose the type Jira Cloud, with the e-mail address of the
	 *     account and an API token.
	 */
	public static ResKey1 ERROR_CLOUD_SITE__URL;

	/**
	 * @en {0} is not a site of Jira Cloud. Check the URL, or choose the type Jira Data Center /
	 *     Server for a Jira on a server of its own.
	 */
	public static ResKey1 ERROR_NO_CLOUD_SITE__URL;

	/**
	 * @en There is no Jira at {0}. Check the URL, including the context path of the Jira.
	 */
	public static ResKey1 ERROR_NO_JIRA__URL;

	/**
	 * @en The project "{0}" has no issue type for new issues.
	 */
	public static ResKey1 ERROR_NO_ISSUE_TYPE__PROJECT;

	/**
	 * @en The issue {0} cannot be closed: its workflow has no transition from the status "{1}" to a
	 *     status of the category Done. The transitions are: {2}
	 */
	public static ResKey3 ERROR_NO_DONE_TRANSITION__ISSUE_STATUS_TRANSITIONS;

	/**
	 * @en The issue {0} cannot be opened again: its workflow has no transition from the status "{1}"
	 *     to a status of the category To Do. The transitions are: {2}
	 */
	public static ResKey3 ERROR_NO_REOPEN_TRANSITION__ISSUE_STATUS_TRANSITIONS;

	/**
	 * @en The transition "{1}" of the issue {0} needs values only a user can enter: {2}
	 */
	public static ResKey3 ERROR_TRANSITION_NEEDS_FIELDS__ISSUE_TRANSITION_FIELDS;

	/**
	 * @en Jira did not name the attached file.
	 */
	public static ResKey NO_ATTACHMENT_IN_ANSWER;

	static {
		initConstants(I18NConstants.class);
	}
}
