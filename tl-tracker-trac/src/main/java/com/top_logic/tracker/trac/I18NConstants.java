/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.trac;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Trac
	 */
	public static ResKey TRAC;

	/**
	 * @en The Trac {0} answers its XML-RPC interface (login/rpc) with HTTP {1}. Check the URL of the
	 *     environment and that the plugin TracXMLRPC is installed.
	 */
	public static ResKey2 ERROR_HTTP_STATUS__TRACKER_STATUS;

	/**
	 * @en The user of the connection may not read the components of the Trac {0}: {1}
	 */
	public static ResKey2 ERROR_NO_COMPONENT_ACCESS__TRACKER_PROBLEM;

	/**
	 * @en The workflow of the Trac offers ticket #{0} no action that resolves it as fixed, so it cannot
	 *     be closed.
	 */
	public static ResKey1 ERROR_NO_RESOLVE_ACTION__TICKET;

	/**
	 * @en The workflow of the Trac offers ticket #{0} no action "reopen", so it cannot be opened again.
	 */
	public static ResKey1 ERROR_NO_REOPEN_ACTION__TICKET;

	/**
	 * @en The workflow of the Trac offers ticket #{0} no action "leave", which keeps its state while
	 *     it is commented or changed.
	 */
	public static ResKey1 ERROR_NO_LEAVE_ACTION__TICKET;

	static {
		initConstants(I18NConstants.class);
	}
}
