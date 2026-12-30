/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.transform.sql;

import com.top_logic.knowledge.search.InSet;
import com.top_logic.knowledge.search.Operator;

/**
 * How the result of a boolean expression contributes to the condition selecting the result rows.
 * 
 * <p>
 * This decides, how an {@link InSet} test can be translated: Joining the set produces a row for each
 * of its members. This is only correct, if a single matching row is enough to select the tested
 * object.
 * </p>
 */
enum ConditionUse {

	/**
	 * The expression is only part of conjunctions and disjunctions below an even number of negations:
	 * An object is selected, because the expression is <code>true</code>.
	 */
	REQUIRED,

	/**
	 * The expression is only part of conjunctions and disjunctions below an odd number of negations:
	 * An object is selected, because the expression is <code>false</code>.
	 */
	EXCLUDED,

	/**
	 * The result of the expression is processed further, e.g. compared with another value. Both
	 * results are relevant.
	 */
	VALUE;

	/**
	 * The {@link ConditionUse} of an expression, whose {@link Operator#NOT negation} is used in this
	 * way.
	 */
	public ConditionUse negate() {
		switch (this) {
			case REQUIRED:
				return EXCLUDED;
			case EXCLUDED:
				return REQUIRED;
			default:
				return VALUE;
		}
	}

}
