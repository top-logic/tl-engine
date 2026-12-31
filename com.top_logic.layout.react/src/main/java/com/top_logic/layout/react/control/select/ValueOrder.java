/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.select;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.wrap.list.FastListElementComparator;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLCollator;

/**
 * The order the values of an unordered multi-valued attribute are displayed in, decided by what
 * each value is. Options offered in no order of their own stand in the same one.
 *
 * <ul>
 * <li>Classifiers of an enumeration stand in the order of the enumeration, those of an enumeration
 * that is not {@link TLEnumeration#isOrdered() ordered} in the order of their labels. Classifiers
 * of several enumerations are grouped by enumeration.</li>
 * <li>Other objects follow the classifiers, in the order of their labels.</li>
 * <li>The constants of a Java {@link Enum} follow the objects, in the order they are declared in.</li>
 * <li>Other values that are no objects - texts, numbers - come last and are not arranged: this order
 * considers them equal.</li>
 * </ul>
 *
 * <p>
 * The order depends on the values alone, so it can be applied without knowing the options they were
 * chosen from. Labels are compared in the language of the current user at the time of the comparison.
 * </p>
 *
 * <p>
 * Values are displayed through {@link #sorted(Collection, Comparator)}, which also gives values this
 * order considers equal a fixed place.
 * </p>
 */
public class ValueOrder implements Comparator<Object> {

	/**
	 * Gives objects an order considers equal - two persons of the same name - a place that does not
	 * depend on the order they are stored in. Objects without identifier follow all others.
	 */
	private static final Comparator<Object> BY_IDENTIFIER =
		Comparator.comparing(ValueOrder::identifier, Comparator.nullsLast(Comparator.naturalOrder()));

	private final LabelProvider _labels;

	private final Comparator<Object> _byLabel;

	/**
	 * Creates a {@link ValueOrder} comparing the labels any object is displayed with.
	 */
	public ValueOrder() {
		this(null);
	}

	/**
	 * Creates a {@link ValueOrder}.
	 *
	 * @param labels
	 *        The labels the values are displayed with, {@code null} for the labels any object is
	 *        displayed with.
	 */
	public ValueOrder(LabelProvider labels) {
		/* Without caching the labels: the order lives as long as the display using it, during which
		 * the values may be renamed. */
		this(labels, LabelComparator.newInstance(labelsOrDefault(labels)));
	}

	private ValueOrder(LabelProvider labels, Comparator<Object> byLabel) {
		_labels = labels;
		_byLabel = byLabel;
	}

	private static LabelProvider labelsOrDefault(LabelProvider labels) {
		return labels == null ? MetaResourceProvider.INSTANCE : labels;
	}

	@Override
	public int compare(Object left, Object right) {
		int result = Integer.compare(rank(left), rank(right));
		if (result != 0) {
			return result;
		}
		if (left instanceof TLClassifier leftClassifier && right instanceof TLClassifier rightClassifier) {
			return compareClassifiers(leftClassifier, rightClassifier);
		}
		if (left instanceof Enum<?> leftConstant && right instanceof Enum<?> rightConstant) {
			return compareConstants(leftConstant, rightConstant);
		}
		return left instanceof TLObject ? _byLabel.compare(left, right) : 0;
	}

	private static int compareConstants(Enum<?> left, Enum<?> right) {
		Class<?> leftType = left.getDeclaringClass();
		Class<?> rightType = right.getDeclaringClass();
		return leftType == rightType ? Integer.compare(left.ordinal(), right.ordinal())
			: leftType.getName().compareTo(rightType.getName());
	}

	private int compareClassifiers(TLClassifier left, TLClassifier right) {
		TLEnumeration leftOwner = left.getOwner();
		TLEnumeration rightOwner = right.getOwner();
		if (leftOwner.equals(rightOwner)) {
			return leftOwner.isOrdered() ? byPosition(left, right) : _byLabel.compare(left, right);
		}
		int result = byPosition(left, right);
		// Enumerations of different modules may have the same name.
		return result != 0 ? result
			: TLModelUtil.qualifiedName(leftOwner).compareTo(TLModelUtil.qualifiedName(rightOwner));
	}

	private static int byPosition(TLClassifier left, TLClassifier right) {
		return new FastListElementComparator(TLCollator.current()).compare(left, right);
	}

	private static int rank(Object value) {
		if (value instanceof TLClassifier) {
			return 0;
		}
		if (value instanceof TLObject) {
			return 1;
		}
		return value instanceof Enum<?> ? 2 : 3;
	}

	private static String identifier(Object value) {
		ObjectKey key = value instanceof TLObject object ? object.tId() : null;
		return key == null ? null : key.getObjectName().toExternalForm();
	}

	/**
	 * The given values in the order they are displayed in.
	 *
	 * <p>
	 * The {@link ReactDropdownSelectControl#isMasked(Object) masked} values follow all others in
	 * their given order: sorting them by their labels would disclose these labels by their
	 * position. Entries without a value, {@code null}, stand at the very end.
	 * </p>
	 *
	 * <p>
	 * An order by label compares the labels the values have now, see
	 * {@link #withCurrentLabels(Comparator)}.
	 * </p>
	 *
	 * @param values
	 *        The values, which are left as they are.
	 * @param order
	 *        The order of the values, {@code null} to keep the given one.
	 * @return A new list of the values.
	 */
	@SuppressWarnings("unchecked")
	public static List<Object> sorted(Collection<?> values, Comparator<?> order) {
		if (order == null || values.size() <= 1) {
			return new ArrayList<>(values);
		}
		List<Object> result = new ArrayList<>(values.size());
		List<Object> masked = new ArrayList<>();
		List<Object> empty = new ArrayList<>();
		for (Object value : values) {
			(value == null ? empty : ReactDropdownSelectControl.isMasked(value) ? masked : result).add(value);
		}
		result.sort(((Comparator<Object>) withCurrentLabels(order)).thenComparing(BY_IDENTIFIER));
		result.addAll(masked);
		result.addAll(empty);
		return result;
	}

	/**
	 * The given order for a single sort: an order by label compares the labels the objects have now.
	 *
	 * <p>
	 * A display keeps its order as long as it is displayed, while the objects compared by label may
	 * be renamed, see {@link LabelComparator#withCurrentLabels()}. Within the sort, each label is
	 * computed once.
	 * </p>
	 *
	 * @param order
	 *        The order to apply, {@code null} for none.
	 */
	public static Comparator<?> withCurrentLabels(Comparator<?> order) {
		if (order instanceof ValueOrder byValue) {
			LabelProvider labels = byValue._labels;
			return new ValueOrder(labels,
				LabelComparator.newCachingInstance(labelsOrDefault(labels)).withCurrentLabels());
		}
		return order instanceof LabelComparator byLabel ? byLabel.withCurrentLabels() : order;
	}

}
