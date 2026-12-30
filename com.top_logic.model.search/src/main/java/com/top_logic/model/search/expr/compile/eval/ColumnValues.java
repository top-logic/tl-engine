/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.eval;

import java.util.Collection;

import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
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
 * Comparison of the content of a database column with the value a script reads.
 */
class ColumnValues {

	private ColumnValues() {
		// Static utility.
	}

	/**
	 * Whether a column holds the value of the given attribute exactly as a script reads it from each
	 * object of the given types.
	 *
	 * <p>
	 * This is not the case for a value converted by its storage, and for a type overriding the attribute
	 * with a value that is computed or stored elsewhere. It is not the case for a text, either: depending
	 * on the collation of the column, a database ignores the case or trailing white space, and it
	 * distinguishes the empty text from <code>null</code>.
	 * </p>
	 *
	 * @param nullIsFalse
	 *        Whether the value is only used as condition, so that <code>null</code> in the column and
	 *        the value <code>false</code> are the same.
	 */
	static boolean isExact(Collection<TLClass> types, TLStructuredTypePart part, MOAttribute column,
			boolean nullIsFalse) {
		if (isText(column.getMetaObject())) {
			return false;
		}
		for (TLClass type : types) {
			TLStructuredTypePart concretePart = type.getPart(part.getName());
			if (concretePart == null || concretePart.isMultiple()) {
				return false;
			}
			StorageImplementation storage = AttributeOperations.getStorageImplementation(concretePart);
			if (!(storage instanceof ColumnStorage columnStorage)
				|| !column.getName().equals(columnStorage.getStorageAttribute(tableOf(type)))) {
				return false;
			}
			boolean exact = storage instanceof ForeignKeyStorage
				|| storage.getClass() == PrimitiveStorage.class
					&& isExact(((PrimitiveStorage<?>) storage).getValueMapping(concretePart), nullIsFalse);
			if (!exact) {
				return false;
			}
		}
		return true;
	}

	private static boolean isExact(StorageMapping<?> mapping, boolean nullIsFalse) {
		return mapping instanceof DirectMapping || mapping instanceof NormalizeMapping
			|| mapping instanceof IdentityMapping || nullIsFalse && mapping instanceof BooleanMapping;
	}

	private static boolean isText(MetaObject columnType) {
		if (!(columnType instanceof MOPrimitive primitive)) {
			return false;
		}
		return switch (primitive.getDefaultSQLType()) {
			case CHAR, STRING, CLOB -> true;
			default -> false;
		};
	}

	private static MetaObject tableOf(TLClass type) {
		return type.tKnowledgeBase().getMORepository().getTypeOrNull(TLAnnotations.getTable(type));
	}

}
