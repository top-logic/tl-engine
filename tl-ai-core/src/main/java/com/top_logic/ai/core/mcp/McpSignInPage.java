/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.util.ResKey;
import com.top_logic.util.Resources;

/**
 * The function of the dialog <code>tl-ai-core/mcp-sign-in.view.xml</code>: what a person calls the
 * offered MCP servers.
 *
 * <p>
 * The servers themselves are found by the {@link McpSignInFunctions}.
 * </p>
 *
 * @implNote The dialog references the public method (<code>class#method</code>). It does not check
 *           the rights of the current user: a label represents the option, and the dialog offers
 *           the servers at which the logged-in person can sign in only.
 */
public class McpSignInPage {

	/**
	 * What a person calls the given MCP server.
	 *
	 * @param server
	 *        The name of the server as configured, <code>null</code> for no choice.
	 * @return The label of the sign-in of the server in the language of the person, else its name.
	 *
	 * @see McpServerRegistry#getLabel(String)
	 */
	public static String label(Object server) {
		if (server == null) {
			return null;
		}
		String name = server.toString();
		McpServerRegistry registry = McpSignInFunctions.registry();
		ResKey label = registry == null ? ResKey.text(name) : registry.getLabel(name);
		return Resources.getInstance().getString(label);
	}

}
