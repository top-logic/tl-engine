/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export;

import com.top_logic.layout.Control;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.table.TableModel;
import com.top_logic.tool.export.ExcelCellRenderer.RenderContext;
import com.top_logic.util.FormFieldHelper;

/**
 * {@link RenderContext} of the export of a {@link TableModel}.
 *
 * <p>
 * An {@link ExcelCellRenderer} that needs the exported table or column checks whether the context it
 * is given is a {@link TableRenderContext}.
 * </p>
 */
public interface TableRenderContext extends RenderContext, TableColumnContext {

	/**
	 * A cell of a {@link TableModel} may also contain a {@link FormField} or a {@link Control}, whose
	 * value is exported.
	 */
	@Override
	default Object toExportValue(Object value) {
		if (value instanceof FormField field && field.hasValue()) {
			value = field.getValue();
		}
		if (value instanceof Control) {
			Object controlValue = FormFieldHelper.getProperValue(value);
			return controlValue == null ? "" : controlValue;
		}
		return RenderContext.super.toExportValue(value);
	}

}
