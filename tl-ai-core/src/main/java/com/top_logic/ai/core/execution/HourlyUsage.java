/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.Revision;

/**
 * The sum of the {@link UsageRecord}s of one hour.
 *
 * <p>
 * Computed by the database: the limits on the whole installation sum up to a month of the records of
 * every account at each run start, and a query of the knowledge base would load each record as an
 * object.
 * </p>
 *
 * @param startOfHour
 *        The hour.
 * @param tokens
 *        The tokens that count against a budget: input, output, and what was read from and written to
 *        the cache.
 * @param usd
 *        What they cost, in US dollars.
 */
record HourlyUsage(Date startOfHour, long tokens, double usd) {

	private static final String[] TOKENS = { UsageRecord.INPUT_TOKENS_ATTR, UsageRecord.OUTPUT_TOKENS_ATTR,
		UsageRecord.CACHE_READ_TOKENS_ATTR, UsageRecord.CACHE_WRITE_TOKENS_ATTR };

	/**
	 * Sums the committed records of the given selection.
	 *
	 * @param after
	 *        Only the hours that start after this time are read; <code>null</code> for all.
	 * @return One entry for each hour with a record, in no particular order.
	 */
	static List<HourlyUsage> read(KnowledgeBase kb, UsageSelection selection, Date after) {
		ConnectionPool pool = KBUtils.getConnectionPool(kb);
		try {
			Query query = new Query(pool.getSQLDialect(),
				(MOStructure) kb.getMORepository().getMetaObject(UsageRecord.TABLE_NAME));
			return query.execute(pool, kb.getHistoryManager().getTrunk().getBranchId(), selection, after);
		} catch (SQLException ex) {
			throw new KnowledgeBaseRuntimeException("Cannot sum the usage records of " + selection + ".", ex);
		}
	}

	/** The statement and the values of its parameters. */
	private static final class Query {

		private final DBHelper _dialect;

		private final MOStructure _table;

		private final StringBuilder _where = new StringBuilder();

		private final List<Object> _values = new ArrayList<>();

		private final List<DBType> _types = new ArrayList<>();

		Query(DBHelper dialect, MOStructure table) {
			_dialect = dialect;
			_table = table;
		}

		List<HourlyUsage> execute(ConnectionPool pool, long branch, UsageSelection selection, Date after)
				throws SQLException {
			DBAttribute hour = column(UsageRecord.START_OF_HOUR_ATTR);
			// The table holds the replaced and deleted versions of a record until the engine cleans up.
			where(column(BasicTypes.REV_MAX_ATTRIBUTE_NAME), "=", Long.valueOf(Revision.CURRENT_REV));
			if (_table.getDBMapping().multipleBranches()) {
				where(column(BasicTypes.BRANCH_ATTRIBUTE_NAME), "=", Long.valueOf(branch));
			}
			if (selection.account() != null) {
				DBAttribute account = ((MOReference) _table.getAttributeOrNull(UsageRecord.ACCOUNT_ATTR))
					.getColumn(ReferencePart.name);
				where(account, "=", selection.account().tHandle().getObjectName());
			}
			if (after != null) {
				where(hour, ">", after);
			}
			whereNamed(UsageRecord.AGENT_ATTR, selection.agent());
			whereNamed(UsageRecord.PROVIDER_ATTR, selection.provider());
			whereNamed(UsageRecord.MODEL_ATTR, selection.model());

			StringBuilder tokens = new StringBuilder();
			for (String attribute : TOKENS) {
				tokens.append(tokens.isEmpty() ? "" : " + ").append(ref(column(attribute)));
			}
			String sql = "SELECT " + ref(hour) + ", SUM(" + tokens + "), SUM(" + ref(column(UsageRecord.COST_ATTR))
				+ ") FROM " + _dialect.tableRef(_table.getDBMapping().getDBName()) + _where
				+ " GROUP BY " + ref(hour);

			int retry = _dialect.retryCount();
			while (true) {
				PooledConnection connection = pool.borrowReadConnection();
				try {
					return execute(connection, sql, hour.getSQLType());
				} catch (SQLException ex) {
					if (!_dialect.canRetry(ex) || --retry <= 0) {
						throw ex;
					}
					connection.closeConnection(ex);
				} finally {
					pool.releaseReadConnection(connection);
				}
			}
		}

		private List<HourlyUsage> execute(PooledConnection connection, String sql, DBType hourType)
				throws SQLException {
			List<HourlyUsage> result = new ArrayList<>();
			// The statement is built from the names of the table alone; the values are parameters.
			try (PreparedStatement statement = connection.prepareStatement(sql)) {
				for (int n = 0; n < _values.size(); n++) {
					_dialect.setFromJava(statement, _values.get(n), n + 1, _types.get(n));
				}
				try (ResultSet rows = statement.executeQuery()) {
					while (rows.next()) {
						result.add(new HourlyUsage((Date) _dialect.mapToJava(rows, 1, hourType), rows.getLong(2),
							rows.getDouble(3)));
					}
				}
			}
			return result;
		}

		private void whereNamed(String attribute, String name) {
			if (name != null) {
				where(column(attribute), "=", name);
			}
		}

		private void where(DBAttribute column, String operator, Object value) {
			_where.append(_where.isEmpty() ? " WHERE " : " AND ").append(ref(column)).append(operator).append('?');
			_values.add(value);
			_types.add(column.getSQLType());
		}

		private String ref(DBAttribute column) {
			return _dialect.columnRef(column.getDBName());
		}

		private DBAttribute column(String attribute) {
			return _table.getAttributeOrNull(attribute).getDbMapping()[0];
		}
	}

}
