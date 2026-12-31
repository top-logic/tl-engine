/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import com.top_logic.basic.col.NumberComparator;
import com.top_logic.knowledge.wrap.list.FastListElementComparator;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.Visitor;
import com.top_logic.util.TLCollator;

/**
 * {@link SearchExpression} representing a comparison operation between {@link #getLeft()} and
 * {@link #getRight()}.
 * 
 * <p>
 * The result of the operation is smaller than zero, zero, or greater than zero, if the left value
 * is smaller, equal, or greater that the right value.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class Compare extends BinaryOperation implements BooleanExpression {

	/**
	 * Creates a {@link Compare}.
	 * 
	 * @param left
	 *        See {@link #getLeft()}.
	 * @param right
	 *        See {@link #getRight()}.
	 */
	Compare(SearchExpression left, SearchExpression right) {
		super(left, right);
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Object left = getLeft().evalWith(definitions, args);
		Object right = getRight().evalWith(definitions, args);
		
		return compute(left, right);
	}

	/**
	 * Actually computes the comparison based on the given concret values.
	 */
	public final Number compute(Object left, Object right) {
		return toNumber(Cmp.NULL_LARGEST.compare(left, right));
	}

	/**
	 * Whether {@link Compare comparing} the given value may have another result for a user with
	 * another language.
	 * 
	 * <p>
	 * A comparison of such values must not be computed before the script is executed.
	 * </p>
	 * 
	 * @see CompareOp#isLanguageDependent(Object)
	 */
	public static boolean isLanguageDependent(Object value) {
		return isLanguageDependent(value, TextOrder.LANGUAGE);
	}

	/**
	 * Whether comparing the given value with texts in the given order depends on the language.
	 */
	static boolean isLanguageDependent(Object value, TextOrder textOrder) {
		if (value instanceof Collection<?> values) {
			return values.stream().anyMatch(element -> isLanguageDependent(element, textOrder));
		}
		if (value instanceof String) {
			return textOrder == TextOrder.LANGUAGE;
		}
		if (value instanceof Desc.Descending descending) {
			return isLanguageDependent(descending.getKey(), textOrder);
		}
		return !(value == null || value instanceof Number || value instanceof Boolean || value instanceof Date);
	}

	@Override
	public <R, A> R visit(Visitor<R, A> visitor, A arg) {
		return visitor.visitCompare(this, arg);
	}

	/**
	 * Compares two potentially <code>null</code> {@link Comparable}s or {@link TLObject}s in a way
	 * that <code>null</code> is the greatest (or smallest) value.
	 * 
	 * <p>
	 * Two {@link TLClassifier}s are compared with a {@link FastListElementComparator}: classifiers
	 * of an ordered enumeration by their position, otherwise by label. Other {@link TLObject}s are
	 * compared by their labels (see {@link MetaLabelProvider}) in the language of the current user.
	 * Objects with equal labels are considered equal.
	 * </p>
	 * 
	 * <p>
	 * Two texts are compared in the language of the current user, too, except by {@link #NULL_SMALLEST},
	 * which compares their character codes.
	 * </p>
	 */
	public static abstract class Cmp implements Comparator<Object> {

		private final TextOrder _textOrder;

		/**
		 * The {@link Compare.Cmp} deciding the conditions of {@link CompareOp}: <code>null</code> is
		 * the smallest value and texts are compared by their character codes.
		 */
		public static final Cmp NULL_SMALLEST = new Cmp(TextOrder.CODE) {
			@Override
			protected int nullCompareValue() {
				return -1;
			}
		};

		/**
		 * The {@link Compare.Cmp} for sorting: <code>null</code> is the largest value and texts are
		 * compared in the language of the current user.
		 */
		public static final Cmp NULL_LARGEST = new Cmp(TextOrder.LANGUAGE) {
			@Override
			protected int nullCompareValue() {
				return 1;
			}
		};

		/**
		 * Creates a {@link Cmp}.
		 * 
		 * @param textOrder
		 *        How two texts are compared.
		 */
		Cmp(TextOrder textOrder) {
			_textOrder = textOrder;
		}

		@Override
		public int compare(Object o1, Object o2) {
			return compareNull(o1, o2);
		}

		/**
		 * Comparison of two potentially <code>null</code> values.
		 */
		protected final int compareNull(Object o1, Object o2) {
			if (o1 == null) {
				if (o2 == null) {
					return 0;
				} else {
					return nullCompareValue();
				}
			} else {
				if (o2 == null) {
					return -nullCompareValue();
				} else {
					return compareValues(o1, o2);
				}
			}
		}

		/**
		 * Comparison result of <code>null</code> and a non-<code>null</code> value.
		 */
		protected abstract int nullCompareValue();

		/**
		 * Compares two non-<code>null</code> values synthesizing compare semantics for
		 * {@link List}s.
		 *
		 * @param o1
		 *        The first compare key.
		 * @param o2
		 *        The second compare key.
		 * @return The comparison result for the compare keys.
		 */
		protected int compareValues(Object o1, Object o2) {
			if (o1 instanceof List<?>) {
				if (o2 instanceof List<?>) {
					return compareList(asList(o1), asList(o2));
				} else {
					return compareDirect(first(asList(o1)), o2);
				}
			} else {
				if (o2 instanceof List<?>) {
					return compareDirect(o1, first(asList(o2)));
				} else {
					return compareDirect(o1, o2);
				}
			}
		}

		private List<?> asList(Object key) {
			return (List<?>) key;
		}

		@SuppressWarnings({ "rawtypes", "unchecked" })
		private int compareDirect(Object key1, Object key2) {
			if (key1 instanceof String text1 && key2 instanceof String text2) {
				return _textOrder.compare(text1, text2);
			}
			if (key1 instanceof Desc.Descending descending1 && key2 instanceof Desc.Descending descending2) {
				return descending1.compareTo(descending2, _textOrder);
			}
			if (key1 instanceof Number && key2 instanceof Number) {
				return NumberComparator.INSTANCE.compare((Number) key1, (Number) key2);
			}
			if (key1 instanceof TLClassifier classifier1 && key2 instanceof TLClassifier classifier2) {
				return new FastListElementComparator(TLCollator.current()).compare(classifier1, classifier2);
			}
			if (key1 instanceof TLObject && key2 instanceof TLObject) {
				return LabelComparator.newInstance(MetaLabelProvider.INSTANCE).compare(key1, key2);
			}
			return ((Comparable) key1).compareTo(key2);
		}

		private static <T> T first(List<T> list) {
			if (list.isEmpty()) {
				return null;
			} else {
				return list.get(0);
			}
		}

		private int compareList(List<?> list1, List<?> list2) {
			int length1 = list1.size();
			int lenght2 = list2.size();
			for (int n = 0, cnt = Math.min(length1, lenght2); n < cnt; n++) {
				int elementResult = compareNull(list1.get(n), list2.get(n));
				if (elementResult != 0) {
					return elementResult;
				}
			}
			return length1 < lenght2 ? -1 : length1 > lenght2 ? 1 : 0;
		}
	}

}
