/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export;

import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.table.TableModel;
import com.top_logic.layout.table.model.Column;
import com.top_logic.tool.export.ExcelCellRenderer.ColumnContext;

/**
 * {@link ColumnContext} of the export of a {@link TableModel}.
 */
public interface TableColumnContext extends ColumnContext {

	/**
	 * The table being exported.
	 */
	TableModel model();

	/**
	 * The {@link Column} of the {@link #model() table} to export.
	 */
	Column modelColumn();

	@Override
	default ResourceProvider resourceProvider() {
		return modelColumn().getConfig().getResourceProvider();
	}

	/**
	 * The {@link TableColumnContext} for the given column of the given table.
	 */
	static TableColumnContext create(TableModel model, Column modelColumn) {
		return new TableColumnContext() {
			@Override
			public TableModel model() {
				return model;
			}

			@Override
			public Column modelColumn() {
				return modelColumn;
			}
		};
	}

}
