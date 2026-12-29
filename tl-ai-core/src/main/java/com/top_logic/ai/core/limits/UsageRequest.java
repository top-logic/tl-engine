/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.Set;

import com.top_logic.ai.core.execution.UsageAttribution;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The request to a model a {@link UsageLimit} is asked about.
 *
 * <p>
 * The limits are asked before a run is built, when only its account is known, again before its first
 * request, and for each request it makes. What is not known yet is <code>null</code>.
 * </p>
 *
 * @param account
 *        The account the request is made for; <code>null</code> for a run nobody is accountable for.
 * @param heldRoles
 *        The names of the roles the account holds on the security root; never <code>null</code>.
 * @param agent
 *        The name of the agent that makes the request, or <code>null</code>.
 * @param provider
 *        The id of the provider that serves the model, see {@link UsageAttribution#provider()}, or
 *        <code>null</code>.
 * @param model
 *        The name of the model, or <code>null</code>.
 */
public record UsageRequest(Person account, Set<String> heldRoles, String agent, String provider, String model) {

	/** Creates a {@link UsageRequest}. */
	public UsageRequest {
		heldRoles = heldRoles == null ? Set.of() : Set.copyOf(heldRoles);
	}

	/** What is known of the request, for the log. */
	@Override
	public String toString() {
		StringBuilder result = new StringBuilder(
			account == null ? "no account" : "account '" + account.getName() + "'");
		append(result, "agent", agent);
		append(result, "model", model);
		return result.toString();
	}

	private static void append(StringBuilder result, String kind, String name) {
		if (name != null) {
			result.append(", ").append(kind).append(" '").append(name).append("'");
		}
	}

}
