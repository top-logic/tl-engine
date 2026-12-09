/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.layout.AbstractResourceProvider;
import com.top_logic.util.Resources;

/**
 * How a tool presents itself where an administrator has to pick one for a {@link ToolAccessPolicy}.
 *
 * <p>
 * The label starts with the tool's qualified name, unchanged: it is what the policy stores, what an
 * operator reads in a denial message and in the log, and therefore the only label that lets the two
 * be matched up. The group of the tool in the policy in effect follows in parentheses, with its
 * display name: a single tool is picked where its whole group is too much, and a tool is moved to
 * another group, so the group it is in is what the administrator has to know. A tool without group
 * shows its name alone, and so does every tool while the {@link AiToolAccessService} is not
 * running. The tooltip is the tool's own description, the same sentence the agent is given for it,
 * which is what says whether this is the tool an administrator meant.
 * </p>
 *
 * <p>
 * A tool that is not in the registry keeps its name and explains nothing: an entry authored ahead of its
 * tool, and a tool of an MCP server that is currently offline, are both legal and both undescribed.
 * </p>
 *
 * @see AllToolNames
 */
public class ToolNameResources extends AbstractResourceProvider {

	@Override
	public String getLabel(Object object) {
		String name = toolName(object);
		if (name == null || !AiToolAccessService.Module.INSTANCE.isActive()) {
			return name;
		}
		AiToolAccessService service = AiToolAccessService.getInstance();
		return label(name, service.getAccess(), service.getConfig());
	}

	/**
	 * The label of the named tool: its name, followed by the group the given evaluation puts it in.
	 *
	 * @param toolName
	 *        The qualified tool name.
	 * @param access
	 *        The evaluation that says which group the tool is in.
	 * @param policy
	 *        The policy that names the groups for people.
	 */
	static String label(String toolName, RoleToolAccess access, ToolAccessPolicy policy) {
		String group = access.groupOf(toolName);
		if (group == null) {
			return toolName;
		}
		ResKey groupLabel = ToolGroupResources.labelKey(policy, group);
		return toolName + " (" + (groupLabel == null ? group : Resources.getInstance().getString(groupLabel)) + ")";
	}

	@Override
	public String getTooltip(Object object) {
		String name = toolName(object);
		if (name == null || !ToolRegistryService.Module.INSTANCE.isActive()) {
			return null;
		}
		Tool tool = ToolRegistryService.getInstance().getTool(name);
		if (tool == null || StringServices.isEmpty(tool.description())) {
			return null;
		}
		// A tool description is plain text written for a language model, so it may well contain
		// characters that the editor's safe-HTML renderer would reject as markup.
		return TagUtil.encodeXML(tool.description());
	}

	private static String toolName(Object object) {
		return object instanceof String name ? name : null;
	}

}
