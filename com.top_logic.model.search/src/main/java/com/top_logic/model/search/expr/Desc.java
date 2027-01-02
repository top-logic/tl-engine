/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Comparator;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} creating a search key that compares in the opposite order than its
 * wrapped value.
 *
 * @param argument
 *        The single operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Desc(SearchExpression argument)
		implements UnaryOperation {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Object key = argument().evalWith(definitions, args);
		if (key instanceof SearchExpression comparator) {
			// A comparator function that is not yet applied to its arguments, the result is the
			// function with the inverse order.
			return new Desc(comparator);
		}
		Descending result = new Descending(key);
		return result;
	}

	static class Descending extends Number implements Comparable<Descending> {

		private static final Comparator<Object> LANGUAGE = new Inverse(TextOrder.LANGUAGE);

		private static final Comparator<Object> CODE = new Inverse(TextOrder.CODE);

		private Object _key;

		public Descending(Object key) {
			_key = key;
		}

		/**
		 * The value whose order is inverted.
		 */
		Object getKey() {
			return _key;
		}

		@Override
		public int compareTo(Descending other) {
			return compareTo(other, TextOrder.LANGUAGE);
		}

		/**
		 * Compares the keys in inverse order, texts by the given {@link TextOrder}.
		 */
		int compareTo(Descending other, TextOrder textOrder) {
			return (textOrder == TextOrder.CODE ? CODE : LANGUAGE).compare(_key, other._key);
		}

		@Override
		public int intValue() {
			return -((Number) _key).intValue();
		}

		@Override
		public long longValue() {
			return -((Number) _key).longValue();
		}

		@Override
		public float floatValue() {
			return -((Number) _key).floatValue();
		}

		@Override
		public double doubleValue() {
			return -((Number) _key).doubleValue();
		}

		/**
		 * The inverse order of values, in which <code>null</code> stays the largest value.
		 */
		private static final class Inverse extends Compare.Cmp {

			Inverse(TextOrder textOrder) {
				super(textOrder);
			}

			@Override
			protected int compareValues(Object o1, Object o2) {
				return -super.compareValues(o1, o2);
			}

			@Override
			protected int nullCompareValue() {
				return 1;
			}
		}
	}

	@Override
	public Desc withArgument(SearchExpression newArgument) {
		return new Desc(newArgument);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
