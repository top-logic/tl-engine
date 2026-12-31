/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey4;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Only a single argument is expected but got {0} in: {1}
	 */
	public static ResKey2 ERROR_SINGLE_ARGUMENT_EXPECTED__CNT_EXPR;

	public static ResKey1 ERROR_NO_ARGUMENTS_EXPECTED__EXPR;

	public static ResKey1 ERROR_AT_LEAST_ONE_ARGUMENT_EXPECTED__EXPR;

	/**
	 * @en Two arguments expected but got {0} in: {1}
	 */
	public static ResKey2 ERROR_TWO_ARGUMENTS_EXPECTED__CNT_EXPR;

	/**
	 * @en Three arguments expected but got {0} in: {1}
	 */
	public static ResKey2 ERROR_THREE_ARGUMENTS_EXPECTED__CNT_EXPR;

	public static ResKey2 ERROR_AT_LEAST_ARGUMENTS_EXPECTED__CNT_EXPR;

	public static ResKey2 ERROR_AT_MOST_ARGUMENTS_EXPECTED__CNT_EXPR;

	public static ResKey1 ERROR_EXPECTED_TYPE_PART_LITERAL__EXPR;

	public static ResKey1 ERROR_LITERAL_ARGUMENT__EXPR;

	public static ResKey1 ERROR_EXPECTED_REFERENCE_LITERAL__EXPR;

	public static ResKey1 ERROR_EXPECTED_STRUCTURED_TYPE_LITERAL__EXPR;

	public static ResKey1 ERROR_EXPECTED_ASSOCIATION_END_LITERAL__EXPR;

	public static ResKey1 ERROR_MUST_BE_INVOKED_WITHOUT_TARGET__EXPR;

	public static ResKey1 ERROR_EXPECTING_A_TARGET__EXPR;

	/**
	 * @en The type "{0}" is not compatible with the type "{1}" of the reference "{2}" in: {3}
	 */
	public static ResKey4 ERROR_INCOMPATIBLE_CREATE_TYPE__TYPE_TARGET_REF_EXPR;

	/**
	 * @en Positional arguments may occur only at the beginning of the arguments list in call to
	 *     function "{0}".
	 */
	public static ResKey1 ERROR_INVALID_NAMED_ARGUMENT_ORDER__FUN;

	/**
	 * @en There is no named argument "{1}" in function "{0}". The function has no named arguments.
	 */
	public static ResKey2 ERROR_NO_NAMED_ARGUMENTS__FUN_NAME;

	/**
	 * @en No such named argument "{1}" in function "{0}". Possible arguments are: {2}
	 */
	public static ResKey3 ERROR_NO_SUCH_NAMED_ARGUMENT__FUN_NAME_AVAIL;

	/**
	 * @en The argument "{0}" is mandatory in expression "{1}".
	 */
	public static ResKey2 ERROR_MANDATORY_ARGUMENT__ARG_EXPR;

	/**
	 * @en An argument must only be defined once in a function call. Argument "{1}" of function
	 *     "{0}" is defined more than once.
	 */
	public static ResKey2 ERROR_AMBIGUOUS_ARGUMENT__FUN_NAME;

	/**
	 * @en Unexpected number of arguments in call of function "{0}", the function expects no more
	 *     than {1} arguments.
	 */
	public static ResKey2 ERROR_UNEXPECTED_ARGUMENT__FUN_CNT;

	public static ResKey2 ERROR_WRONG_TARGET__ISCOMPATIBLEVALUE;

	/**
	 * @en There is no operation (command group) with name "{0}" in: {1}
	 */
	public static ResKey2 ERROR_UNKNOWN_OPERATION__NAME_EXPR;

	/**
	 * @en The wrong argument was passed to parameter "{1}" of function "{0}". A value of type "{2}"
	 *     was expected, but the value was: {3}
	 */
	public static ResKey4 ERROR_WRONG_ARGUMENT__FUN_ARG_EXPECTED_VAL;

	/**
	 * @en The function passed to parameter "{1}" of function "{0}" returned a wrong result. A value
	 *     of type "{2}" was expected, but the value was: {3}
	 */
	public static ResKey4 ERROR_WRONG_ARGUMENT_RESULT__FUN_ARG_EXPECTED_VAL;

	/**
	 * @en The TL-Script implementation of method "{1}" of "{0}" returned a wrong result. A value of
	 *     type "{2}" was expected, but the value was: {3}
	 */
	public static ResKey4 ERROR_WRONG_RESULT__TYPE_METHOD_EXPECTED_VAL;

	/**
	 * @en The value {0} is no object that can be removed from the database. Expected is an object
	 *     or an object identifier.
	 */
	public static ResKey1 ERROR_NOT_AN_OBJECT_TO_REMOVE__VALUE;

	/**
	 * @en Unknown character encoding "{0}".
	 */
	public static ResKey1 ERROR_UNKNOWN_CHARSET__NAME;

	/**
	 * @en Reading the binary value "{0}" failed: {1}
	 */
	public static ResKey2 ERROR_READING_BINARY_FAILED__NAME_MSG;

	/**
	 * @en The web application resource "{0}" cannot be read: Its path is not below a folder that is
	 *     released for reading in the configuration of the application.
	 */
	public static ResKey1 ERROR_WEB_RESOURCE_NOT_READABLE__PATH;

	/**
	 * @en Invalid image size "{0}": The size must be a number of at least one pixel.
	 */
	public static ResKey1 ERROR_INVALID_IMAGE_SIZE__VALUE;

	/**
	 * @en You are not allowed to call the function "{0}": it requires the operation "{1}".
	 */
	public static ResKey2 ERROR_OPERATION_REQUIRED__FUNCTION_OPERATION;

	/**
	 * @en Invalid URL encoding "{0}": Each "%" must be followed by two hexadecimal digits, and the
	 *     encoded characters must be valid UTF-8.
	 */
	public static ResKey1 ERROR_INVALID_URL_ENCODING__TEXT;

	static {
		initConstants(I18NConstants.class);
	}
}
