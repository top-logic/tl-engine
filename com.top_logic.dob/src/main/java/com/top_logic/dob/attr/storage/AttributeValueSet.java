/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.dob.attr.storage;

import java.util.AbstractSet;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.col.equal.EqualityRedirect;
import com.top_logic.basic.io.binary.BinaryData;

/**
 * Modifiable {@link Set} of attribute values in insertion order, whose elements are told apart by
 * {@link AttributeValueEquality}.
 *
 * <p>
 * In contrast to a {@link LinkedHashSet}, files with equal content but another name or content type
 * are different elements. A copy of this set into a set based on {@link BinaryData#equals(Object)}
 * keeps only one of them.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class AttributeValueSet<E> extends AbstractSet<E> {

	/** The {@link AttributeValueEquality#key(Object) keys} of the elements. */
	private final Set<Object> _keys = new LinkedHashSet<>();

	/**
	 * Creates an empty {@link AttributeValueSet}.
	 */
	public AttributeValueSet() {
		super();
	}

	/**
	 * Creates an {@link AttributeValueSet} with the given elements.
	 */
	public AttributeValueSet(Collection<? extends E> elements) {
		addAll(elements);
	}

	/**
	 * A modifiable copy of the given values in their order, without duplicates.
	 *
	 * @return An {@link AttributeValueSet} for values containing files, so that each of them is kept
	 *         that differs in name or content type. Otherwise a {@link LinkedHashSet}.
	 */
	public static <T> Set<T> copyOf(Collection<? extends T> values) {
		return AttributeValueEquality.containsFile(values) ? new AttributeValueSet<>(values) : new LinkedHashSet<>(values);
	}

	/**
	 * The values of both collections, without duplicates.
	 *
	 * @see CollectionUtil#union(Collection, Collection)
	 */
	public static <T> Set<T> union(Collection<? extends T> left, Collection<? extends T> right) {
		if (!AttributeValueEquality.containsFile(left) && !AttributeValueEquality.containsFile(right)) {
			return CollectionUtil.union(left, right);
		}
		Set<T> result = new AttributeValueSet<>(left);
		result.addAll(right);
		return result;
	}

	/**
	 * The values contained in both collections, without duplicates.
	 *
	 * @return Neither guaranteed to be modifiable, nor to be a copy.
	 *
	 * @see CollectionUtil#intersection(Collection, Collection)
	 */
	public static <T> Set<T> intersection(Collection<T> left, Collection<T> right) {
		if (!AttributeValueEquality.containsFile(left) || !AttributeValueEquality.containsFile(right)) {
			return CollectionUtil.intersection(left, right);
		}
		Set<T> result = new AttributeValueSet<>(left);
		result.retainAll(new AttributeValueSet<>(right));
		return result;
	}

	@Override
	public boolean add(E element) {
		return _keys.add(AttributeValueEquality.key(element));
	}

	@Override
	public boolean contains(Object element) {
		return _keys.contains(AttributeValueEquality.key(element));
	}

	@Override
	public boolean remove(Object element) {
		return _keys.remove(AttributeValueEquality.key(element));
	}

	@Override
	public void clear() {
		_keys.clear();
	}

	@Override
	public int size() {
		return _keys.size();
	}

	@Override
	public Iterator<E> iterator() {
		Iterator<Object> keys = _keys.iterator();
		return new Iterator<>() {
			@Override
			public boolean hasNext() {
				return keys.hasNext();
			}

			@Override
			@SuppressWarnings("unchecked")
			public E next() {
				return (E) value(keys.next());
			}

			@Override
			public void remove() {
				keys.remove();
			}
		};
	}

	private static Object value(Object key) {
		return key instanceof EqualityRedirect<?> redirect ? redirect.getValue() : key;
	}

}
