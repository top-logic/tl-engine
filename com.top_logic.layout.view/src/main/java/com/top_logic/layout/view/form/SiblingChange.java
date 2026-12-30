/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.security.DiscoverRight;

/**
 * A change of the objects in a multiple reference that is stored with a new row: the code putting the
 * row somewhere, or running while the row is edited, has taken some of them out, has put others in, or
 * has changed their order. The new row itself is no part of the change.
 *
 * <p>
 * The change is {@link #applyTo(Object) applied} to the value stored when the row is saved, so that
 * a value others have added to the reference meanwhile stays.
 * </p>
 *
 * @param reference
 *        The changed reference.
 * @param before
 *        The stored objects the code has found in the reference.
 * @param after
 *        The objects the code has left there, without the new row.
 */
record SiblingChange(TLReference reference, List<Object> before, List<Object> after) {

	/**
	 * The change between the given values, {@code null} if there is none.
	 *
	 * <p>
	 * A stored object that the current user may not discover is not taken out by a value without it: a
	 * script reading the reference does not find such an object, so the value it writes lacks it.
	 * </p>
	 *
	 * @param stored
	 *        The stored objects the edited value derives from.
	 * @param edited
	 *        The objects of the reference as it is edited, without the new row.
	 */
	static SiblingChange between(TLReference reference, Collection<?> stored, List<Object> edited) {
		Set<Object> kept = new HashSet<>(edited);
		List<Object> before = new ArrayList<>();
		for (Object object : stored) {
			if (kept.contains(object) || DiscoverRight.isDiscoverable(object)) {
				before.add(object);
			}
		}
		return sameValues(reference, before, edited) ? null : new SiblingChange(reference, before, edited);
	}

	/**
	 * The given stored value of the reference with this change.
	 *
	 * @param stored
	 *        The value stored now. An object in it that the code has not seen stays, in an ordered
	 *        reference at its position.
	 */
	Object applyTo(Object stored) {
		Collection<?> values = SearchExpression.asList(stored);
		List<Object> result = sameValues(reference, before, values) ? existing(after) : merged(values);
		return stored instanceof Set<?> ? new LinkedHashSet<>(result) : result;
	}

	private List<Object> merged(Collection<?> stored) {
		Set<Object> seen = new HashSet<>(before);
		Set<Object> left = new HashSet<>(after);
		List<Object> result = new ArrayList<>();
		for (Object object : stored) {
			if (left.contains(object) || !seen.contains(object)) {
				result.add(object);
			}
		}
		if (reference.isOrdered()) {
			reorder(result, seen, left);
		}
		for (int n = 0; n < after.size(); n++) {
			Object object = after.get(n);
			if (seen.contains(object) || result.contains(object) || !exists(object)) {
				continue;
			}
			int index = reference.isOrdered() && n < after.size() - 1 ? position(result, after, n) : -1;
			result.add(index < 0 ? result.size() : index, object);
		}
		return result;
	}

	/**
	 * Applies a changed order of the known objects: these exchange their positions, every other object
	 * keeps its own one.
	 */
	private void reorder(List<Object> result, Set<Object> seen, Set<Object> left) {
		List<Object> order = after.stream().filter(seen::contains).toList();
		if (order.equals(before.stream().filter(left::contains).toList())) {
			return;
		}
		Set<Object> present = new HashSet<>(result);
		Iterator<Object> known = order.stream().filter(present::contains).iterator();
		Set<Object> moved = new HashSet<>(order);
		for (int n = 0; n < result.size() && known.hasNext(); n++) {
			if (moved.contains(result.get(n))) {
				result.set(n, known.next());
			}
		}
	}

	/**
	 * Where an object is inserted into the given values, so that it stands where the given order shows
	 * it: after the nearest object before it that is one of the values, or before the nearest one after
	 * it.
	 *
	 * @param values
	 *        The values to insert the object into.
	 * @param order
	 *        The objects in their order, with the one to insert.
	 * @param position
	 *        The position of the object to insert in the order.
	 * @return {@code -1} if none of the other objects is one of the values.
	 */
	static int position(List<?> values, List<?> order, int position) {
		for (int n = position - 1; n >= 0; n--) {
			int before = values.indexOf(order.get(n));
			if (before >= 0) {
				return before + 1;
			}
		}
		for (int n = position + 1; n < order.size(); n++) {
			int after = values.indexOf(order.get(n));
			if (after >= 0) {
				return after;
			}
		}
		return -1;
	}

	private static List<Object> existing(List<Object> objects) {
		return new ArrayList<>(objects.stream().filter(SiblingChange::exists).toList());
	}

	private static boolean exists(Object object) {
		return !(object instanceof TLObject model) || model.tValid();
	}

	private static boolean sameValues(TLReference reference, List<Object> values, Collection<?> others) {
		return reference.isOrdered() ? values.equals(new ArrayList<>(others))
			: values.size() == others.size() && new HashSet<>(values).equals(new HashSet<>(others));
	}

}
