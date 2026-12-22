/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Assert;

import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.H2Helper;
import com.top_logic.basic.sql.PooledConnection;

/**
 * Execution plans of the statements that a test executes in an H2 database.
 *
 * <p>
 * The statements are taken from the query statistics of H2, which are collected until
 * {@link #close()}.
 * </p>
 */
public class H2QueryPlans implements AutoCloseable {

	private static final Pattern INDEX_CONDITION = Pattern.compile("/\\* ([^:*]+): ([^*]*)\\*/");

	private static final Pattern SCAN_COUNT = Pattern.compile("/\\* scanCount: (\\d+) \\*/");

	private final ConnectionPool _pool;

	/**
	 * Creates {@link H2QueryPlans} and starts to collect statements.
	 *
	 * @param pool
	 *        The database, see {@link #isSupported(ConnectionPool)}.
	 */
	public H2QueryPlans(ConnectionPool pool) throws SQLException {
		_pool = pool;
		startStatistics();
	}

	/**
	 * Whether the given pool accesses an H2 database.
	 */
	public static boolean isSupported(ConnectionPool pool) throws SQLException {
		return pool.getSQLDialect() instanceof H2Helper;
	}

	/**
	 * The index used by the given plan and the condition evaluated with it, e.g.
	 * <code>PUBLIC.B_NAME: NAME = ?1</code>.
	 */
	public static String indexCondition(String plan) {
		Matcher matcher = INDEX_CONDITION.matcher(plan);
		Assert.assertTrue("No index condition in plan: " + plan, matcher.find());
		return matcher.group(1) + ": " + matcher.group(2);
	}

	/**
	 * The number of rows read by the given plan.
	 */
	public static int scanCount(String plan) {
		Matcher matcher = SCAN_COUNT.matcher(plan);
		Assert.assertTrue("No scan count in plan: " + plan, matcher.find());
		return Integer.parseInt(matcher.group(1));
	}

	private void startStatistics() throws SQLException {
		// Disabling resets the statistics collected so far.
		execute("SET QUERY_STATISTICS FALSE");
		execute("SET QUERY_STATISTICS_MAX_ENTRIES 1000");
		execute("SET QUERY_STATISTICS TRUE");
	}

	@Override
	public void close() throws SQLException {
		execute("SET QUERY_STATISTICS FALSE");
	}

	private void execute(String sql) throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			try (Statement stmt = connection.createStatement()) {
				stmt.execute(sql);
			}
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Finds the single statement that was executed since the creation, that matches the given filter and
	 * returns its <code>EXPLAIN ANALYZE</code> plan.
	 *
	 * @param filter
	 *        Selects the statement by its SQL text.
	 * @param parameters
	 *        The values for the parameters of the statement in the order of the text.
	 */
	public String explain(Predicate<String> filter, Object... parameters) throws SQLException {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			try (Statement stmt = connection.createStatement()) {
				List<String> statements = new ArrayList<>();
				try (ResultSet result =
					stmt.executeQuery("SELECT SQL_STATEMENT FROM INFORMATION_SCHEMA.QUERY_STATISTICS")) {
					while (result.next()) {
						String sql = result.getString(1);
						if (filter.test(sql)) {
							statements.add(sql);
						}
					}
				}
				Assert.assertEquals("Statements: " + statements, 1, statements.size());

				try (PreparedStatement explain =
					connection.prepareStatement("EXPLAIN ANALYZE " + statements.get(0))) {
					for (int n = 0; n < parameters.length; n++) {
						explain.setObject(n + 1, parameters[n]);
					}
					try (ResultSet plan = explain.executeQuery()) {
						Assert.assertTrue(plan.next());
						return plan.getString(1);
					}
				}
			}
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

}
