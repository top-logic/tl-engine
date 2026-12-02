/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.connection;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;

/**
 * Internationalization constants for the connected applications of an account.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * A connection was to be revoked, but the given object is none.
	 *
	 * @en This is not a connected application.
	 * @de Dies ist keine verbundene Anwendung.
	 */
	public static ResKey ERROR_NOT_A_CONNECTION;

	/**
	 * Somebody tried to revoke the connection of another account.
	 *
	 * @en You can only revoke the applications connected to your own account.
	 * @de Sie können nur Anwendungen widerrufen, die mit Ihrem eigenen Konto verbunden sind.
	 */
	public static ResKey ERROR_CONNECTION_NOT_OWNED;

	static {
		initConstants(I18NConstants.class);
	}
}
