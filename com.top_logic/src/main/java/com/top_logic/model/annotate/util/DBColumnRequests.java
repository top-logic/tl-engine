/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.util;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.config.annotation.WithDBIndex;
import com.top_logic.model.util.TLModelUtil;

/**
 * Evaluation of the {@link WithDBColumns} annotations of a model.
 *
 * <p>
 * The rules are described at {@link WithDBColumns} and {@link WithDBIndex}.
 * </p>
 */
public class DBColumnRequests {

	/**
	 * Whether the given property requests a column in the table of the objects of the given type.
	 *
	 * <p>
	 * The result does not consider whether the storage of the property can use a column.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects.
	 * @param part
	 *        The part of the given type, may be inherited.
	 */
	public static boolean requestsColumn(TLType type, TLStructuredTypePart part) {
		Boolean decision = getDecision(part);
		if (decision != null) {
			return decision.booleanValue();
		}
		if (!(type instanceof TLClass objectType) || !(part.getDefinition().getOwner() instanceof TLClass owner)) {
			return false;
		}
		for (TLClass generalization : TLModelUtil.getReflexiveTransitiveGeneralizations(objectType)) {
			if (Boolean.TRUE.equals(getLocalValue(generalization)) && generalization != owner
				&& TLModelUtil.getReflexiveTransitiveGeneralizations(generalization).contains(owner)) {
				return true;
			}
		}
		return Boolean.TRUE.equals(getDefault(owner));
	}

	/**
	 * Whether the values of the given reference are requested to be stored in a table column instead
	 * of a link table.
	 *
	 * <p>
	 * Only an annotation of the reference itself or of the part it overrides decides, the defaults of
	 * the types do not apply to references.
	 * </p>
	 */
	public static boolean requestsInlineStorage(TLReference reference) {
		return Boolean.TRUE.equals(getDecision(reference));
	}

	/**
	 * The name of the column given by the {@link WithDBColumns} annotation of the given part or of
	 * the part it overrides.
	 *
	 * @return <code>null</code>, if there is no explicit name.
	 *
	 * @see WithDBColumns#getName()
	 */
	public static String getColumnName(TLStructuredTypePart part) {
		WithDBColumns annotation = part.getAnnotationLocal(WithDBColumns.class);
		if (annotation != null && annotation.getName() != null) {
			return annotation.getName();
		}
		TLStructuredTypePart overridden = getOverridden(part);
		return overridden == null ? null : getColumnName(overridden);
	}

	/**
	 * Whether the given part requests an index for its column.
	 *
	 * <p>
	 * The result does not consider whether the part has a column.
	 * </p>
	 *
	 * @see WithDBIndex
	 */
	public static boolean requestsIndex(TLStructuredTypePart part) {
		return getIndexRequest(part) != null;
	}

	/**
	 * The part with the {@link WithDBIndex} annotation that requests an index for the column of the
	 * given part.
	 *
	 * @return The given part or one that it overrides, <code>null</code> if no index is requested.
	 */
	public static TLStructuredTypePart getIndexRequest(TLStructuredTypePart part) {
		WithDBIndex annotation = part.getAnnotationLocal(WithDBIndex.class);
		if (annotation != null) {
			return annotation.getValue() ? part : null;
		}
		TLStructuredTypePart overridden = getOverridden(part);
		return overridden == null ? null : getIndexRequest(overridden);
	}

	/**
	 * The decision made for the given part itself or for the part it overrides.
	 *
	 * @return <code>null</code>, if the defaults of the types decide.
	 */
	private static Boolean getDecision(TLStructuredTypePart part) {
		Boolean value = getLocalValue(part);
		if (value != null) {
			return value;
		}
		TLStructuredTypePart overridden = getOverridden(part);
		return overridden == null ? null : getDecision(overridden);
	}

	private static TLStructuredTypePart getOverridden(TLStructuredTypePart part) {
		if (!(part instanceof TLClassPart classPart)) {
			return null;
		}
		Set<TLClassPart> overridden = TLModelUtil.getOverriddenParts(classPart);
		return overridden.isEmpty() ? null : overridden.iterator().next();
	}

	/**
	 * The default for the properties added by the given type.
	 *
	 * @return <code>null</code>, if neither the type nor a generalization has a decision, or if the
	 *         type has a {@link #getConflictingDefaults(TLClass) conflict}.
	 */
	public static Boolean getDefault(TLClass type) {
		Boolean value = getLocalValue(type);
		if (value != null) {
			return value;
		}
		Boolean result = null;
		for (TLClass generalization : type.getGeneralizations()) {
			Boolean inherited = getDefault(generalization);
			if (inherited == null) {
				continue;
			}
			if (result != null && !result.equals(inherited)) {
				return null;
			}
			result = inherited;
		}
		return result;
	}

	/**
	 * The direct generalizations of the given type whose defaults contradict each other, although
	 * the type has no decision of its own.
	 *
	 * @return The first generalization with the default <code>true</code> and the first with the
	 *         default <code>false</code>, or the empty list, if there is no conflict.
	 */
	public static List<TLClass> getConflictingDefaults(TLClass type) {
		if (getLocalValue(type) != null) {
			return Collections.emptyList();
		}
		TLClass enabled = null;
		TLClass disabled = null;
		for (TLClass generalization : type.getGeneralizations()) {
			Boolean inherited = getDefault(generalization);
			if (inherited == null) {
				continue;
			}
			if (inherited.booleanValue()) {
				enabled = enabled == null ? generalization : enabled;
			} else {
				disabled = disabled == null ? generalization : disabled;
			}
		}
		return enabled == null || disabled == null ? Collections.emptyList() : List.of(enabled, disabled);
	}

	private static Boolean getLocalValue(TLModelPart part) {
		WithDBColumns annotation = part.getAnnotationLocal(WithDBColumns.class);
		return annotation == null ? null : Boolean.valueOf(annotation.getValue());
	}

}
