/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form.constraint;

import com.top_logic.basic.col.Sink;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.annotate.util.DBColumnRequests;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;

/**
 * {@link ConstraintCheck} that the text stored for a property fits into its database column.
 *
 * <p>
 * The check applies to properties that request a column with the {@link WithDBColumns} annotation:
 * the size of such a column may result from the data type of the property only, without a size
 * constraint at the property itself. It also applies, if the annotation was removed, since the
 * property continues to use the column.
 * </p>
 */
public class ColumnSizeCheck implements ConstraintCheck {

	/** Singleton {@link ColumnSizeCheck} instance. */
	public static final ColumnSizeCheck INSTANCE = new ColumnSizeCheck();

	private ColumnSizeCheck() {
		// Singleton constructor.
	}

	/**
	 * Whether this check can report a problem for the given attribute of some object.
	 */
	public static boolean appliesTo(TLStructuredTypePart attribute) {
		return attribute instanceof TLProperty && !attribute.isMultiple()
			&& attribute.getType() instanceof TLPrimitive type && type.getDBType() == DBType.STRING
			&& attribute.getStorageImplementation() instanceof ColumnStorage;
	}

	/**
	 * The maximum length of a text that can be stored for the given attribute.
	 *
	 * @param type
	 *        The type of the object.
	 * @param attribute
	 *        The attribute of the object.
	 * @return {@link Integer#MAX_VALUE}, if there is no limit.
	 */
	public static int getMaxLength(TLStructuredType type, TLStructuredTypePart attribute) {
		if (type == null || type.tTransient() || !appliesTo(attribute)) {
			return Integer.MAX_VALUE;
		}
		if (!(type.tKnowledgeBase().getMORepository()
			.getTypeOrNull(TLAnnotations.getTable(type)) instanceof MOStructure table)) {
			return Integer.MAX_VALUE;
		}
		String columnName = ((ColumnStorage) attribute.getStorageImplementation()).getStorageAttribute(table);
		if (!(table.getAttributeOrNull(columnName) instanceof DBAttribute column)
			|| column.getSQLType() != DBType.STRING) {
			return Integer.MAX_VALUE;
		}
		return DBColumnRequests.requestsColumn(type, attribute) || isDerived(type, table, columnName)
			? column.getSQLSize() : Integer.MAX_VALUE;
	}

	/**
	 * Whether the column was derived from the model, also if the property does not request it any
	 * more.
	 */
	private static boolean isDerived(TLStructuredType type, MOStructure table, String columnName) {
		return ContributedAttributes.contributedOwner(type.tKnowledgeBase().getSchemaSetup().getConfig(),
			table.getName(), columnName) != null;
	}

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		int maxLength = getMaxLength(object.tType(), attribute);
		if (maxLength == Integer.MAX_VALUE) {
			return null;
		}
		Object value = object.tValue(attribute);
		StorageMapping<?> mapping = attribute.getStorageImplementation().getValueMapping(attribute);
		if (value == null || mapping == null || !mapping.isCompatible(value)) {
			return null;
		}
		if (mapping.getStorageObject(value) instanceof String text && text.length() > maxLength) {
			return I18NConstants.ERROR_STRING_TOO_LONG__MAX_ACTUAL.fill(maxLength, text.length());
		}
		return null;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		// No cross-attribute dependencies.
	}

}
