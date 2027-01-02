/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.services.jms.script;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en JMS Service not started in {0}.
	 */
	public static ResKey1 ERROR_JMS_SERVICE_NOT_STARTED__EXPR;

	/**
	 * @en Error writing XML message.
	 */
	public static ResKey ERROR_WRITING_XML;

	/**
	 * @en No connection with name {0}: {1}.
	 */
	public static ResKey2 ERROR_NO_SUCH_CONNECTION__NAME_EXPR;

	/**
	 * @en Receiving a message over the connection "{0}" failed: {1}.
	 */
	public static ResKey2 ERROR_RECEIVING_FAILED__NAME_EXPR;

	static {
		initConstants(I18NConstants.class);
	}
}
