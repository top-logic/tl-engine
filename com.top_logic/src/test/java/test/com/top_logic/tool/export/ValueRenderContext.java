/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tool.export;

import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.tool.export.ExcelCellRenderer;
import com.top_logic.tool.export.ExcelCellRenderer.RenderContext;

/**
 * {@link RenderContext} for testing an {@link ExcelCellRenderer} with a single value, which is
 * written to the first row and column.
 * 
 * @param getCellValue
 *        The value to render.
 */
public record ValueRenderContext(Object getCellValue) implements RenderContext {

	@Override
	public ResourceProvider resourceProvider() {
		return MetaResourceProvider.INSTANCE;
	}

	@Override
	public int excelColumn() {
		return 0;
	}

	@Override
	public int modelRow() {
		return 0;
	}

	@Override
	public int excelRow() {
		return 0;
	}

	@Override
	public Object getCustomContext() {
		return null;
	}

}
