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
 * What the MCP endpoint publishes: its instructions, resource templates, completions, tools and
 * skills.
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

	private String _instructions;

	private McpSkillSource _skills;

	/**
	 * Sets what a client is told about the server when it connects, <code>null</code> for nothing.
	 *
	 * @see #getInstructions()
	 */
	public McpPublication setInstructions(String instructions) {
		_instructions = instructions;
		return this;
	}

	/**
	 * Publishes the skills of the given source.
	 *
	 * <p>
	 * Every skill is served as the resource of its {@link McpSkill#uri() file}, and named in the
	 * {@link #getInstructions() instructions}.
	 * </p>
	 */
	public McpPublication setSkills(McpSkillSource skills) {
		_skills = skills;
		return this;
	}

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

	/**
	 * What a client is told about the server when it connects: the {@link #setInstructions(String)
	 * instructions} set, followed by the {@link McpSkill#instructionsHint(List) hint} naming the
	 * {@link McpSkillSource#announced() announced} skills.
	 *
	 * @return The instructions, <code>null</code> for none.
	 */
	public String getInstructions() {
		String hint = _skills == null ? null : McpSkill.instructionsHint(_skills.announced());
		if (hint == null) {
			return _instructions;
		}
		if (_instructions == null) {
			return hint;
		}
		return _instructions + "\n\n" + hint;
	}

	/**
	 * Whether skills are published.
	 */
	public boolean hasSkills() {
		return _skills != null;
	}

	/**
	 * The published skills, <code>null</code> if none are published.
	 *
	 * @see #hasSkills()
	 */
	public McpSkillSource getSkills() {
		return _skills;
	}

}
