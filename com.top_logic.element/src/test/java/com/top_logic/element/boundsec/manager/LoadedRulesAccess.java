/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.sql.SQLException;

import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.tool.boundsec.manager.AccessManager;

/**
 * Access to the loaded rules of the {@link StorageAccessManager} for tests that simulate a cluster
 * node whose rules are outdated.
 */
public final class LoadedRulesAccess {

	private LoadedRulesAccess() {
		// Static access only.
	}

	/**
	 * The currently loaded rules, to be passed to {@link #restore(Object)}.
	 */
	public static Object current() {
		return accessManager().getLoadedRules();
	}

	/**
	 * Replaces the loaded rules with rules returned by {@link #current()} before, as if this node
	 * had not loaded the rules since then.
	 */
	public static void restore(Object rules) {
		accessManager().setLoadedRules((ElementAccessManager.LoadedRules) rules);
	}

	/**
	 * The generation of the loaded rules.
	 */
	public static long loadedGeneration() {
		return accessManager().getLoadedRules().getGeneration();
	}

	/**
	 * The stored generation of the security storage.
	 */
	public static long storedGeneration() {
		ConnectionPool pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		PooledConnection connection = pool.borrowReadConnection();
		try {
			return RoleRuleNumbers.readGeneration(connection);
		} catch (SQLException ex) {
			throw new IllegalStateException(ex);
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

	private static StorageAccessManager accessManager() {
		return (StorageAccessManager) AccessManager.getInstance();
	}

}
