/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;

/**
 * The tools of this application that a {@link ToolAccessPolicy} decides about: the registered tools,
 * which its agents use, and the tools only the clients of one of its endpoints use.
 *
 * <p>
 * For explaining and classifying tools where a policy is written. What an agent can call comes from
 * {@link ToolRegistryService#getTools()} alone.
 * </p>
 *
 * @see ToolRegistryService#getEndpointTools()
 */
public class PolicyTools {

	private PolicyTools() {
		// Static utility.
	}

	/**
	 * The tool a policy means with the given name.
	 *
	 * @param name
	 *        The qualified name of a registered tool or the plain name of an endpoint tool.
	 * @return The tool, or <code>null</code> if this application has none of that name, or no registry
	 *         runs.
	 */
	public static Tool getTool(String name) {
		if (!ToolRegistryService.Module.INSTANCE.isActive()) {
			return null;
		}
		ToolRegistryService registry = ToolRegistryService.getInstance();
		Tool registered = registry.getTool(name);
		return registered != null ? registered : registry.getEndpointTools().get(name);
	}

	/**
	 * All tools, in no particular order; none while no registry runs.
	 */
	public static Collection<Tool> getTools() {
		if (!ToolRegistryService.Module.INSTANCE.isActive()) {
			return List.of();
		}
		ToolRegistryService registry = ToolRegistryService.getInstance();
		List<Tool> result = new ArrayList<>(registry.getTools());
		result.addAll(registry.getEndpointTools().values());
		return result;
	}

}
