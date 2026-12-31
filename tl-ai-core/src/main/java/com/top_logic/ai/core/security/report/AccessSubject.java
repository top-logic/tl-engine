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
import com.top_logic.ai.core.security.EffectiveToolAccess;
import com.top_logic.ai.core.security.RunAuthorization;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.TLCollator;

/**
 * Whose effective rights are reported: an account, or a role without an account.
 *
 * @param account
 *        The account, or <code>null</code> if a role is asked about.
 * @param role
 *        The name of the role, or <code>null</code> if an account is asked about.
 */
public record AccessSubject(Person account, String role) {

	/** The given account with all roles it holds. */
	public static AccessSubject ofAccount(Person account) {
		return new AccessSubject(account, null);
	}

	/** Somebody holding the role of the given name and no other. */
	public static AccessSubject ofRole(String roleName) {
		return new AccessSubject(null, roleName);
	}

	/**
	 * The accounts and roles offered for selection: every account by login, then the roles the running
	 * policy configures.
	 *
	 * <p>
	 * Not every role of the application. The hypothetical question an administrator has is "what would
	 * this entry of my policy give somebody", and a role the policy says nothing about reaches exactly
	 * the baseline - which every account in the list already shows.
	 * </p>
	 */
	public static List<AccessSubject> all() {
		List<Person> accounts = new ArrayList<>(Person.all());
		accounts.sort(Comparator.comparing(Person::getName, TLCollator.newCachingInstance()));

		List<AccessSubject> result = new ArrayList<>();
		for (Person account : accounts) {
			result.add(ofAccount(account));
		}
		if (AiToolAccessService.Module.INSTANCE.isActive()) {
			List<String> roleNames = new ArrayList<>(AiToolAccessService.policy().getToolAccess().keySet());
			roleNames.sort(new TLCollator());
			for (String roleName : roleNames) {
				result.add(ofRole(roleName));
			}
		}
		return result;
	}

	/** Whether this is an account that the policy does not restrict. */
	boolean isAdministrator() {
		return account() != null && account().isAdmin();
	}

	/** The roles the sections about agents, models and MCP servers are decided by. */
	Set<String> heldRoleNames() {
		return account() != null ? AiToolAccessService.heldRoleNames(account()) : Set.of(role());
	}

	/** What the running policy lets a run of this subject call. */
	EffectiveToolAccess toolAccess(RunMode mode) {
		boolean background = mode == RunMode.BACKGROUND;
		return account() != null
			? AiToolAccessService.effectiveAccessFor(account(), background)
			: AiToolAccessService.effectiveAccessForRoles(Set.of(role()), background);
	}

	/** Which agents, models and MCP servers the running policy lets this subject use. */
	RunAuthorization runAccess() {
		return account() != null
			? AiToolAccessService.effectiveRunAccessFor(account())
			: AiToolAccessService.effectiveRunAccessForRoles(Set.of(role()));
	}

}
