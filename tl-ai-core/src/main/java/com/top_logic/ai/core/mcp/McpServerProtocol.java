/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

/**
 * Which kind of protocol revision a configured MCP server speaks, as far as it is known.
 *
 * <p>
 * All connections to the same server share one instance, so the server is asked only once. A
 * connection that meets a contradiction, e.g. after an update of the server, finds out anew.
 * </p>
 *
 * @see McpClientConnection#connect()
 */
final class McpServerProtocol {

	/**
	 * The kinds of protocol revisions the application speaks.
	 */
	enum Kind {

		/** Revisions up to 2025-11-25: a session, which begins with <code>initialize</code>. */
		SESSION,

		/** Revision 2026-07-28: no session, each request stands alone. */
		STATELESS;

	}

	private volatile Kind _kind;

	/** The kind the server speaks, <code>null</code> before it is known. */
	Kind kind() {
		return _kind;
	}

	/** Remembers the kind the server speaks, <code>null</code> to find out anew. */
	void setKind(Kind kind) {
		_kind = kind;
	}

}
