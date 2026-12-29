/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec.config;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.mig.html.layout.LayoutUtils;

/**
 * {@link AccessConfigurationSetup} of an application with layouts: The imported rights are checked
 * against the {@link LayoutAccessViews security layouts} of the application.
 */
public class LayoutAccessConfigurationSetup extends AccessConfigurationSetup {

	@Override
	protected AccessViews getAccessViews() {
		return new LayoutAccessViews(ThreadContext.inSystemContext(LayoutAccessConfigurationSetup.class,
			() -> LayoutUtils.getLayoutConfigTreesByName(
				new DefaultInstantiationContext(LayoutAccessConfigurationSetup.class)).values()));
	}

}
