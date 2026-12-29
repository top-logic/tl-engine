/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.DiscoverRight;

/**
 * The inputs of the user dropped by one {@link RightsRecheck#recheck() check of the rights}, with
 * the reason why the user may not save each of them any longer.
 */
final class DroppedInputs {

	/**
	 * The attributes of a stored object whose inputs were dropped for the same reason.
	 */
	private record Values(TLObject object, ResKey reason) {
		// Pure data.
	}

	private final Map<Values, Set<TLStructuredTypePart>> _values = new LinkedHashMap<>();

	/** The messages about objects not created and not deleted. */
	private final Set<ResKey> _others = new LinkedHashSet<>();

	/**
	 * Forgets all inputs.
	 */
	void clear() {
		_values.clear();
		_others.clear();
	}

	/**
	 * An input in the given attribute is dropped, because the user may not write the attribute.
	 *
	 * @see #addValue(TLObject, TLStructuredTypePart, TLStructuredTypePart)
	 */
	void addValue(TLObject object, TLStructuredTypePart part) {
		addValue(object, part, part);
	}

	/**
	 * An input in the given attribute is dropped, because the user may not write the attribute.
	 *
	 * @param object
	 *        The object holding the attribute, or the buffer editing it.
	 * @param part
	 *        The attribute holding the input, which the user may not write.
	 * @param enteredPart
	 *        The attribute the user knows the input by, which the message names.
	 */
	void addValue(TLObject object, TLStructuredTypePart part, TLStructuredTypePart enteredPart) {
		TLObject stored = TLFormObjectBase.editedObject(object);
		ResKey reason = StoreRights.writeRefusal(stored, part);
		if (reason != null) {
			_values.computeIfAbsent(new Values(stored, reason), x -> new LinkedHashSet<>())
				.add(enteredPart.getDefinition());
		}
	}

	/**
	 * A new object is dropped, because the user may not create it.
	 *
	 * @param reason
	 *        Why the user may not create an object of the type.
	 */
	void addCreation(TLClass type, ResKey reason) {
		_others.add(I18NConstants.INPUT_DISCARDED_CREATION__TYPE_REASON.fill(type, reason));
	}

	/**
	 * An object that was removed comes back, because the user may not delete it.
	 *
	 * @param object
	 *        The stored object.
	 * @param reason
	 *        Why the user may not delete it.
	 */
	void addDeletion(TLObject object, ResKey reason) {
		_others.add(I18NConstants.INPUT_DISCARDED_DELETION__OBJECT_REASON.fill(displayed(object), reason));
	}

	/**
	 * What was dropped and why, one message for the attributes of an object and for each object not
	 * created or not deleted; empty if nothing was dropped.
	 */
	List<ResKey> messages() {
		List<ResKey> result = new ArrayList<>();
		for (Map.Entry<Values, Set<TLStructuredTypePart>> entry : _values.entrySet()) {
			List<String> attributes = entry.getValue().stream().map(MetaLabelProvider.INSTANCE::getLabel).toList();
			result.add(I18NConstants.INPUT_DISCARDED_VALUES__OBJECT_ATTRIBUTES_REASON.fill(
				displayed(entry.getKey().object()), StringServices.join(attributes, ", "), entry.getKey().reason()));
		}
		result.addAll(_others);
		return result;
	}

	/**
	 * What names the given object in a message: its type, if the user may not discover the object.
	 */
	private static Object displayed(TLObject object) {
		return DiscoverRight.isMasked(object) ? object.tType() : object;
	}

}
