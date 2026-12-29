/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.PolicyTools;
import com.top_logic.ai.core.security.RoleToolAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.ai.core.security.ToolAuthorization;
import com.top_logic.ai.core.security.ToolIdentity;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;

/**
 * Computes the tool catalog: each of the {@link PolicyTools}, joined with what the saved policy says about it.
 *
 * <p>
 * The overview an editor of the policy cannot give. An editor shows the <em>names</em> a policy
 * refers to - a group name, eighty tool names in a flat picker - and nowhere the relation between
 * them, so granting {@code data.read} is granting blind. This catalog is that relation.
 * </p>
 *
 * <p>
 * Reads the <em>saved</em> policy - what the configuration files say, which is what the next start
 * applies. The {@link EffectiveAccessReport effective rights} are the ones that answer for the running
 * service.
 * </p>
 *
 * @see AiToolAccessService#differsFromRunningPolicy(ToolAccessPolicy)
 */
public class ToolCatalogReport {

	private ToolCatalogReport() {
		// Static utility.
	}

	/**
	 * The rows of the catalog, the tools without a capability group first.
	 *
	 * @return One row for each of the {@link PolicyTools}. Empty while the service is down: a catalog that showed
	 *         tools without their policy would answer the one question it exists for with a blank
	 *         column.
	 */
	public static List<ToolCatalogEntry> rows() {
		if (!AiToolAccessService.Module.INSTANCE.isActive()
			|| !ToolRegistryService.Module.INSTANCE.isActive()) {
			return List.of();
		}
		ToolAccessPolicy policy = AiToolAccessService.savedPolicy();
		if (policy == null) {
			return List.of();
		}
		return rows(policy, PolicyTools.getTools());
	}

	/**
	 * The rows of the given tools under the given policy, the tools without a capability group first.
	 */
	static List<ToolCatalogEntry> rows(ToolAccessPolicy policy, Iterable<? extends Tool> tools) {
		RoleToolAccess access = AiToolAccessService.evaluate(policy);
		ToolAuthorization.Identities identities = AiToolAccessService.identities();

		List<ToolCatalogEntry> rows = new ArrayList<>();
		for (Tool tool : tools) {
			ToolIdentity identity = identities.identify(tool);
			rows.add(new ToolCatalogEntry(
				identity.displayName(),
				tool.description() == null ? "" : tool.description(),
				access.groupOf(identity),
				access.groupSourceOf(identity),
				AiToolAccessService.rolesReaching(policy, access, identity),
				access.explain(Set.of(), identity).allowed()));
		}
		// Ungrouped tools first: they are the state an administrator has to act on, and a warning that
		// needs scrolling to is a warning nobody sees. The rest by group, then by name, so that "which
		// tools are in data.read" is one glance rather than a filter.
		rows.sort(Comparator
			.comparing((ToolCatalogEntry row) -> row.isUnclassified() ? 0 : 1)
			.thenComparing(row -> row.group() == null ? "" : row.group())
			.thenComparing(ToolCatalogEntry::qualifiedName));
		return rows;
	}

}
