/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.basic.db.sql.NullOrder;

/**
 * The attribute of the compared objects that a comparison function of a {@link Sort} compares.
 *
 * @param access
 *        The access to the attribute.
 * @param descending
 *        Whether the greatest value is first.
 * @param nullOrder
 *        The position of the objects without a value.
 */
record SortKey(Access access, boolean descending, NullOrder nullOrder) {

	/**
	 * Analyzes the given comparison function.
	 *
	 * @return <code>null</code>, if the function does something else than comparing the values of a single
	 *         attribute.
	 */
	static SortKey of(SearchExpression comparator) {
		if (comparator instanceof Desc desc) {
			// The whole order is reversed, including the position of the objects without a value.
			SortKey key = of(desc.getArgument());
			return key == null ? null
				: new SortKey(key.access(), !key.descending(),
					key.nullOrder() == NullOrder.LAST ? NullOrder.FIRST : NullOrder.LAST);
		}
		if (!(comparator instanceof Lambda first && first.getBody() instanceof Lambda second)) {
			return null;
		}
		BoundExpression left = BoundExpression.object();
		BoundExpression right = BoundExpression.object();
		BoundExpression comparison =
			BoundExpression.of(second.getBody()).with(first, left).with(second, right).reduce();
		if (!(comparison.expr() instanceof Compare compare)) {
			return null;
		}
		SortKey leftKey = keyOf(comparison.at(compare.getLeft()), left);
		SortKey rightKey = keyOf(comparison.at(compare.getRight()), right);
		if (leftKey == null || rightKey == null || leftKey.descending() != rightKey.descending()
			|| leftKey.access().getPart() != rightKey.access().getPart()
			|| leftKey.access().usesSecurity() != rightKey.access().usesSecurity()) {
			return null;
		}
		return leftKey;
	}

	/**
	 * The attribute of the given compared object that is the value of the given expression.
	 */
	private static SortKey keyOf(BoundExpression expr, BoundExpression object) {
		BoundExpression value = expr.reduce();
		boolean descending = value.expr() instanceof Desc;
		if (descending) {
			value = value.at(((Desc) value.expr()).getArgument());
		}
		Access access = value.accessTo(object);
		return access == null ? null : new SortKey(access, descending, NullOrder.LAST);
	}

}
