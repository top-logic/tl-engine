/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.math.BigDecimal;

import com.top_logic.knowledge.search.RevisionQuery;

/**
 * Summary of the numbers in a column of a query result.
 *
 * <p>
 * Results without a number are ignored.
 * </p>
 *
 * @param count
 *        How many results have a number.
 * @param min
 *        The smallest number, not defined if {@link #count()} is zero.
 * @param max
 *        The greatest number, not defined if {@link #count()} is zero.
 * @param sum
 *        The exact sum of integers, <code>null</code> for a column of floating point numbers: the
 *        result of adding them depends on the order of the additions, which the database chooses.
 *
 * @see DBKnowledgeBase#summarize(RevisionQuery)
 */
public record NumberSummary(long count, double min, double max, BigDecimal sum) {

	/** The {@link NumberSummary} of a result without numbers. */
	public static final NumberSummary EMPTY =
		new NumberSummary(0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, BigDecimal.ZERO);

	/**
	 * The summary of the numbers of both results.
	 */
	public NumberSummary with(NumberSummary other) {
		return new NumberSummary(count + other.count, Math.min(min, other.min), Math.max(max, other.max),
			sum == null || other.sum == null ? null : sum.add(other.sum));
	}

}
