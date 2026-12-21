/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The call "{0}" with the arguments {1} failed: {2}
	 */
	public static ResKey3 ERROR_REQUEST_FAILED__METHOD_ARGS_MESSAGE;

	/**
	 * @en The definition of the function "{0}" with the parameters "{1}" is invalid: {2}
	 */
	public static ResKey3 ERROR_INVALID_METHOD_DEFINITION__METHOD_PARAMETERS_PROBLEM;

	/**
	 * @en Declare the missing values as parameters of the function.
	 */
	public static ResKey HINT_DECLARE_PARAMETER;

	static {
		initConstants(I18NConstants.class);
	}
}
