/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.HashSet;
import java.util.Set;

import com.top_logic.layout.view.model.ReadValues;
import com.top_logic.model.TLStructuredTypePart;

/**
 * The attributes a computation of a form has read, to find out whether the change of an attribute
 * makes the computation outdated.
 *
 * <p>
 * An attribute and its overrides share one value on an object, see {@link TLObjectOverlay}, and a
 * computation may read this value through another of them than the one the change is announced for.
 * An attribute therefore counts as read when it or an attribute sharing its value was read, as
 * {@link ReadValues#sameAttribute(TLStructuredTypePart, TLStructuredTypePart)} compares them.
 * </p>
 *
 * <p>
 * A field skipping the announcement of its own change compares the exact attribute instead: an
 * announcement names no object, so another attribute of the same definition may have changed on
 * another object, whose value the computation has read.
 * </p>
 *
 * @see ObservedComputation#recordAttributes(ReadAttributes)
 */
final class ReadAttributes {

	/** The {@link TLStructuredTypePart#getDefinition() definitions} of the attributes read. */
	private final Set<TLStructuredTypePart> _definitions = new HashSet<>();

	/**
	 * Records that the given attribute was read.
	 */
	void record(TLStructuredTypePart attribute) {
		_definitions.add(attribute.getDefinition());
	}

	/**
	 * Whether the given attribute, one it overrides, or an override of it was read.
	 */
	boolean contains(TLStructuredTypePart attribute) {
		return _definitions.contains(attribute.getDefinition());
	}

	/**
	 * Whether no attribute was read.
	 */
	boolean isEmpty() {
		return _definitions.isEmpty();
	}

	/**
	 * Forgets the attributes read, before the computation runs again.
	 */
	void clear() {
		_definitions.clear();
	}

}
