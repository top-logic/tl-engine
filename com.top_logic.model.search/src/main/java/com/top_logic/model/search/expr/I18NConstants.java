/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResKey3 ERROR_EVALUATION_FAILED__EXPR_ARGS_DEFS;

	/**
	 * @en Evaluation of "{0}" failed in the dry run. The following functions have an effect outside
	 *     the database, were therefore not executed, and returned no value: {1}
	 */
	public static ResKey2 ERROR_EVALUATION_FAILED_IN_DRY_RUN__EXPR_FUNCTIONS;

	/**
	 * @en Evaluation of "{0}" failed: {1}
	 */
	public static ResKey2 ERROR_EVALUATION_WITHOUT_SECURITY_FAILED__EXPR_REASON;

	/**
	 * @en A script that runs without security checks failed. The reason is in the log.
	 */
	public static ResKey ERROR_REASON_IN_LOG;

	/**
	 * @en (not shown)
	 */
	public static ResKey VALUE_NOT_SHOWN;

	public static ResKey2 ERROR_NOT_A_DATE__VAL_EXPR;

	public static ResKey2 ERROR_NOT_A_CALENDAR__VAL_EXPR;

	/**
	 * @en The value "{0}" is not a time zone, use a time zone id string (e.g. "Asia/Tokyo") or the
	 *     time zone of a calendar in expression: {1}
	 */
	public static ResKey2 ERROR_NOT_A_TIME_ZONE__VAL_EXPR;

	public static ResKey2 ERROR_NOT_A_TL_OBJECT__VAL_EXPR;

	/**
	 * @en The value "{0}" is not a type in expression: {1}
	 */
	public static ResKey2 ERROR_NOT_A_TYPE__VAL_EXPR;

	public static ResKey3 ERROR_INVALID_DATE_FORMAT__VAL_EXPR_MSG;

	public static ResKey3 ERROR_INVALID_FORMAT__STR_EXPR_MSG;

	public static ResKey2 ERROR_NOT_A_TYPE_PART__EXPR_VALUE;

	public static ResKey2 ERROR_NOT_A_REFERENCE__EXPR_VALUE;

	public static ResKey2 ERROR_MORE_THAN_A_SINGLE_ELEMENT__VAL_EXPR;

	public static ResKey1 ERROR_ACCES_TO_UNDEFINED_VARIABLE__NAME;

	public static ResKey2 ERROR_NUMBER_REQUIRED__VALUE_EXPR;

	public static ResKey3 ERROR_INVALID_LIST_INDEX__LIST_INDEX_EXPR;

	public static ResKey2 ERROR_LIST_MAP_OR_OBJECT_REQUIRED__VALUE_EXPR;

	public static ResKey2 ERROR_NOT_A_STRUCT__VAL_EXPR;

	public static ResKey2 ERROR_NOT_A_STRUCT_ENTRY__VAL_EXPR;

	public static ResKey3 ERROR_NO_SUCH_PROPERTY__OBJ_NAME_EXPR;

	public static ResKey3 ERROR_UNEXPECTED_TYPE__EXPECTED_VAL_EXPR;

	public static ResKey1 ERROR_UNEXPECTED_NULL_VALUE__EXPR;

	public static ResKey2 ERROR_NEITHER_CLASS_NOR_ENUM__TYPE_EXPR;

	public static ResKey2 ERROR_NOT_A_RES_KEY__VALUE__EXPR;

	/**
	 * @en The value ''{0}'' in ''{1}'' is not an enumeration value.
	 */
	public static ResKey2 ERROR_NOT_AN_ENUM__VALUE__EXPR;

	/**
	 * @en Encoding value of expression {1} failed: {0}
	 */
	public static ResKey2 ENCODING_FAILED__MSG_EXPR;

	/**
	 * @en The value "{0}" is not a binary data value in {1}.
	 */
	public static ResKey2 ERROR_NOT_A_BINARY_VALUE__VAL_EXPR;

	public static ResKey2 ERROR_INVALID_FORMAT_ID;

	public static ResKey ERROR_EMPTY_FORMAT_ID;

	/**
	 * @en The user is not allowed to modify attribute {1} of object {0}.
	 */
	public static ResKey2 WRITE_PERMISSION_DENIED__OBJECT_ATTRIBUTE;

	/**
	 * @en The user is not allowed to create elements of type {0}.
	 */
	public static ResKey1 CREATE_PERMISSION_DENIED__TYPE;

	/**
	 * @en No persistent object can be created of the transient type {0}. Leave out the argument
	 *     "transient" or set it to true.
	 */
	public static ResKey1 ERROR_NO_PERSISTENT_OBJECT_OF_TRANSIENT_TYPE__TYPE;

	/**
	 * @en Invalid log level ''{0}'', expected one of: {1}
	 */
	public static ResKey2 ERROR_INVALID_LOG_LEVEL__VALUE_OPTIONS;

	/**
	 * @en The module definition is invalid: {0}
	 */
	public static ResKey1 ERROR_INVALID_MODULE_DEFINITION__PROBLEM;

	/**
	 * @en The definition must contain exactly one module, but contains {0}.
	 */
	public static ResKey1 ERROR_NOT_ONE_MODULE__COUNT;

	/**
	 * @en The application already has a module named ''{0}''. A transient module needs a name of
	 *     its own.
	 */
	public static ResKey1 ERROR_MODULE_EXISTS__NAME;

	/**
	 * @en The transient module ''{0}'' must not declare singletons, since they would be persistent
	 *     objects.
	 */
	public static ResKey1 ERROR_TRANSIENT_MODULE_SINGLETONS__NAME;

	/**
	 * @en The class ''{0}'' of a transient module cannot extend ''{1}'': a transient class can only
	 *     extend classes of its own module.
	 */
	public static ResKey2 ERROR_TRANSIENT_GENERALIZATION__TYPE_GENERALIZATION;

	/**
	 * @en You do not have the right to read this value.
	 */
	public static ResKey ERROR_READ_DENIED;

	static {
		initConstants(I18NConstants.class);
	}

}
