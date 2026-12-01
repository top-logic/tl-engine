/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey1;

/**
 * Messages of a {@link HeadlessChatRun}.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * The chat session the run was to be recorded in could not be created or activated.
	 *
	 * @en The chat session "{0}" for the run could not be created.
	 * @de Die Chat-Sitzung "{0}" für den Lauf konnte nicht angelegt werden.
	 */
	public static ResKey1 ERROR_SESSION_NOT_CREATED__TITLE;

	static {
		initConstants(I18NConstants.class);
	}
}
