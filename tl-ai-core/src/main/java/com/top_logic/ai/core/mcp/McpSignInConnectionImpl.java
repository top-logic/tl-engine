/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.kbbased.AttributedWrapper;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.util.Resources;

/**
 * The implementation of {@link McpSignInConnection}, bound to the type
 * <code>tl.ai.mcp:McpSignIn</code> in the model.
 */
public class McpSignInConnectionImpl extends AttributedWrapper implements McpSignInConnection {

	/**
	 * Creates a {@link McpSignInConnectionImpl} for the given persistent object.
	 */
	public McpSignInConnectionImpl(KnowledgeObject ko) {
		super(ko);
	}

	/**
	 * What the person calls the server, for the derived attribute {@link #CONNECTION_NAME_ATTR}:
	 * the {@link McpServerRegistry#getLabel(String) label} of the server in the language of the
	 * current person, else its name.
	 */
	public String connectionName() {
		String server = getServer();
		if (!McpServerRegistry.Module.INSTANCE.isActive()) {
			return server;
		}
		return Resources.getInstance().getString(McpServerRegistry.getInstance().getLabel(server));
	}

	/**
	 * How the person signed in, for the derived attribute {@link #CONNECTION_KIND_ATTR}.
	 */
	public ResKey connectionKind() {
		return getMethod().getConnectionKind();
	}

}
