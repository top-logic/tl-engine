/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey4;
import com.top_logic.basic.util.ResKey5;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResKey ERROR_TAILING_GARBAGE;

	public static ResKey1 ERROR_EXPRESSION_SYNTAX__DETAILS;

	/** @en "{0}" in line {1,number,#} column {2,number,#} is a variable: write it as {3}. */
	public static ResKey4 HINT_VARIABLE__NAME_LINE_COLUMN_VARIABLE;

	/** @en The bracket "{0}" opened in line {1,number,#} column {2,number,#} is not closed. */
	public static ResKey3 HINT_BRACKET_NOT_CLOSED__BRACKET_LINE_COLUMN;

	/**
	 * @en {0} brackets are not closed, the innermost is "{1}" opened in line {2,number,#} column
	 *     {3,number,#}.
	 */
	public static ResKey4 HINT_BRACKETS_NOT_CLOSED__COUNT_BRACKET_LINE_COLUMN;

	/**
	 * @en The bracket "{0}" opened in line {1,number,#} column {2,number,#} is not closed before
	 *     this "{3}".
	 */
	public static ResKey4 HINT_BRACKET_NOT_CLOSED_BEFORE__BRACKET_LINE_COLUMN_NEXT;

	/**
	 * @en {0} brackets are not closed before this "{4}", the innermost is "{1}" opened in
	 *     line {2,number,#} column {3,number,#}.
	 */
	public static ResKey5 HINT_BRACKETS_NOT_CLOSED_BEFORE__COUNT_BRACKET_LINE_COLUMN_NEXT;

	/**
	 * @en The closing bracket "{0}" in line {1,number,#} column {2,number,#} has no opening
	 *     bracket: it is one too many, or its opening bracket is missing.
	 */
	public static ResKey3 HINT_BRACKET_NOT_OPENED__BRACKET_LINE_COLUMN;

	/** @en The comment opened in line {0,number,#} column {1,number,#} is not closed. */
	public static ResKey2 HINT_COMMENT_NOT_CLOSED__LINE_COLUMN;

	/** @en The function "{0}" in line {1,number,#} column {2,number,#} does not exist. */
	public static ResKey3 HINT_UNKNOWN_FUNCTION__NAME_LINE_COLUMN;

	/** @en Unknown method "{0}" in {1}. */
	public static ResKey2 ERROR_UNKNOWN_METHOD__NAME_EXPR;

	/** @en Expecting exactly two operands in the compare operation {1}: Got {0} operands. */
	public static ResKey2 ERROR_WRONG_OPERANDS_COUNT__NUMBER_EXPR;

	/** @en Expecting a type literal, found: {0} */
	public static ResKey1 ERROR_TYPE_LITERAL_EXPECTED__EXPR;

	/** @en Expecting a type part literal, found: {0} */
	public static ResKey1 ERROR_PART_LITERAL_EXPECTED__EXPR;

	/**
	 * @en Requires the operation "{0}" on the security root when a script evaluated with the
	 *     access rights of the current user calls the function.
	 */
	public static ResKey1 REQUIRES_OPERATION__OPERATION;

	static {
		initConstants(I18NConstants.class);
	}
}
