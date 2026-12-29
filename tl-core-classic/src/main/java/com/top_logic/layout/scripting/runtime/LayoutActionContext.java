/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.scripting.runtime;

import com.top_logic.mig.html.layout.MainLayout;

/**
 * {@link ActionContext} of an application displaying a {@link MainLayout}.
 */
public interface LayoutActionContext extends ActionContext {

	/**
	 * The {@link MainLayout} of the current {@link ApplicationSession}.
	 */
	MainLayout getMainLayout();

	/**
	 * The given {@link ActionContext} as {@link LayoutActionContext}.
	 * 
	 * @throws UnsupportedOperationException
	 *         If the application under test displays no {@link MainLayout}, i.e. the calling
	 *         operation is not applicable.
	 */
	static LayoutActionContext of(ActionContext context) {
		if (context instanceof LayoutActionContext layoutContext) {
			return layoutContext;
		}
		throw new UnsupportedOperationException("No main layout is displayed in: " + context);
	}

}
