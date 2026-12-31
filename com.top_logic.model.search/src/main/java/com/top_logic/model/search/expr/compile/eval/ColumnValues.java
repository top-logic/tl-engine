/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.eval;

import java.util.Collection;

import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.element.meta.kbbased.storage.ForeignKeyStorage;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.meta.kbbased.storage.mappings.BooleanMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.NormalizeMapping;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.IdentityMapping;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.util.TLAnnotations;

/**
 * How the content of a database column relates to the value a script reads from an attribute.
 */
enum ColumnValues {

	/**
	 * The column holds exactly the value of the attribute.
	 */
	SAME,

	/**
	 * The column holds the value of the attribute, but an empty column is read as <code>false</code>.
	 */
	NULL_IS_FALSE,

	/**
	 * The database does not know the value: it is converted by the storage of the attribute, or some of
	 * the objects compute the value or store it elsewhere.
	 */
	DIFFERENT;

	/**
	 * Compares the content of a column with the value of an attribute.
	 *
	 * @param types
	 *        The concrete types of the objects the attribute is read from.
	 * @param part
	 *        The attribute, which the types may override.
	 * @param column
	 *        The column the database reads.
	 */
	static ColumnValues of(Collection<TLClass> types, TLStructuredTypePart part, MOAttribute column) {
		ColumnValues result = null;
		for (TLClass type : types) {
			ColumnValues values = of(type, part, column);
			if (values == DIFFERENT || result != null && result != values) {
				return DIFFERENT;
			}
			result = values;
		}
		return result == null ? DIFFERENT : result;
	}

	private static ColumnValues of(TLClass type, TLStructuredTypePart part, MOAttribute column) {
		TLStructuredTypePart concretePart = type.getPart(part.getName());
		if (concretePart == null || concretePart.isMultiple()) {
			return DIFFERENT;
		}
		StorageImplementation storage = AttributeOperations.getStorageImplementation(concretePart);
		if (!(storage instanceof ColumnStorage columnStorage)
			|| !column.getName().equals(columnStorage.getStorageAttribute(tableOf(type)))) {
			return DIFFERENT;
		}
		if (storage instanceof ForeignKeyStorage) {
			return SAME;
		}
		if (storage.getClass() != PrimitiveStorage.class) {
			return DIFFERENT;
		}
		return of(((PrimitiveStorage<?>) storage).getValueMapping(concretePart));
	}

	private static ColumnValues of(StorageMapping<?> mapping) {
		if (mapping instanceof BooleanMapping) {
			return NULL_IS_FALSE;
		}
		return mapping instanceof DirectMapping || mapping instanceof NormalizeMapping
			|| mapping instanceof IdentityMapping ? SAME : DIFFERENT;
	}

	private static MetaObject tableOf(TLClass type) {
		return type.tKnowledgeBase().getMORepository().getTypeOrNull(TLAnnotations.getTable(type));
	}

}
