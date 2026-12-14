/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

/**
 * What the stored tokens of a sign-in are bound to: the server and its address.
 *
 * <p>
 * The {@link McpSignInService} encrypts the tokens for the target they were stored for, and they
 * decrypt only for this target. When an administrator changes the address of the server, the
 * stored tokens do not decrypt any more: they never go to the new address, and the person signs in
 * again.
 * </p>
 *
 * @param server
 *        The name of the server as configured.
 * @param resource
 *        The address of the server, see {@link McpUserContextServer#resource()}.
 */
record McpSignInTarget(String server, String resource) {
	// Pure data.
}
