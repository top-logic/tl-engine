/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.security.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.util.ResKey;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.ai.core.security.ToolAccessPolicy.BackgroundAllowlist;
import com.top_logic.ai.core.security.ToolAccessPolicy.Grant;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;

/**
 * What a policy does that its author probably did not mean, said in the language of whoever is
 * editing it.
 *
 * <p>
 * A <em>warning</em> is about a policy that starts and surprises. Warnings are shown permanently and
 * never block anything. What would stop the next application start is a refusal, see
 * {@link AiToolAccessService#refusals(ToolAccessPolicy)}.
 * </p>
 */
/*
 * The warnings are the "coalesced foot-gun" pattern of the concept's research: one effective sentence per
 * combination that surprises, rather than one innocuous row per capability. They are computed from the
 * whole policy, because every one of them is about two settings at once.
 */
public class PolicyChecks {

	private PolicyChecks() {
		// Static utility.
	}

	/**
	 * What the given policy does that its author probably did not mean.
	 *
	 * @param policy
	 *        The policy to check.
	 * @param rolesWithModelRights
	 *        The roles some Read, Write or Create grant of the model access rights names. Never
	 *        <code>null</code>; empty when there is nothing to compare against, which then produces no
	 *        warning rather than one about every role.
	 * @param partsWithoutSecurity
	 *        The types and modules the model access rights mark {@code without-security}, see
	 *        {@link AiToolAccessService#partsWithoutSecurity()}. Never <code>null</code>.
	 * @return One message per finding, in a stable order; empty for a policy with no surprises.
	 */
	public static List<ResKey> warnings(ToolAccessPolicy policy, Set<String> rolesWithModelRights,
			Set<String> partsWithoutSecurity) {
		List<ResKey> result = new ArrayList<>();
		for (Map.Entry<String, RoleAccess> configured : new TreeMap<>(policy.getToolAccess()).entrySet()) {
			warnAboutRole(configured.getKey(), configured.getValue(), rolesWithModelRights,
				partsWithoutSecurity, result);
		}
		warnAboutBackgroundLimit(policy, result);
		return result;
	}

	private static void warnAboutRole(String roleName, RoleAccess role,
			Set<String> rolesWithModelRights, Set<String> partsWithoutSecurity, List<ResKey> result) {
		Set<String> granted = grantedGroups(role);

		if (granted.contains(ToolGroups.SCRIPT) && granted.contains(ToolGroups.DATA_WRITE)) {
			result.add(I18NConstants.WARN_SCRIPT_WITH_DATA_WRITE__ROLE.fill(roleName));
		} else if (granted.contains(ToolGroups.SCRIPT)) {
			result.add(I18NConstants.WARN_SCRIPT_WITHOUT_DATA_WRITE__ROLE.fill(roleName));
		}
		if (granted.contains(ToolGroups.EGRESS)
			&& (granted.contains(ToolGroups.DATA_READ) || granted.contains(ToolGroups.DATA_WRITE))) {
			result.add(I18NConstants.WARN_DATA_AND_EGRESS__ROLE.fill(roleName));
		}
		if (granted.contains(ToolGroups.AGENT_AUTHORING)) {
			result.add(I18NConstants.WARN_AGENT_AUTHORING__ROLE.fill(roleName));
		}

		Set<String> dataGroups = new TreeSet<>(granted);
		dataGroups.retainAll(Set.of(ToolGroups.DATA_READ, ToolGroups.DATA_WRITE));
		if (!dataGroups.isEmpty() && !rolesWithModelRights.isEmpty()
			&& !rolesWithModelRights.contains(roleName)) {
			result.add(dataRoleWithoutModelRights(roleName, dataGroups, partsWithoutSecurity));
		}

		boolean saysAnything = !role.getGrants().isEmpty() || !role.getDenies().isEmpty();
		if (saysAnything && SecurityRoleKind.of(roleName) == SecurityRoleKind.INTERNAL) {
			result.add(I18NConstants.WARN_INTERNAL_ROLE__ROLE.fill(roleName));
		}
		if (!role.getGrants().isEmpty() && SecurityRoleKind.EVERY_ACCOUNT.equals(roleName)) {
			result.add(I18NConstants.WARN_EVERY_ACCOUNT_ROLE__ROLE.fill(roleName));
		}
	}

	/**
	 * The warning about a role holding data capabilities that no Read, Write or Create grant names.
	 *
	 * <p>
	 * Where the model access rights mark types or modules {@code without-security}, the role's data
	 * tools reach exactly those, so the warning names them instead of saying the tools see nothing
	 * (#609).
	 * </p>
	 *
	 * @param roleName
	 *        The role.
	 * @param dataGroups
	 *        The data capabilities the role holds.
	 * @param partsWithoutSecurity
	 *        The types and modules marked {@code without-security}; may be empty.
	 */
	public static ResKey dataRoleWithoutModelRights(String roleName, Set<String> dataGroups,
			Set<String> partsWithoutSecurity) {
		String groups = String.join(", ", new TreeSet<>(dataGroups));
		if (partsWithoutSecurity.isEmpty()) {
			return I18NConstants.WARN_DATA_ROLE_WITHOUT_MODEL_RIGHTS__ROLE_GROUPS.fill(roleName, groups);
		}
		return I18NConstants.WARN_DATA_ROLE_ONLY_WITHOUT_SECURITY__ROLE_GROUPS_PARTS.fill(roleName, groups,
			String.join(", ", new TreeSet<>(partsWithoutSecurity)));
	}

	private static void warnAboutBackgroundLimit(ToolAccessPolicy policy, List<ResKey> result) {
		BackgroundAllowlist allowlist = policy.getBackgroundAllowlist();
		if (allowlist == null) {
			// Already a refusal; saying it twice would only make the refusal harder to find.
			return;
		}
		if (allowlist.isAll()) {
			result.add(I18NConstants.WARN_BACKGROUND_ALL);
			return;
		}
		Set<String> groups = new TreeSet<>();
		for (Grant entry : allowlist.getGrants()) {
			if (entry.getGroup() != null && !entry.getGroup().isBlank()) {
				groups.add(entry.getGroup());
			}
		}
		if (groups.contains(ToolGroups.SCRIPT)) {
			result.add(groups.contains(ToolGroups.DATA_WRITE)
				? I18NConstants.WARN_BACKGROUND_SCRIPT_AND_DATA_WRITE
				: I18NConstants.WARN_BACKGROUND_SCRIPT);
		}
	}

	/** The capability groups the given role entry grants, ignoring the ones it names tools for. */
	private static Set<String> grantedGroups(RoleAccess role) {
		Set<String> result = new TreeSet<>();
		for (Grant entry : role.getGrants()) {
			if (entry.getGroup() != null && !entry.getGroup().isBlank()) {
				result.add(entry.getGroup());
			}
		}
		return result;
	}

}
