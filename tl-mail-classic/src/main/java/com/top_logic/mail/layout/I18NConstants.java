/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.mail.layout;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Activate mail retrieval
	 */
	public static ResKey ACTIVATE_MAIL_DAEMON_JSP_TITLE;

	/**
	 * @en <p>This page activates the retrieval of incoming mails by the scheduled task
	 *     <code>{0}</code>.</p> <p>The activation lasts until the application is restarted. To
	 *     activate the retrieval permanently, set the environment variable <code>imap_active</code>
	 *     to <code>true</code> and restart the application.</p>
	 */
	public static ResKey1 ACTIVATE_MAIL_DAEMON_JSP_DESCRIPTION__TASK;

	/**
	 * @en Start
	 */
	public static ResKey ACTIVATE_MAIL_DAEMON_JSP_START;

	/**
	 * @en Mail retrieval is active.
	 */
	public static ResKey MAIL_RETRIEVAL_ACTIVE;

	/**
	 * @en There is no scheduled task "{0}" that retrieves mails.
	 */
	public static ResKey1 ERROR_MAIL_TASK_NOT_FOUND__TASK;

	/**
	 * @en The mail receiver is not active, no mails can be retrieved. Set the environment variable
	 *     "imap_active" to "true" and restart the application.
	 */
	public static ResKey ERROR_MAIL_RECEIVER_NOT_ACTIVE;

	static {
		initConstants(I18NConstants.class);
	}
}
