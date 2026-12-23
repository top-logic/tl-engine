/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export;

import com.top_logic.base.office.excel.ExcelValue;

/**
 * Proxy for {@link ExcelCellRenderer}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public abstract class ExcelCellRendererProxy implements ExcelCellRenderer {

	@Override
	public ExcelValue renderCell(RenderContext context) {
		return impl().renderCell(context);
	}

	@Override
	public int colSpan(ColumnContext column) {
		return impl().colSpan(column);
	}

	@Override
	public Object newCustomContext(ColumnContext column) {
		return impl().newCustomContext(column);
	}

	/**
	 * {@link ExcelCellRenderer} to delegate calls to.
	 */
	protected abstract ExcelCellRenderer impl();

}

