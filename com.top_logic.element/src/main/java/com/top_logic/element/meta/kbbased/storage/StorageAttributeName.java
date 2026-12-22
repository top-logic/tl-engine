/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage;

import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.WithStorageAttribute;
import com.top_logic.model.annotate.util.DBColumnRequests;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.config.annotation.WithDBColumns;

/**
 * The name of the persistency-layer attribute that a {@link ColumnStorage} uses for a model
 * attribute.
 *
 * <p>
 * An explicit {@link WithStorageAttribute#getStorageAttribute() storage attribute} is always used.
 * Otherwise, the {@link WithDBColumns#getName() column name} of the model attribute is used in each
 * table that has this column. In all other tables, the attribute is stored under its own name.
 * </p>
 */
public final class StorageAttributeName {

	/**
	 * The name for all tables without the column {@link #_columnName}.
	 */
	private final String _name;

	/**
	 * The name for tables with a column of this name, or <code>null</code>.
	 */
	private final String _columnName;

	private StorageAttributeName(String name, String columnName) {
		_name = name;
		_columnName = columnName;
	}

	/**
	 * The storage attribute of the given model attribute.
	 *
	 * @param config
	 *        The configuration of the storage of the attribute.
	 * @param attribute
	 *        The stored model attribute.
	 */
	public static StorageAttributeName of(WithStorageAttribute config, TLStructuredTypePart attribute) {
		String explicitName = config.getStorageAttribute();
		if (explicitName != null) {
			return new StorageAttributeName(explicitName, null);
		}
		return new StorageAttributeName(attribute.getName(), DBColumnRequests.getColumnName(attribute));
	}

	/**
	 * The name of the column that stores the attribute in a table with a column requested by the
	 * {@link WithDBColumns} annotation.
	 */
	public String getRequestedName() {
		return _columnName == null ? _name : _columnName;
	}

	/**
	 * The name of the {@link MOAttribute} in the given table.
	 *
	 * @param table
	 *        The table of the objects, <code>null</code> if there is none.
	 */
	public String inTable(MetaObject table) {
		if (_columnName != null && table instanceof MOStructure structure
			&& structure.getAttributeOrNull(_columnName) != null) {
			return _columnName;
		}
		return _name;
	}

	/**
	 * The name of the attribute in the storage of the given object.
	 */
	public String inObject(TLObject object) {
		return _columnName == null ? _name : inTable(object.tTable());
	}

	/**
	 * The name of the attribute in the table of the type that has the given attribute.
	 */
	public String inOwnerTable(TLStructuredTypePart attribute) {
		return _columnName == null || attribute.tTransient() ? _name
			: inTable(attribute.tKnowledgeBase().getMORepository()
				.getTypeOrNull(TLAnnotations.getTable(attribute.getOwner())));
	}

}
