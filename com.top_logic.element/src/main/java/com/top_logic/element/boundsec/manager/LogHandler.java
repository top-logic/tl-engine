/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.util.Map;
import java.util.Set;

import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.model.cs.TLObjectChangeSet;

/**
 * Logging during security update.
 * 
 * @author    <a href="mailto:tsa@top-logic.com">tsa</a>
 */
public interface LogHandler {

	/**
	 * Logs a security update.
	 * 
	 * @param changes
	 *        The changes that caused the security update.
	 * @param aRulesToObjectsMap
	 *        Mapping of the affected role rules to the objects whose roles were updated.
	 * @param aInvalidObjects
	 *        Objects whose security information was invalidated.
	 */
	void logSecurityUpdate(TLObjectChangeSet changes, Map aRulesToObjectsMap,
            Set aInvalidObjects);

	/**
	 * Logs the role rules that are computed for all objects they apply to, because the affected
	 * objects could not be determined.
	 *
	 * <p>
	 * Called after {@link #logSecurityUpdate(TLObjectChangeSet, Map, Set)} once for each round of the
	 * update that computes such rules.
	 * </p>
	 *
	 * @param round
	 *        The number of the round, starting with 1.
	 * @param rules
	 *        The completely computed rules.
	 */
	default void logCompleteRules(int round, Set<RoleProvider> rules) {
		// Nothing logged by default.
	}

}

