/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey5;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The script of property "{1}" implementing method "{2}" of "{0}" takes more parameters
	 *     than the method passes arguments. Expected parameters: {3}. Script: {4}
	 */
	public static ResKey5 ERROR_TOO_MANY_SCRIPT_PARAMETERS__TYPE_PROPERTY_METHOD_EXPECTED_SCRIPT;

	/**
	 * @en The script declares the parameter "{0}". It sees its values as the variables {1} and is
	 *     evaluated without arguments, so the declaration makes its result a function: remove the
	 *     parameter declaration and use the variables as they are.
	 */
	public static ResKey2 ERROR_SCRIPT_PARAMETER__PARAMETER_VARIABLES;

	/**
	 * @en The script declares the parameter "{0}". It is evaluated without arguments, so the
	 *     declaration makes its result a function: remove the parameter declaration.
	 */
	public static ResKey1 ERROR_SCRIPT_PARAMETER_WITHOUT_VARIABLES__PARAMETER;

	/**
	 * @en The script uses the undefined variables {0}. It sees the variables {1}: declare the
	 *     missing values as inputs, or use one of the variables the script sees.
	 */
	public static ResKey2 ERROR_UNDEFINED_VARIABLES__UNDEFINED_VARIABLES;

	/**
	 * @en The script uses the undefined variables {0}, but it sees no variables: declare the
	 *     missing values as inputs.
	 */
	public static ResKey1 ERROR_UNDEFINED_VARIABLES_WITHOUT_VARIABLES__UNDEFINED;

	/**
	 * @en Script "{0}" of "{1}": {2}
	 */
	public static ResKey3 ERROR_INVALID_SCRIPT_OF__PROPERTY_NAME_PROBLEM;

	/**
	 * @en Script "{0}": {1}
	 */
	public static ResKey2 ERROR_INVALID_SCRIPT__PROPERTY_PROBLEM;

	/**
	 * @en {0} (at {1})
	 */
	public static ResKey2 ERROR_INVALID_SCRIPT_AT__PROBLEM_LOCATION;

	static {
		initConstants(I18NConstants.class);
	}

}
