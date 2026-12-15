/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.util.Collection;

import com.top_logic.element.boundsec.manager.rule.config.RoleRuleConfig;

/**
 * Source of role rules that the {@link ElementAccessManager} uses in addition to the role rules of
 * its configuration.
 *
 * <p>
 * A module whose role rules are derived from data, e.g. from definitions stored in the knowledge
 * base, delivers them through a contributor registered in
 * {@link ElementAccessManager.Config#getRoleRuleContributors()}. The contributed rules are ordinary
 * role rules: they are resolved, numbered and stored in the security storage like the configured
 * ones. Their identifiers must not clash with the identifiers of other rules, a clashing rule is
 * reported and left out.
 * </p>
 *
 * <p>
 * The access manager asks the contributor when it starts, when it reloads its rules, and after a
 * contributor requested a refresh with {@link ElementAccessManager#refreshRoleRules()}. When the
 * contributor is asked during the startup, the services the access manager depends on are started
 * (among them the knowledge base and the model). A contributor whose rules need another service
 * that is not started yet delivers no rules then, and requests a refresh as soon as its rules are
 * available.
 * </p>
 *
 * <p>
 * The contributor is asked by the thread that loads the rules, possibly concurrently to requests
 * of users. It must therefore compute its rules from committed state only and must not modify
 * persistent objects.
 * </p>
 *
 * <p>
 * The contributor is also asked within the commit of an arbitrary transaction: When another
 * cluster node has updated the security storage for changed rules, the first commit of this node
 * afterwards loads the rules before it computes its own changes of the storage. In this case, the
 * knowledge base is up to date with all revisions committed before, and no other commit runs
 * concurrently. The contributor may read objects of the knowledge base, but must neither start a
 * transaction nor commit, wait for another thread, or rely on the uncommitted changes of the
 * running transaction.
 * </p>
 */
public interface RoleRuleContributor {

	/**
	 * The definitions of the role rules to use in addition to the configured ones.
	 *
	 * @return The rule definitions. A definition that cannot be resolved (e.g. because it names an
	 *         unknown role) is reported and left out, the other rules are used.
	 */
	Collection<? extends RoleRuleConfig> getRoleRules();

}
