/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.layout.view.form.PasswordInputControlProvider;

/**
 * {@link PasswordInputControlProvider} for the token of a sign-in at an MCP server, see
 * {@link McpSignInWithTokenAction}.
 *
 * <p>
 * A page is also operated without the browser: by an agent through the headless interface, and by
 * the replay of a recorded script. Such an agent may act on a prompt it was given by somebody else.
 * Through a plain password field it could enter a token of an account of its choice for the
 * person, and the script recorder would keep what the person typed. This field therefore takes a
 * token only from the browser of the person: it offers no input command to an agent and refuses
 * one sent anyway, the recorder does not record its input, and the projection an agent reads of
 * the page leaves out its value.
 * </p>
 *
 * @see com.top_logic.layout.view.form.PasswordInputControlProvider.Config#getBrowserOnly()
 */
@Label("MCP token input")
public class McpTokenInputControlProvider extends PasswordInputControlProvider {

	/**
	 * Creates a {@link McpTokenInputControlProvider}.
	 */
	public McpTokenInputControlProvider() {
		super(true);
	}

}
