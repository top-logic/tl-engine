/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.provider;

import com.top_logic.layout.table.CellClassProvider;
import com.top_logic.layout.table.TableRenderer.Cell;
import com.top_logic.layout.tree.model.TLTreeModelUtil;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.ContextCssClassProvider;
import com.top_logic.model.annotate.ui.CssClassProvider;
import com.top_logic.model.util.TLTypeContext;

/**
 * {@link CellClassProvider} computing the CSS class of a cell with the {@link CssClassProvider} of
 * the attribute displayed in its column.
 *
 * <p>
 * The object passed to the {@link CssClassProvider} is the business object of the row, see
 * {@link TLTreeModelUtil#getInnerBusinessObject(Object)}. A cell of a row that displays no
 * {@link TLObject} gets no CSS class.
 * </p>
 */
final class CellClassAdapter implements CellClassProvider {
	private final CssClassProvider _provider;

	private final TLStructuredTypePart _attribute;

	/** 
	 * Creates a {@link CellClassAdapter}.
	 */
	private CellClassAdapter(CssClassProvider provider, TLStructuredTypePart attribute) {
		_provider = provider;
		_attribute = attribute;
	}

	@Override
	public String getCellClass(Cell cell) {
		Object row = TLTreeModelUtil.getInnerBusinessObject(cell.getRowObject());
		if (!(row instanceof TLObject object)) {
			return null;
		}
		return _provider.getCssClass(object, _attribute, cell.getValue());
	}

	/**
	 * Wraps the given {@link CssClassProvider} into a {@link CellClassProvider}.
	 */
	public static CellClassProvider wrap(TLTypeContext contentType, CssClassProvider provider) {
		if (provider instanceof CellClassProvider cellClassProvider) {
			return cellClassProvider;
		}
		if (provider instanceof ContextCssClassProvider contextProvider) {
			return cell -> ContextCellClassProvider.getCellClass(contextProvider, cell, null);
		}

		TLStructuredTypePart attribute = (TLStructuredTypePart) contentType.getTypePart();
		return new CellClassAdapter(provider, attribute);
	}
}
