/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.gui.ImportMapContribution;
import com.top_logic.gui.JSFileCompiler;
import com.top_logic.layout.react.resource.ClientResources;

/**
 * Puts the import map entries of the React view layer into the import map of every classic page,
 * so that {@link ReactViewComponent} can load the React modules into it later.
 *
 * <p>
 * Temporary workaround for the classic-UI bridge (E3): {@code tl-react-host.js} loads the React
 * modules only when a {@link ReactViewComponent} is rendered, and these modules import
 * {@code tl-react-bridge} by its bare specifier. An import map installed by script at that time is
 * ignored by Firefox, since the classic page may already have an import map or have loaded a module
 * script (see {@link ImportMapContribution}); only Chromium merges it. The entries therefore stand in
 * the classic page's own import map, which the {@link JSFileCompiler} writes into the head of the
 * page. Remove with the bridge.
 * </p>
 */
public class ReactImportMapContribution implements ImportMapContribution {

	/**
	 * Creates a {@link ReactImportMapContribution}.
	 */
	@CalledByReflection
	public ReactImportMapContribution() {
		super();
	}

	@Override
	public void addImports(Map<String, String> imports, String contextPath) {
		if (!ClientResources.Module.INSTANCE.isActive()) {
			return;
		}
		ClientResources.getInstance().getImports(contextPath).forEach(imports::putIfAbsent);
	}

}
