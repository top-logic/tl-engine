/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.publication;

import java.util.List;

import com.top_logic.ai.mcp.server.authentication.McpCaller;

/**
 * The skills the MCP endpoint publishes, resolved when they are asked for.
 *
 * <p>
 * A skill may change while the application runs, so a request gets the skills as they are at that
 * moment: {@link #skills(McpCaller)} and {@link #skill(McpCaller, String)} answer for one request.
 * What is fixed when a server is built - the server {@code instructions}, and the resource listing
 * of a server API that cannot list per request - is taken from {@link #announced()}.
 * </p>
 *
 * @see McpPublication#setSkills(McpSkillSource)
 */
public interface McpSkillSource {

	/**
	 * The skills the endpoint has when its servers are built. A skill that is offered under a condition
	 * is among them, because the condition is only decided for a caller.
	 */
	List<McpSkill> announced();

	/**
	 * The skills offered to the given caller now.
	 *
	 * @param caller
	 *        The account the request was authenticated as; <code>null</code> if the protocol adapter
	 *        found none, see {@link McpCaller#require(McpCaller)}.
	 */
	List<McpSkill> skills(McpCaller caller);

	/**
	 * The skill of the given name as offered to the given caller now.
	 *
	 * @param caller
	 *        See {@link #skills(McpCaller)}.
	 * @param name
	 *        The {@link McpSkill#name() name} of the skill.
	 * @return The skill, or <code>null</code> if no skill of this name is offered to the caller.
	 */
	McpSkill skill(McpCaller caller, String name);

}
