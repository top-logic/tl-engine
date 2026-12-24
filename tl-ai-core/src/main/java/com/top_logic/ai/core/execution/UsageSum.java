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
import java.util.Collection;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.basic.TLID;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClassifier;

/**
 * The sum of the {@link UsageRecord}s of one hour that have the same {@link UsageCharacteristic}s.
 *
 * <p>
 * Computed by the database: a limit on the whole installation sums a month of the records of every
 * account at each run start, and an evaluation a year of them. A query of the knowledge base would
 * load each record as an object.
 * </p>
 *
 * <p>
 * A characteristic the records were not told apart by is <code>null</code>, like one a record does
 * not state.
 * </p>
 *
 * @param startOfHour
 *        The hour.
 * @param account
 *        The account; <code>null</code> also when it is deleted.
 * @param accountName
 *        The name of the account when the usage was recorded, kept when the account is deleted.
 * @param agent
 *        The name of the agent.
 * @param provider
 *        The id of the provider.
 * @param model
 *        The name of the model.
 * @param purpose
 *        What the requests were made for.
 * @param inputTokens
 *        The tokens the models read, without those read from or written to the cache.
 * @param outputTokens
 *        What the models wrote, the {@code thinkingTokens} included.
 * @param thinkingTokens
 *        The share of the {@code outputTokens} the models thought with.
 * @param cacheReadTokens
 *        The tokens the models read from the cache.
 * @param cacheWriteTokens
 *        The tokens written to the cache.
 * @param usd
 *        What the requests cost in US dollars; 0 also when no price was known.
 */
public record UsageSum(Date startOfHour, Person account, String accountName, String agent, String provider,
		String model, TLClassifier purpose, long inputTokens, long outputTokens, long thinkingTokens,
		long cacheReadTokens, long cacheWriteTokens, double usd) {

	private static final List<String> SUMMED = List.of(
		UsageRecord.INPUT_TOKENS_ATTR,
		UsageRecord.OUTPUT_TOKENS_ATTR,
		UsageRecord.THINKING_TOKENS_ATTR,
		UsageRecord.CACHE_READ_TOKENS_ATTR,
		UsageRecord.CACHE_WRITE_TOKENS_ATTR,
		UsageRecord.COST_ATTR);

	/**
	 * The tokens that count against a budget: input, output, and what was read from and written to
	 * the cache.
	 */
	public long tokens() {
		return billableTokens() + cacheReadTokens + cacheWriteTokens;
	}

	/** Input plus output, without the cache traffic. */
	public long billableTokens() {
		return inputTokens + outputTokens;
	}

	/**
	 * Sums the committed records of the given selection, without a check of access rights.
	 *
	 * <p>
	 * The newest committed state is read, whatever revision the interaction of the caller sees. What
	 * is still queued for the writer thread of the {@link AgentExecutionStore} is not contained.
	 * </p>
	 *
	 * @param selection
	 *        Which records are summed, with the names as they are stored.
	 * @param from
	 *        Only the hours starting at this time or later are read; <code>null</code> for no limit.
	 * @param to
	 *        Only the hours starting before this time are read; <code>null</code> for no limit.
	 * @param characteristics
	 *        What the records of an hour are told apart by; empty for one sum for each hour.
	 * @return One entry for each hour with a record and each combination of the characteristics in
	 *         it, in no particular order.
	 */
	public static List<UsageSum> read(UsageSelection selection, Date from, Date to,
			Set<UsageCharacteristic> characteristics) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		ConnectionPool pool = KBUtils.getConnectionPool(kb);
		try {
			Query query = new Query(pool.getSQLDialect(),
				(MOStructure) kb.getMORepository().getMetaObject(UsageRecord.TABLE_NAME), characteristics);
			return query.execute(kb, pool, selection, from, to);
		} catch (SQLException ex) {
			throw new KnowledgeBaseRuntimeException("Cannot sum the usage records of " + selection + ".", ex);
		}
	}

	/** One row of the result, with its references as the identifiers of the objects. */
	private record Row(Date startOfHour, Map<String, Object> group, long[] tokens, double usd) {

		TLID id(String reference) {
			return (TLID) group.get(reference);
		}

		String name(String attribute) {
			return (String) group.get(attribute);
		}

		UsageSum resolve(Map<TLID, Object> accounts, Map<TLID, Object> purposes) {
			return new UsageSum(startOfHour,
				(Person) accounts.get(id(UsageRecord.ACCOUNT_ATTR)), name(UsageRecord.ACCOUNT_NAME_ATTR),
				name(UsageRecord.AGENT_ATTR), name(UsageRecord.PROVIDER_ATTR), name(UsageRecord.MODEL_ATTR),
				(TLClassifier) purposes.get(id(UsageRecord.PURPOSE_ATTR)),
				tokens[0], tokens[1], tokens[2], tokens[3], tokens[4], usd);
		}
	}

	/** The statement and the values of its parameters. */
	private static final class Query {

		private final DBHelper _dialect;

		private final MOStructure _table;

		private final List<String> _group;

		private final StringBuilder _where = new StringBuilder();

		private final List<Object> _values = new ArrayList<>();

		private final List<DBType> _types = new ArrayList<>();

		Query(DBHelper dialect, MOStructure table, Collection<UsageCharacteristic> characteristics) {
			_dialect = dialect;
			_table = table;
			Set<UsageCharacteristic> ordered = EnumSet.noneOf(UsageCharacteristic.class);
			ordered.addAll(characteristics);
			_group = ordered.stream().flatMap(characteristic -> characteristic.attributeNames().stream()).toList();
		}

		List<UsageSum> execute(KnowledgeBase kb, ConnectionPool pool, UsageSelection selection, Date from, Date to)
				throws SQLException {
			long branch = kb.getHistoryManager().getTrunk().getBranchId();
			DBAttribute hour = column(UsageRecord.START_OF_HOUR_ATTR);
			// The table holds the replaced and deleted versions of a record until the engine cleans up.
			where(column(BasicTypes.REV_MAX_ATTRIBUTE_NAME), "=", Long.valueOf(Revision.CURRENT_REV));
			if (_table.getDBMapping().multipleBranches()) {
				where(column(BasicTypes.BRANCH_ATTRIBUTE_NAME), "=", Long.valueOf(branch));
			}
			if (selection.account() != null) {
				where(column(UsageRecord.ACCOUNT_ATTR), "=", selection.account().tHandle().getObjectName());
			}
			if (from != null) {
				where(hour, ">=", from);
			}
			if (to != null) {
				where(hour, "<", to);
			}
			whereNamed(UsageRecord.AGENT_ATTR, selection.agent());
			whereNamed(UsageRecord.PROVIDER_ATTR, selection.provider());
			whereNamed(UsageRecord.MODEL_ATTR, selection.model());

			String group = ref(hour)
				+ _group.stream().map(attribute -> ", " + ref(column(attribute))).collect(Collectors.joining());
			String sums = SUMMED.stream().map(attribute -> ", SUM(" + ref(column(attribute)) + ")")
				.collect(Collectors.joining());
			String sql = "SELECT " + group + sums
				+ " FROM " + _dialect.tableRef(_table.getDBMapping().getDBName()) + _where
				+ " GROUP BY " + group;

			List<Row> rows = execute(pool, sql);
			Map<TLID, Object> accounts = resolve(kb, branch, UsageRecord.ACCOUNT_ATTR, rows);
			Map<TLID, Object> purposes = resolve(kb, branch, UsageRecord.PURPOSE_ATTR, rows);
			return rows.stream().map(row -> row.resolve(accounts, purposes)).toList();
		}

		private List<Row> execute(ConnectionPool pool, String sql) throws SQLException {
			int retry = _dialect.retryCount();
			while (true) {
				PooledConnection connection = pool.borrowReadConnection();
				try {
					return execute(connection, sql);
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

		private List<Row> execute(PooledConnection connection, String sql) throws SQLException {
			List<Row> result = new ArrayList<>();
			// The statement is built from the names of the table alone; the values are parameters.
			try (PreparedStatement statement = connection.prepareStatement(sql)) {
				for (int n = 0; n < _values.size(); n++) {
					_dialect.setFromJava(statement, _values.get(n), n + 1, _types.get(n));
				}
				try (ResultSet rows = statement.executeQuery()) {
					while (rows.next()) {
						result.add(row(rows));
					}
				}
			}
			return result;
		}

		private Row row(ResultSet rows) throws SQLException {
			int index = 1;
			Date hour = (Date) _dialect.mapToJava(rows, index++, column(UsageRecord.START_OF_HOUR_ATTR).getSQLType());
			Map<String, Object> group = new HashMap<>();
			for (String attribute : _group) {
				group.put(attribute, _dialect.mapToJava(rows, index++, column(attribute).getSQLType()));
			}
			long[] tokens = new long[SUMMED.size() - 1];
			for (int n = 0; n < tokens.length; n++) {
				tokens[n] = rows.getLong(index++);
			}
			return new Row(hour, group, tokens, rows.getDouble(index));
		}

		/** The objects the given reference of the rows leads to, a deleted one being absent. */
		private Map<TLID, Object> resolve(KnowledgeBase kb, long branch, String reference, List<Row> rows) {
			Map<TLID, Object> result = new HashMap<>();
			if (!_group.contains(reference)) {
				return result;
			}
			MOReference attribute = (MOReference) _table.getAttributeOrNull(reference);
			for (Row row : rows) {
				TLID id = row.id(reference);
				if (id == null || result.containsKey(id)) {
					continue;
				}
				KnowledgeItem item = kb.resolveObjectKey(
					KBUtils.createObjectKey(branch, Revision.CURRENT_REV, attribute.getMetaObject(), id));
				result.put(id, item == null ? null : item.getWrapper());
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

		/** The column of the given attribute, for a reference the one with the identifier of the object. */
		private DBAttribute column(String name) {
			return _table.getAttributeOrNull(name) instanceof MOReference reference
				? reference.getColumn(ReferencePart.name)
				: _table.getAttributeOrNull(name).getDbMapping()[0];
		}
	}

}
