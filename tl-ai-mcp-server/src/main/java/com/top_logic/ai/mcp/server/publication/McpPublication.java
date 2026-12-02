/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.publication;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What the MCP endpoint publishes: its resource templates, completions and tools.
 *
 * <p>
 * Described once and independent of the protocol revision, so that every MCP server the endpoint
 * runs is built from the same definitions. An adapter per server API turns them into the
 * registrations of that API. Definitions are kept in the order they were added, which is the order a
 * client lists them in.
 * </p>
 */
public class McpPublication {

	private final List<McpResourceTemplateDefinition> _resourceTemplates = new ArrayList<>();

	private final List<McpCompletionDefinition> _completions = new ArrayList<>();

	private final List<McpToolDefinition> _tools = new ArrayList<>();

	/**
	 * Publishes a resource template.
	 */
	public McpPublication addResourceTemplate(McpResourceTemplateDefinition template) {
		_resourceTemplates.add(template);
		return this;
	}

	/**
	 * Publishes completions for the variables of a resource template.
	 */
	public McpPublication addCompletion(McpCompletionDefinition completion) {
		_completions.add(completion);
		return this;
	}

	/**
	 * Publishes a tool.
	 */
	public McpPublication addTool(McpToolDefinition tool) {
		_tools.add(tool);
		return this;
	}

	/**
	 * The published resource templates.
	 */
	public List<McpResourceTemplateDefinition> getResourceTemplates() {
		return Collections.unmodifiableList(_resourceTemplates);
	}

	/**
	 * The published completions.
	 */
	public List<McpCompletionDefinition> getCompletions() {
		return Collections.unmodifiableList(_completions);
	}

	/**
	 * The published tools.
	 */
	public List<McpToolDefinition> getTools() {
		return Collections.unmodifiableList(_tools);
	}

}
