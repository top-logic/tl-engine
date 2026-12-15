/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.security.layout;

import java.util.Collection;

import com.top_logic.ai.core.security.report.ToolCatalogReport;
import com.top_logic.mig.html.ListModelBuilder;
import com.top_logic.mig.html.layout.LayoutComponent;

/**
 * The rows of the Tool-Katalog, as {@link ToolCatalogReport} computes them from the <em>saved</em>
 * policy. While that policy is not the one being applied, the policy tab says so.
 *
 * @see ToolCatalogAccessor
 */
public class ToolCatalogModelBuilder implements ListModelBuilder {

	/** Singleton {@link ToolCatalogModelBuilder} instance. */
	public static final ToolCatalogModelBuilder INSTANCE = new ToolCatalogModelBuilder();

	private ToolCatalogModelBuilder() {
		// Singleton constructor.
	}

	@Override
	public Collection<?> getModel(Object businessModel, LayoutComponent component) {
		return ToolCatalogReport.rows();
	}

	@Override
	public boolean supportsModel(Object model, LayoutComponent component) {
		// The rows come from the running service; the component has no model of its own.
		return model == null;
	}

	@Override
	public Object retrieveModelFromListElement(LayoutComponent component, Object listElement) {
		// The table has no model of its own; the rows are computed from the running service.
		return null;
	}

	/** Called by reflection from the layout configuration. */
	public static ToolCatalogModelBuilder getInstance() {
		return INSTANCE;
	}

}
