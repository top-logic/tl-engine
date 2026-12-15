/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.ai.core.mcp.McpSignInTool;
import com.top_logic.ai.core.mcp.McpTool;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;

/**
 * How a tool is named and classified when the access policy is asked about it.
 *
 * <p>
 * A tool has <b>more than one</b> name, and a per-tool grant must accept all of them. An administrator
 * writes {@code {factory}.{tool}} in the policy, which is also what an agent definition lists and what
 * a TL-Script caller types. The registry keys tools by the provider-safe {@code factory__tool} form of
 * that. The agent's own catalog keys them by the bare {@link Tool#name()}, which is what the model
 * calls and what a tool call carries. Matching only one of the three would make a correctly spelled
 * grant silently miss - the failure mode the design forbids - so a grant matches any of them.
 * </p>
 *
 * @param name
 *        The name the run uses for the tool: {@link Tool#name()}, i.e. what the model calls and what
 *        appears in denial messages. Never <code>null</code>.
 * @param qualifiedName
 *        The configured {@code {factory}.{tool}} name in dot notation - the name an administrator
 *        writes in the policy - or <code>null</code> for a tool that is not registered globally (a
 *        remote MCP tool, a delegation tool, a skill-injected tool).
 * @param declaredGroup
 *        The group the tool declares for itself ({@link Tool#group()}), or <code>null</code> if it
 *        declares none. The policy's own {@code <tool-groups>} assignment overrides this.
 * @param mcpServer
 *        The name of the MCP server the tool comes from ({@link McpTool#getServerName()}), or
 *        stands for until the person signs in ({@link McpSignInTool#getServerName()}), or
 *        <code>null</code> for a tool of this application. A {@code <tool-groups>} entry naming
 *        the server assigns the tool a group. Never derived from the name: a tool of one server can
 *        carry a name that starts like the names of another server.
 * @see RoleToolAccess#check(java.util.Collection, ToolIdentity)
 */
public record ToolIdentity(String name, String qualifiedName, String declaredGroup, String mcpServer) {

	/** */
	public ToolIdentity {
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("A tool identity needs a name.");
		}
		qualifiedName = blankToNull(qualifiedName);
		declaredGroup = blankToNull(declaredGroup);
		mcpServer = blankToNull(mcpServer);
	}

	/**
	 * The identity of a tool of this application, not of an MCP server.
	 *
	 * @see #ToolIdentity(String, String, String, String)
	 */
	public ToolIdentity(String name, String qualifiedName, String declaredGroup) {
		this(name, qualifiedName, declaredGroup, null);
	}

	/**
	 * The identity of a tool that is known only by name - no registry entry, hence no group.
	 *
	 * <p>
	 * Ungrouped is the fail-closed reading: only an explicit per-tool grant reaches such a tool.
	 * </p>
	 *
	 * @param name
	 *        The tool name as the run knows it.
	 */
	public static ToolIdentity of(String name) {
		return new ToolIdentity(name, null, null);
	}

	/**
	 * The identity of a tool object, without a qualified name.
	 *
	 * <p>
	 * Use this where the registry is unavailable; {@code AiToolAccessService} resolves the qualified
	 * name where it is.
	 * </p>
	 *
	 * @param tool
	 *        The tool to identify.
	 */
	public static ToolIdentity of(Tool tool) {
		return of(tool, null);
	}

	/**
	 * The identity of a tool object.
	 *
	 * @param tool
	 *        The tool to identify.
	 * @param qualifiedName
	 *        See {@link #qualifiedName()}.
	 */
	public static ToolIdentity of(Tool tool, String qualifiedName) {
		String mcpServer = tool instanceof McpTool mcpTool ? mcpTool.getServerName()
			: tool instanceof McpSignInTool signInTool ? signInTool.getServerName()
			: null;
		return new ToolIdentity(tool.name(), qualifiedName, tool.group(), mcpServer);
	}

	/**
	 * Every name by which a per-tool grant may refer to this tool, without duplicates.
	 *
	 * <p>
	 * Three forms, because all three occur in practice: the bare {@link Tool#name()} the model calls,
	 * the {@code {factory}.{tool}} name an administrator writes in configuration, and the
	 * provider-safe {@code factory__tool} form the registry keys tools by and an MCP-facing name uses.
	 * A grant naming any of them reaches the tool.
	 * </p>
	 */
	public List<String> names() {
		if (qualifiedName == null) {
			return List.of(name);
		}
		List<String> result = new ArrayList<>(3);
		result.add(name);
		addDistinct(result, qualifiedName);
		addDistinct(result, ToolRegistryService.toProviderName(qualifiedName));
		return result;
	}

	private static void addDistinct(List<String> names, String candidate) {
		if (candidate != null && !names.contains(candidate)) {
			names.add(candidate);
		}
	}

	/**
	 * Whether this is the identity of the tool that stands for its MCP server until the person signs
	 * in there ({@link McpSignInTool}).
	 */
	public boolean standsForServer() {
		return mcpServer != null && name.equals(McpSignInTool.nameOf(mcpServer));
	}

	/**
	 * The most specific name available, for log and denial messages.
	 */
	public String displayName() {
		return qualifiedName != null ? qualifiedName : name;
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}
}
