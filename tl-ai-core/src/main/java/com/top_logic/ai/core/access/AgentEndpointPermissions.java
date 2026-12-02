/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.access;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.RoleToolAccess;
import com.top_logic.ai.core.security.RoleToolAccess.Decision;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.ai.core.security.ToolAccessPolicy.GroupMembership;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionConfig;
import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionContributor;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Contributes one {@link AccessTokenPermissions access token permission} per tool group to the
 * agent endpoints, MCP and A2A.
 *
 * <p>
 * The permission of a group is named {@link #PREFIX} followed by the group name, and shown with the
 * label, the description and the preselection of the group's {@code <tool-groups>} entry in the
 * {@link AiToolAccessService tool access policy}, under the heading "Agent interfaces (MCP/A2A)". A
 * token with such permissions admits a client to the agent endpoints for the tools of exactly these
 * groups. A person is offered a group only if their roles grant it.
 * </p>
 *
 * <p>
 * The groups {@link RoleToolAccess#IMPLICIT_BASELINE} grants to every run - conversing and the
 * agent's report on itself - get no permission: a client has them whatever the token says, so a
 * checkbox for them would choose nothing.
 * </p>
 */
public class AgentEndpointPermissions implements PermissionContributor {

	/**
	 * Start of the name of every permission this contributor offers; the rest of the name is the
	 * tool group.
	 */
	public static final String PREFIX = "agent-endpoints:";

	private ToolAccessPolicy _policy;

	private List<PermissionConfig> _permissions = List.of();

	/**
	 * Creates a {@link AgentEndpointPermissions}.
	 */
	@CalledByReflection
	public AgentEndpointPermissions() {
		super();
	}

	@Override
	public synchronized Collection<PermissionConfig> getPermissions() {
		ToolAccessPolicy policy = AiToolAccessService.policy();
		if (policy != _policy) {
			// A restart of the access service brings a new policy; the permissions are rebuilt then
			// only, so that a permission chosen in a dialog stays one of the offered.
			_policy = policy;
			_permissions = policy == null ? List.of() : permissions(policy);
		}
		return _permissions;
	}

	private static List<PermissionConfig> permissions(ToolAccessPolicy policy) {
		List<PermissionConfig> result = new ArrayList<>();
		for (GroupMembership group : policy.getToolGroups().values()) {
			String name = group.getName();
			if (RoleToolAccess.IMPLICIT_BASELINE.contains(name)) {
				continue;
			}
			PermissionConfig permission = TypedConfiguration.newConfigItem(PermissionConfig.class);
			permission.setName(permissionName(name));
			permission.setLabel(group.getLabel() == null ? ResKey.text(name) : group.getLabel());
			permission.setDescription(group.getDescription());
			permission.setPreselected(group.isPreselected());
			permission.setCategory(I18NConstants.PERMISSION_CATEGORY_AGENT_ENDPOINTS);
			result.add(permission);
		}
		return List.copyOf(result);
	}

	@Override
	public boolean isAvailable(PermissionConfig permission, Person account) {
		String group = groupOf(permission.getName());
		if (group == null || account == null || !AiToolAccessService.Module.INSTANCE.isActive()) {
			return false;
		}
		if (account.isAdmin()) {
			return true;
		}
		RoleToolAccess access = AiToolAccessService.getInstance().getAccess();
		return access.checkCapability(AiToolAccessService.heldRoleNames(account), group,
			"connecting an application") instanceof Decision.Granted;
	}

	/**
	 * The name of the permission for the given tool group.
	 */
	public static String permissionName(String group) {
		return PREFIX + group;
	}

	/**
	 * The tool group the permission with the given name stands for.
	 *
	 * @return The group, or <code>null</code> if the name is no permission of this contributor.
	 */
	public static String groupOf(String permission) {
		if (permission == null || !permission.startsWith(PREFIX) || permission.length() == PREFIX.length()) {
			return null;
		}
		return permission.substring(PREFIX.length());
	}

	/**
	 * The tool groups the given token admits a client to at the agent endpoints.
	 *
	 * @return The groups, empty for a token that does not admit to the agent endpoints.
	 */
	public static Set<String> groups(AccessToken token) {
		Set<String> result = new LinkedHashSet<>();
		for (String permission : AccessTokens.permissions(token)) {
			String group = groupOf(permission);
			if (group != null) {
				result.add(group);
			}
		}
		return result;
	}

	/**
	 * Whether the given token admits a client to the agent endpoints, that is, grants at least one
	 * tool group.
	 */
	public static boolean admits(AccessToken token) {
		return !groups(token).isEmpty();
	}

}
