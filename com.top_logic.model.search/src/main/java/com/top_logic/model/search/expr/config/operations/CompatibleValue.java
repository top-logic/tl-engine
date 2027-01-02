/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import com.top_logic.basic.func.misc.IsEmpty;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Check whether a value can be assigned to a variable of a type or to an attribute.
 *
 * @see ModelFunctions#isCompatibleValue(Object, Object)
 */
final class CompatibleValue {

	private CompatibleValue() {
		// Only static methods.
	}

	/**
	 * Whether the given value, or all elements of the given collection, are compatible with the given type
	 * or attribute.
	 */
	static boolean check(Object value, Object target) {
		return value instanceof Collection<?> collection ? checkCollection(collection, target)
			: isCompatible(value, target);
	}

	private static boolean checkCollection(Collection<?> collection, Object target) {
		// First check if target supports collections
		if (target instanceof TLStructuredTypePart) {
			TLStructuredTypePart part = (TLStructuredTypePart) target;

			// Check if the empty collection is allowed for mandatory fields
			if (collection.isEmpty()) {
				return !part.isMandatory();
			}
			
			// For multiple references, check for duplicates if not a bag
			if (part.isMultiple() && !part.isBag() && (part instanceof TLReference) && hasDuplicates(collection)) {
				return false;
			}

			if (!part.isMultiple() && collection.size() != 1) {
				// Non-multiple parts only accept collections with exactly one element
					return false;
			}

			// For mandatory multiple parts, we need at least one valid entry and no invalid
			// entries
			if (part.isMandatory() && part.isMultiple()) {
				boolean hasValidEntry = false;

				for (Object item : collection) {
					if (item == null) {
						continue;
					}

					if (!isCompatible(item, part)) {
						return false; // Found an invalid entry
					}

					hasValidEntry = true; // Found at least one valid entry
				}

				return hasValidEntry;
			}
		}

		// Then check each item
		for (Object item : collection) {
			if (!isCompatible(item, target)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Checks compatibility between a single value and a target {@link TLType}.
	 * 
	 * @param valueToCheck
	 *        single value to check compatibility
	 * @param target
	 *        type definition to check against
	 * @return true if compatible, false otherwise
	 * @throws TopLogicException
	 *         if target is of unexpected type
	 */
	private static boolean isCompatible(Object valueToCheck, Object target) {
		// Handle the TLStructuredTypePart case first
		if (target instanceof TLStructuredTypePart) {
			return handleStructuredTypePart(valueToCheck, (TLStructuredTypePart) target);
		}

		// Then handle the type-based cases
		if (target instanceof TLClass) {
			return checkAgainstClass(valueToCheck, (TLClass) target);
		} else if (target instanceof TLPrimitive) {
			return checkAgainstPrimitive(valueToCheck, (TLPrimitive) target);
		} else {
			throw new TopLogicException(
				I18NConstants.ERROR_WRONG_TARGET__ISCOMPATIBLEVALUE.fill(asString(valueToCheck), asString(target)));
		}
	}

	/**
	 * Checks compatibility with a {@link TLStructuredTypePart}.
	 * 
	 * @param valueToCheck
	 *        value to check
	 * @param part
	 *        structured type part to check against
	 * @return true if compatible, false otherwise
	 */
	private static boolean handleStructuredTypePart(Object valueToCheck, TLStructuredTypePart part) {
		// Check mandatory constraint
		if (IsEmpty.isEmpty(valueToCheck)) {
			return !part.isMandatory();
		}

		// Check against the actual type
		TLType type = part.getType();
		if (type instanceof TLClass) {
			return checkAgainstClass(valueToCheck, (TLClass) type);
		} else if (type instanceof TLPrimitive) {
			return checkAgainstPrimitive(valueToCheck, (TLPrimitive) type);
		}

		return false;
	}

	/**
	 * Checks compatibility with a {@link TLClass}.
	 * 
	 * @param valueToCheck
	 *        value to check
	 * @param typeClass
	 *        class to check against
	 * @return true if compatible, false otherwise
	 */
	private static boolean checkAgainstClass(Object valueToCheck, TLClass typeClass) {
		// Only TLObjects can be compatible with classes
		if (valueToCheck instanceof TLObject) {
			TLObject tlObject = (TLObject) valueToCheck;
			return TLModelUtil.isCompatibleType(typeClass, tlObject.tType());
		}
		return false;
	}

	/**
	 * Checks compatibility with a {@link TLPrimitive}.
	 * 
	 * @param valueToCheck
	 *        value to check
	 * @param primitive
	 *        primitive type to check against
	 * @return true if compatible, false otherwise
	 */
	private static boolean checkAgainstPrimitive(Object valueToCheck, TLPrimitive primitive) {
		// TLObjects are never compatible with primitive types
		if (valueToCheck instanceof TLObject) {
			return false;
		}
		return primitive.getStorageMapping().isCompatible(valueToCheck);
	}

	/**
	 * Checks if a collection contains duplicate values.
	 * 
	 * @param collection
	 *        the collection to check
	 * @return true if the collection contains duplicates, false otherwise
	 */
	private static boolean hasDuplicates(Collection<?> collection) {
		Set<Object> uniqueItems = new HashSet<>();

		// Count null values separately
		int nullCount = 0;

		for (Object item : collection) {
			if (item == null) {
				nullCount++;
				if (nullCount > 1) {
					return true; // Found duplicate null
				}
			} else if (!uniqueItems.add(item)) {
				return true; // Found duplicate non-null
			}
		}

		return false;
	}

}
