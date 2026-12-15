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

	private final Set<EqualityRedirect<E>> _elements = new LinkedHashSet<>();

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

	private static <T> EqualityRedirect<T> redirect(T element) {
		return new EqualityRedirect<>(element, AttributeValueEquality.INSTANCE);
	}

	@Override
	public boolean add(E element) {
		return _elements.add(redirect(element));
	}

	@Override
	public boolean contains(Object element) {
		return _elements.contains(redirect(element));
	}

	@Override
	public boolean remove(Object element) {
		return _elements.remove(redirect(element));
	}

	@Override
	public void clear() {
		_elements.clear();
	}

	@Override
	public int size() {
		return _elements.size();
	}

	@Override
	public Iterator<E> iterator() {
		Iterator<EqualityRedirect<E>> elements = _elements.iterator();
		return new Iterator<>() {
			@Override
			public boolean hasNext() {
				return elements.hasNext();
			}

			@Override
			public E next() {
				return elements.next().getValue();
			}

			@Override
			public void remove() {
				elements.remove();
			}
		};
	}

}
