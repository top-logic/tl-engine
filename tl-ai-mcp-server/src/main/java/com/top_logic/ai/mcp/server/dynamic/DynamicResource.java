/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.dynamic;

import com.top_logic.ai.mcp.server.publication.McpResourceTemplateDefinition;
import com.top_logic.basic.config.script.NoScriptImplementation;

/**
 * Interface for dynamic MCP resources that can be registered with the MCP server.
 *
 * <p>
 * This interface provides an abstraction for different types of resource implementations,
 * allowing flexibility in how resources are created and managed. Implementations can vary
 * in how they generate resource content (e.g., via TL-Script expressions, static content,
 * database queries, etc.).
 * </p>
 *
 * <p>
 * Example implementation: {@link ConfigurableResourceTemplate}, which uses TL-Script expressions to
 * compute content.
 * </p>
 *
 * <p>
 * A dynamic resource is implemented in Java only: a script cannot create the
 * {@link McpResourceTemplateDefinition} that {@link #createDefinition()} hands over. A resource
 * whose content a TL-Script expression computes is a {@link ConfigurableResourceTemplate}.
 * </p>
 *
 * @author Bernhard Haumacher
 */
@NoScriptImplementation
public interface DynamicResource {

	/**
	 * Creates the MCP resource template definition for this dynamic resource.
	 *
	 * <p>
	 * This method is called during MCP server initialization to publish the resource,
	 * independent of the protocol revision that serves it.
	 * </p>
	 *
	 * @return The resource template definition to publish.
	 */
	McpResourceTemplateDefinition createDefinition();
}
