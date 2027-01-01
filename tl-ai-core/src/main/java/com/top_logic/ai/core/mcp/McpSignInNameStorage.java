/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;

/**
 * Computes {@link McpSignInConnectionImpl#CONNECTION_NAME_ATTR}, what the person calls the MCP
 * server they signed in at.
 */
public class McpSignInNameStorage extends TypedDerivedStorage<McpSignInConnectionImpl> {

	/**
	 * Creates a {@link McpSignInNameStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public McpSignInNameStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, McpSignInConnectionImpl.class);
	}

	@Override
	protected Object getValue(McpSignInConnectionImpl object) {
		return object.connectionName();
	}

}
