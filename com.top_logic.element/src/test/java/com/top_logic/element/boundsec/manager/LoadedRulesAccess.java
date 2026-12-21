/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.sql.SQLException;
import java.util.concurrent.Future;

import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.tool.boundsec.manager.AccessManager;

/**
 * Access to the loaded rules of the {@link StorageAccessManager} for tests that simulate a cluster
 * node whose rules are outdated, or that start and stop an access manager themselves.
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
	 * The given rules returned by {@link #current()}, as loaded on a node before they are brought
	 * in line with the security storage.
	 */
	public static Object withoutGeneration(Object rules) {
		return ((ElementAccessManager.LoadedRules) rules).withGeneration(ElementAccessManager.LoadedRules.NO_GENERATION);
	}

	/**
	 * Deletes the stored numbers and generation of the role rules, as in a database whose security
	 * storage was never built.
	 */
	public static void clearStoredState() {
		ConnectionPool pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, RoleRuleNumbers.PROPERTY, null);
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, RoleRuleNumbers.GENERATION_PROPERTY,
				null);
			connection.commit();
		} catch (SQLException ex) {
			throw new IllegalStateException(ex);
		} finally {
			pool.releaseWriteConnection(connection);
		}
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

	/**
	 * Creates another access manager with the configuration of the active one, without making it the
	 * active service.
	 *
	 * @see #start(StorageAccessManager)
	 */
	public static StorageAccessManager createInactive() {
		return (StorageAccessManager) TypedConfigUtil.createInstance(accessManager().getConfig());
	}

	/**
	 * Starts an access manager created with {@link #createInactive()}.
	 *
	 * @see #stop(StorageAccessManager)
	 */
	public static void start(StorageAccessManager accessManager) {
		accessManager.startUp();
	}

	/**
	 * Lets the active access manager react as if another cluster node had announced a load of the
	 * role rules.
	 */
	public static Future<Boolean> announceLoadOfAnotherNode() {
		return accessManager().scheduleFollowUp();
	}

	/**
	 * Stops an access manager started with {@link #start(StorageAccessManager)}.
	 */
	public static void stop(StorageAccessManager accessManager) {
		accessManager.shutDown();
	}

	private static StorageAccessManager accessManager() {
		return (StorageAccessManager) AccessManager.getInstance();
	}

}
