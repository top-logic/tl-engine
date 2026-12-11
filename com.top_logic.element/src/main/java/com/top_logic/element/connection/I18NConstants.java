/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.connection;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;

/**
 * Messages about the applications connected to an account.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * What revoking a client that acts as the person means for the person.
	 *
	 * @see Connection#revokeConsequence()
	 *
	 * @en The application is refused from now on.
	 * @de Die Anwendung wird ab sofort abgewiesen.
	 */
	public static ResKey REVOKE_REFUSES_CLIENT;

	static {
		initConstants(I18NConstants.class);
	}
}
