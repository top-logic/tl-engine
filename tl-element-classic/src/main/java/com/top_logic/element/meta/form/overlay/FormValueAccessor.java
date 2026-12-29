/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form.overlay;

import com.top_logic.element.meta.AttributeUpdateContainer;
import com.top_logic.layout.Accessor;
import com.top_logic.layout.ReadOnlyAccessor;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * {@link Accessor} of a table whose rows are edited in a form.
 *
 * <p>
 * The column name is the name of an attribute of the row. The accessor delivers the value in force
 * in the form ({@link TLFormObject#tValue(TLStructuredTypePart)}): the entered value, or the value
 * the attribute inherits while there is none. The table sorts and filters by the value that the cell
 * displays.
 * </p>
 */
public class FormValueAccessor extends ReadOnlyAccessor<TLObject> {

	private final AttributeUpdateContainer _updateContainer;

	/**
	 * Creates a {@link FormValueAccessor}.
	 *
	 * @param updateContainer
	 *        The container of the edit operations of the form.
	 */
	public FormValueAccessor(AttributeUpdateContainer updateContainer) {
		_updateContainer = updateContainer;
	}

	@Override
	public Object getValue(TLObject row, String property) {
		TLStructuredTypePart part = row.tType().getPart(property);
		if (part == null) {
			// E.g. the select column.
			return null;
		}
		TLFormObject overlay = _updateContainer.getOverlay(row, null);
		return (overlay == null ? row : overlay).tValue(part);
	}

}
