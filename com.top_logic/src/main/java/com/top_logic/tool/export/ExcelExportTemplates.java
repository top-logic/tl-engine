/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.func.Function0;
import com.top_logic.dsa.DataAccessProxy;

/**
 * Option function delivering the names of the Excel templates available for table exports.
 */
public class ExcelExportTemplates extends Function0<List<String>> {

	@Override
	public List<String> apply() {
		List<String> result = new ArrayList<>();
		DataAccessProxy dap = new DataAccessProxy("webinf://reportTemplates", "excel");
		DataAccessProxy[] entries = dap.getEntries();
		if (entries != null) {
			for (DataAccessProxy entry : entries) {
				if (entry.isEntry()) {
					result.add(entry.getName());
				}
			}
		}
		return result;
	}

}
