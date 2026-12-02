/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the credential of an external client (MCP, A2A) lets its runs use.
 *
 * <p>
 * A client of an agent endpoint has no human to approve a tool call. Its upper limit is not the
 * policy's {@code <background-allowlist>}, which bounds the unattended runs of the application
 * itself, but its credential: a personal access token or an OAuth grant names the tool groups the
 * person who connected the client chose ({@link #of(Collection)}). A credential bound to a fixed
 * account by an administrator - an API key, an external OAuth bearer token - names no groups and
 * uses what the roles of that account grant ({@link #UNRESTRICTED}). The roles of the account, the
 * published tools and the model access rights apply in either case.
 * </p>
 *
 * @param toolGroups
 *        The tool groups the credential grants, or <code>null</code> for a credential that names
 *        none. The groups every run holds ({@link RoleToolAccess#IMPLICIT_BASELINE}) are reachable in
 *        any case.
 */
public record CredentialScope(Set<String> toolGroups) {

	/**
	 * The scope of a credential that names no tool groups: its runs use what the roles of its
	 * account grant.
	 */
	public static final CredentialScope UNRESTRICTED = new CredentialScope(null);

	/** */
	public CredentialScope {
		toolGroups = toolGroups == null ? null : Set.copyOf(toolGroups);
	}

	/**
	 * The scope of a credential granting the given tool groups.
	 *
	 * @param toolGroups
	 *        The tool groups, or <code>null</code> for a credential that names none, which is
	 *        {@link #UNRESTRICTED}.
	 */
	public static CredentialScope of(Collection<String> toolGroups) {
		return toolGroups == null ? UNRESTRICTED : new CredentialScope(Set.copyOf(toolGroups));
	}

	/**
	 * Whether the credential lets its runs use the given capability (tool group).
	 *
	 * @param capability
	 *        The group, may be <code>null</code> for an ungrouped tool.
	 */
	public boolean admits(String capability) {
		if (toolGroups == null) {
			return true;
		}
		return capability != null
			&& (RoleToolAccess.IMPLICIT_BASELINE.contains(capability) || toolGroups.contains(capability));
	}

	@Override
	public String toString() {
		return toolGroups == null ? "unrestricted" : new TreeSet<>(toolGroups).toString();
	}
}
