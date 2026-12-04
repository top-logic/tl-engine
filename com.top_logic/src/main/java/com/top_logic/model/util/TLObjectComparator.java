/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.util;

import java.text.Collator;
import java.util.Comparator;

import com.top_logic.basic.col.ComparableComparator;
import com.top_logic.basic.col.ValueOrder;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLObject;
import com.top_logic.util.TLContext;

/**
 * The default order of {@link TLObject}s.
 *
 * <ol>
 * <li>Invalid objects (see {@link TLObject#tValid()}) are ordered after all valid ones.</li>
 * <li>Two {@link TLClassifier}s of the same {@link TLEnumeration#isOrdered() ordered}
 * {@link TLEnumeration} are ordered by their {@link TLClassifier#getIndex() index}.</li>
 * <li>Other objects are ordered by their labels (see {@link MetaLabelProvider}), compared with a
 * {@link Collator} of the {@link TLContext#getLocale() current locale}. An object without label is
 * ordered after the objects with label.</li>
 * <li>Objects with equal labels are ordered by their identity, see
 * {@link #compareIdentity(TLObject, TLObject)}.</li>
 * </ol>
 *
 * <p>
 * Distinct objects are never equal in this order, so it can be used in sorted sets and maps.
 * </p>
 *
 * <p>
 * The generic value comparator {@link ComparableComparator} and the comparison in TL-Script use
 * this order for objects.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class TLObjectComparator implements Comparator<TLObject> {

	/**
	 * Singleton {@link TLObjectComparator} instance.
	 */
	public static final TLObjectComparator INSTANCE = new TLObjectComparator();

	private TLObjectComparator() {
		// Singleton constructor.
	}

	@Override
	public int compare(TLObject o1, TLObject o2) {
		if (o1 == o2) {
			return 0;
		}

		boolean valid1 = o1.tValid();
		boolean valid2 = o2.tValid();
		if (!valid1) {
			if (!valid2) {
				return compareIdentityHash(o1, o2);
			}
			return 1;
		}
		if (!valid2) {
			return -1;
		}

		if (o1 instanceof TLClassifier c1 && o2 instanceof TLClassifier c2) {
			TLEnumeration enumeration = c1.getOwner();
			if (enumeration.equals(c2.getOwner()) && enumeration.isOrdered()) {
				int result = Integer.compare(c1.getIndex(), c2.getIndex());
				if (result != 0) {
					return result;
				}
			}
		}

		int result = compareLabels(MetaLabelProvider.INSTANCE.getLabel(o1), MetaLabelProvider.INSTANCE.getLabel(o2));
		if (result != 0) {
			return result;
		}
		return compareIdentity(o1, o2);
	}

	private static int compareLabels(String label1, String label2) {
		if (label1 == null) {
			return label2 == null ? 0 : 1;
		}
		if (label2 == null) {
			return -1;
		}
		return Collator.getInstance(TLContext.getLocale()).compare(label1, label2);
	}

	/**
	 * Stable order of two distinct objects that are equal otherwise.
	 *
	 * <p>
	 * Two persistent objects are ordered by their {@link TLObject#tId() object keys}. A persistent
	 * object is ordered before a {@link TLObject#tTransient() transient} one. Two transient objects
	 * are ordered by their {@link System#identityHashCode(Object) identity hash codes}, which is
	 * stable as long as the objects live.
	 * </p>
	 */
	public static int compareIdentity(TLObject left, TLObject right) {
		boolean leftPersistent = !left.tTransient();
		boolean rightPersistent = !right.tTransient();
		if (leftPersistent) {
			if (rightPersistent) {
				return left.tId().toString().compareTo(right.tId().toString());
			}
			return -1;
		}
		if (rightPersistent) {
			return 1;
		}
		return compareIdentityHash(left, right);
	}

	private static int compareIdentityHash(TLObject left, TLObject right) {
		return Integer.compare(System.identityHashCode(left), System.identityHashCode(right));
	}

	/**
	 * {@link ValueOrder} applying the {@link TLObjectComparator} to {@link TLObject} values in
	 * {@link ComparableComparator}.
	 */
	public static final class Registration implements ValueOrder {

		/**
		 * Creates a {@link Registration}, called by the {@link java.util.ServiceLoader}.
		 */
		public Registration() {
			super();
		}

		@Override
		public boolean appliesTo(Object value) {
			return value instanceof TLObject;
		}

		@Override
		public int compareValues(Object value1, Object value2) {
			return INSTANCE.compare((TLObject) value1, (TLObject) value2);
		}

	}

}
