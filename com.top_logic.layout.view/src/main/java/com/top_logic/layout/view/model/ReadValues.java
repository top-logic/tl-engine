/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelChangeEvent.ChangeType;
import com.top_logic.model.util.Pointer;

/**
 * The attribute values a computation has read, with the values they had, to find out whether the
 * computation would see other values now.
 *
 * <p>
 * The attributes are those the {@link TracingScope#getTrace() trace} of the computation reports.
 * Their values are compared, so a change of an attribute that was not read, and a change that
 * leaves the values read as they are, is none. Values are compared as values of their attribute, see
 * {@link TLObjectOverlay#isChange(TLStructuredTypePart, Object, Object)}.
 * </p>
 */
public final class ReadValues {

	/** Remembered for an attribute of an object that was deleted already. */
	private static final Object DELETED = new Object();

	private final OverlayLookup _overlays;

	private final Map<Pointer, Object> _values = new LinkedHashMap<>();

	/**
	 * Creates {@link ReadValues} without values.
	 *
	 * @param overlays
	 *        The edits the computation sees, {@code null} for a computation reading the stored
	 *        values.
	 */
	public ReadValues(OverlayLookup overlays) {
		_overlays = overlays;
	}

	/**
	 * Remembers the current values of the given attributes. An attribute remembered already keeps
	 * its value.
	 *
	 * <p>
	 * To be called when the computation has completed, not from its trace: remembering a computed
	 * attribute computes it.
	 * </p>
	 */
	public void remember(Collection<Pointer> attributes) {
		for (Pointer attribute : attributes) {
			if (!_values.containsKey(attribute)) {
				_values.put(attribute, currentValue(attribute));
			}
		}
	}

	/**
	 * Whether one of the attributes has another value than remembered, or its object was deleted.
	 */
	public boolean changed() {
		for (Map.Entry<Pointer, Object> entry : _values.entrySet()) {
			if (changed(entry)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the given attribute has another value than remembered on one of the objects it was
	 * read from.
	 *
	 * @param attribute
	 *        The attribute that was written. The values of other attributes are not compared.
	 */
	public boolean changed(TLStructuredTypePart attribute) {
		for (Map.Entry<Pointer, Object> entry : _values.entrySet()) {
			if (sameAttribute(entry.getKey().attribute(), attribute) && changed(entry)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the given commit deleted one of the objects read, or changed one of the values read.
	 */
	public boolean affectedBy(ModelChangeEvent event) {
		for (Map.Entry<Pointer, Object> entry : _values.entrySet()) {
			TLObject object = entry.getKey().object();
			if (object.tId() == null) {
				// An object without identity is named by no change event.
				continue;
			}
			ChangeType change = event.getChange(object);
			if (change == ChangeType.DELETED) {
				return true;
			}
			// An object read before its creation was delivered may have changed since.
			if ((change == ChangeType.UPDATED || change == ChangeType.CREATED) && changed(entry)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The objects with an identity that were read, each once.
	 */
	public List<TLObject> objects() {
		Map<ObjectKey, TLObject> result = new LinkedHashMap<>();
		for (Pointer attribute : _values.keySet()) {
			ObjectKey key = attribute.object().tId();
			if (key != null) {
				result.putIfAbsent(key, attribute.object());
			}
		}
		return new ArrayList<>(result.values());
	}

	/**
	 * Whether the given attributes are the same, or one overrides the other.
	 */
	public static boolean sameAttribute(TLStructuredTypePart first, TLStructuredTypePart second) {
		return first == second || first.getDefinition() == second.getDefinition();
	}

	/**
	 * Whether the given attributes of the given objects hold the same value: the objects are the
	 * {@link #sameObject(TLObject, TLObject) same}, and the attributes are the
	 * {@link #sameAttribute(TLStructuredTypePart, TLStructuredTypePart) same}.
	 */
	public static boolean sameValue(TLObject firstObject, TLStructuredTypePart firstAttribute, TLObject secondObject,
			TLStructuredTypePart secondAttribute) {
		return sameObject(firstObject, secondObject) && sameAttribute(firstAttribute, secondAttribute);
	}

	/**
	 * Whether the given objects are the same, or edit the same object: the buffer of an object
	 * stands for the object, also a buffer over another buffer.
	 *
	 * @param first
	 *        The one object, {@code null} for none, which is the same as no object.
	 * @param second
	 *        The other object, {@code null} for none.
	 *
	 * @implNote Compares the edited objects by reference: an object that is not stored yet has no
	 *           identity to compare.
	 */
	public static boolean sameObject(TLObject first, TLObject second) {
		return first != null && TLFormObjectBase.editedObject(first) == TLFormObjectBase.editedObject(second);
	}

	private boolean changed(Map.Entry<Pointer, Object> entry) {
		return TLObjectOverlay.isChange(entry.getKey().attribute(), currentValue(entry.getKey()), entry.getValue());
	}

	/**
	 * Reads the value of an attribute as the computation does, but not recorded by a
	 * {@link TracingScope} the caller may have open.
	 */
	private Object currentValue(Pointer attribute) {
		if (!attribute.object().tValid()) {
			return DELETED;
		}
		try (TracingScope scope = TracingScope.open(null, _overlays)) {
			return snapshot(attribute.getValue());
		}
	}

	/**
	 * A copy of a collection value that does not follow later changes of the value read.
	 */
	private static Object snapshot(Object value) {
		return value instanceof Collection<?> collection ? new ArrayList<>(collection) : value;
	}

}
