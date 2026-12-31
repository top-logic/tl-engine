/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.top_logic.basic.Logger;
import com.top_logic.basic.db.sql.Batch;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLQuery.Parameter;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;

/**
 * History of metrics in the database.
 *
 * <p>
 * The values are stored for each minute, and in addition for each hour, so that a long history needs little
 * space. See {@link MetricResolution}.
 * </p>
 *
 * <p>
 * The table is shared by all nodes of a cluster. Each node only writes the rows with its own name. Therefore,
 * the nodes need no coordination. Expired rows are deleted by all nodes, so that nothing remains of a node
 * that no longer exists.
 * </p>
 *
 * <p>
 * All times are given in milliseconds since the epoch.
 * </p>
 *
 * @implNote The values are not stored as objects of the knowledge base, because each step of the recording
 *           would create a revision.
 */
class MetricHistory {

	/** Name of the table, see <code>metrics.schema.xml</code>. */
	static final String TABLE = "TL_METRIC";

	/** Encoded name of the cluster node that has recorded the values, see {@link MetricKey#encodeText(String)}. */
	private static final String NODE_NAME = "NODE_NAME";

	/** Length of the period in milliseconds, see {@link MetricResolution#getMillis()}, or {@link #DETAILS}. */
	private static final String RESOLUTION = "RESOLUTION";

	/**
	 * Value of {@link #RESOLUTION} for the values of an hour that are split by more tags. They have a value of
	 * their own to not be confused with the ones created from the values of the minutes.
	 */
	private static final long DETAILS = -MetricResolution.HOUR.getMillis();

	/** See {@link MetricKey#encodeMetric()}. */
	private static final String METRIC = "METRIC";

	/** See {@link MetricKey#encodeTags()}. */
	private static final String TAGS = "TAGS";

	/** Start of the period. */
	private static final String START_TIME = "START_TIME";

	/** See {@link MetricSample#count()}. */
	private static final String SAMPLE_COUNT = "SAMPLE_COUNT";

	/** See {@link MetricSample#sum()}. */
	private static final String VALUE_SUM = "VALUE_SUM";

	/** See {@link MetricSample#min()}. */
	private static final String VALUE_MIN = "VALUE_MIN";

	/** See {@link MetricSample#max()}. */
	private static final String VALUE_MAX = "VALUE_MAX";

	private static final int MAX_NODE_LENGTH = 100;

	/** Name of the parameter with the exclusive end of a time range. */
	private static final String END_TIME = "END_TIME";

	private static final String NO_ALIAS = NO_TABLE_ALIAS;

	/**
	 * The longest time range, for which each minute is reported: a day, including one with 25 hours.
	 */
	private static final long MAX_MINUTES_RANGE = 25 * MetricResolution.HOUR.getMillis();

	private final ConnectionPool _pool;

	private final String _node;

	private final long _minuteRetention;

	private final long _hourRetention;

	private final CompiledStatement _selectPeriods;

	private final CompiledStatement _selectMetric;

	private final CompiledStatement _selectFirst;

	private final CompiledStatement _selectLast;

	private final CompiledStatement _selectNodes;

	private final CompiledStatement _insert;

	private final CompiledStatement _update;

	private final CompiledStatement _delete;

	/**
	 * Creates a {@link MetricHistory}.
	 *
	 * @param pool
	 *        Access to the database.
	 * @param node
	 *        The name of the cluster node, for which values are written.
	 * @param minuteRetention
	 *        Milliseconds, for which the values of a minute are kept.
	 * @param hourRetention
	 *        Milliseconds, for which the values of an hour are kept.
	 */
	MetricHistory(ConnectionPool pool, String node, long minuteRetention, long hourRetention) throws SQLException {
		_pool = pool;
		_node = nodeName(node);
		_minuteRetention = minuteRetention;
		_hourRetention = hourRetention;

		DBHelper sqlDialect = pool.getSQLDialect();
		_selectPeriods = query(
			parameters(string(NODE_NAME), number(RESOLUTION), number(START_TIME), number(END_TIME)),
			select(
				columns(columnDef(METRIC), columnDef(TAGS), columnDef(START_TIME), columnDef(SAMPLE_COUNT),
					columnDef(VALUE_SUM), columnDef(VALUE_MIN), columnDef(VALUE_MAX)),
				table(TABLE),
				and(eqString(NODE_NAME), eqNumber(RESOLUTION), inTimeRange()))).toSql(sqlDialect);
		_selectMetric = query(
			parameters(string(METRIC), number(RESOLUTION), number(START_TIME), number(END_TIME)),
			select(
				columns(columnDef(NODE_NAME), columnDef(METRIC), columnDef(TAGS), columnDef(START_TIME),
					columnDef(SAMPLE_COUNT), columnDef(VALUE_SUM), columnDef(VALUE_MIN), columnDef(VALUE_MAX)),
				table(TABLE),
				and(eqString(METRIC), eqNumber(RESOLUTION), inTimeRange()))).toSql(sqlDialect);
		_selectFirst = query(
			parameters(string(NODE_NAME), number(RESOLUTION), number(START_TIME)),
			select(
				columns(columnDef(min(column(START_TIME)), START_TIME)),
				table(TABLE),
				and(eqString(NODE_NAME), eqNumber(RESOLUTION),
					ge(column(START_TIME), parameter(DBType.LONG, START_TIME))))).toSql(sqlDialect);
		_selectLast = query(
			parameters(string(NODE_NAME), number(RESOLUTION)),
			select(
				columns(columnDef(max(column(START_TIME)), START_TIME)),
				table(TABLE),
				and(eqString(NODE_NAME), eqNumber(RESOLUTION)))).toSql(sqlDialect);
		_selectNodes = query(
			parameters(number(RESOLUTION), number(START_TIME), number(END_TIME)),
			selectDistinct(
				columns(columnDef(NODE_NAME)),
				table(TABLE),
				and(eqNumber(RESOLUTION), inTimeRange()))).toSql(sqlDialect);
		_insert = query(
			rowParameters(),
			insert(
				table(TABLE, NO_ALIAS),
				columnNames(NODE_NAME, RESOLUTION, METRIC, TAGS, START_TIME, SAMPLE_COUNT, VALUE_SUM, VALUE_MIN,
					VALUE_MAX),
				expressions(
					parameter(DBType.STRING, NODE_NAME), parameter(DBType.LONG, RESOLUTION),
					parameter(DBType.STRING, METRIC), parameter(DBType.STRING, TAGS),
					parameter(DBType.LONG, START_TIME), parameter(DBType.LONG, SAMPLE_COUNT),
					parameter(DBType.DOUBLE, VALUE_SUM), parameter(DBType.DOUBLE, VALUE_MIN),
					parameter(DBType.DOUBLE, VALUE_MAX)))).toSql(sqlDialect);
		_update = query(
			rowParameters(),
			update(
				table(TABLE, NO_ALIAS),
				and(eqString(NODE_NAME), eqNumber(RESOLUTION), eqString(METRIC), eqString(TAGS),
					eqNumber(START_TIME)),
				columnNames(SAMPLE_COUNT, VALUE_SUM, VALUE_MIN, VALUE_MAX),
				expressions(
					parameter(DBType.LONG, SAMPLE_COUNT), parameter(DBType.DOUBLE, VALUE_SUM),
					parameter(DBType.DOUBLE, VALUE_MIN), parameter(DBType.DOUBLE, VALUE_MAX)))).toSql(sqlDialect);
		_delete = query(
			parameters(number(RESOLUTION), number(END_TIME)),
			delete(
				table(TABLE, NO_ALIAS),
				and(eqNumber(RESOLUTION), lt(column(START_TIME), parameter(DBType.LONG, END_TIME))))).toSql(sqlDialect);
	}

	private static String nodeName(String node) {
		return MetricKey.encodeText(MetricKey.limit(node, MAX_NODE_LENGTH));
	}

	private static List<Parameter> rowParameters() {
		return parameters(
			string(NODE_NAME), number(RESOLUTION), string(METRIC), string(TAGS), number(START_TIME),
			number(SAMPLE_COUNT), parameterDef(DBType.DOUBLE, VALUE_SUM), parameterDef(DBType.DOUBLE, VALUE_MIN),
			parameterDef(DBType.DOUBLE, VALUE_MAX));
	}

	private static Parameter string(String name) {
		return parameterDef(DBType.STRING, name);
	}

	private static Parameter number(String name) {
		return parameterDef(DBType.LONG, name);
	}

	private static SQLExpression eqString(String column) {
		return eqSQL(column(column), parameter(DBType.STRING, column));
	}

	private static SQLExpression eqNumber(String column) {
		return eqSQL(column(column), parameter(DBType.LONG, column));
	}

	private static SQLExpression inTimeRange() {
		return and(
			ge(column(START_TIME), parameter(DBType.LONG, START_TIME)),
			lt(column(START_TIME), parameter(DBType.LONG, END_TIME)));
	}

	/**
	 * Adds the given values to the minute containing the given time.
	 *
	 * <p>
	 * Values stored for this minute before are complemented, e.g. those recorded before a restart.
	 * </p>
	 */
	void record(long time, Collection<MetricSample> samples) throws SQLException {
		write(MetricResolution.MINUTE.getMillis(), MetricResolution.MINUTE.floor(time), samples, true);
	}

	/**
	 * Adds the given values to the details of the hour containing the given time.
	 */
	void recordDetails(long time, Collection<MetricSample> samples) throws SQLException {
		write(DETAILS, MetricResolution.HOUR.floor(time), samples, true);
	}

	/**
	 * Creates the values for all hours that are complete at the given time from the values of their minutes.
	 *
	 * <p>
	 * Continues with the last hour stored, however long this is ago.
	 * </p>
	 */
	void condense(long now) throws SQLException {
		long end = MetricResolution.HOUR.floor(now);
		// The last hour is created again, because values may have been added meanwhile.
		Long start = selectTime(_selectLast, _node, MetricResolution.HOUR.getMillis());
		long next = start == null ? 0 : start.longValue();
		while (true) {
			Long first = selectTime(_selectFirst, _node, MetricResolution.MINUTE.getMillis(), next);
			if (first == null || first.longValue() >= end) {
				return;
			}
			long hour = MetricResolution.HOUR.floor(first.longValue());
			next = hour + MetricResolution.HOUR.getMillis();
			Map<MetricKey, MetricSample> samples = new LinkedHashMap<>();
			for (Row row : selectPeriods(MetricResolution.MINUTE, hour, next)) {
				samples.merge(row.sample().key(), row.sample(), MetricSample::append);
			}
			write(MetricResolution.HOUR.getMillis(), hour, samples.values(), false);
		}
	}

	/**
	 * Deletes all values, whose retention time has ended at the given time.
	 *
	 * <p>
	 * The values of the minutes of an hour are deleted together. Otherwise, another node could create the value
	 * of an hour from the remaining minutes.
	 * </p>
	 */
	void deleteExpired(long now) throws SQLException {
		deleteBefore(MetricResolution.MINUTE.getMillis(), now - _minuteRetention);
		deleteBefore(MetricResolution.HOUR.getMillis(), now - _hourRetention);
		deleteBefore(DETAILS, now - _hourRetention);
	}

	private void deleteBefore(long resolution, long end) throws SQLException {
		inTransaction(connection -> _delete.executeUpdate(connection, resolution,
			MetricResolution.HOUR.floor(end)));
	}

	/**
	 * The history of a metric.
	 *
	 * @param metric
	 *        The name of the metric.
	 * @param node
	 *        The name of the cluster node, <code>null</code> for all nodes.
	 * @param from
	 *        The start of the time range.
	 * @param to
	 *        The exclusive end of the time range.
	 * @param now
	 *        The current time.
	 * @return One {@link MetricTimeline} for each node and each combination of tag values, all with the same
	 *         {@link MetricTimeline#resolution()}.
	 */
	List<MetricTimeline> load(String metric, String node, long from, long to, long now) throws SQLException {
		MetricResolution resolution = resolution(from, to, now);
		long start = resolution.floor(from);

		List<Row> rows = selectMetric(metric, resolution.getMillis(), resolution, start, to);
		if (resolution == MetricResolution.HOUR) {
			// The values of the current hour are not condensed yet, those of the previous one possibly not.
			long recent = Math.max(start, resolution.floor(now) - resolution.getMillis());
			if (recent < to) {
				rows.addAll(selectMetric(metric, MetricResolution.MINUTE.getMillis(), MetricResolution.MINUTE, recent, to));
			}
		}

		return timelines(rows, node, resolution);
	}

	/**
	 * The {@link #recordDetails(long, Collection) details} of a metric.
	 *
	 * @see #load(String, String, long, long, long)
	 */
	List<MetricTimeline> loadDetails(String metric, String node, long from, long to) throws SQLException {
		MetricResolution resolution = MetricResolution.HOUR;
		return timelines(selectMetric(metric, DETAILS, resolution, resolution.floor(from), to), node, resolution);
	}

	/**
	 * Joins the histories of a metric that has the same values on all nodes.
	 *
	 * <p>
	 * If several nodes have stored a value for the same time, the one of the first node is used.
	 * </p>
	 *
	 * @return At most one {@link MetricTimeline} for each combination of tag values, without a
	 *         {@link MetricTimeline#node() node}.
	 */
	static List<MetricTimeline> join(List<MetricTimeline> timelines) {
		Map<Map<String, String>, TreeMap<Long, MetricPoint>> points = new LinkedHashMap<>();
		Map<Map<String, String>, MetricTimeline> first = new LinkedHashMap<>();
		timelines.stream().sorted(Comparator.comparing(MetricTimeline::node)).forEach(timeline -> {
			first.putIfAbsent(timeline.tags(), timeline);
			TreeMap<Long, MetricPoint> joined = points.computeIfAbsent(timeline.tags(), key -> new TreeMap<>());
			timeline.points().forEach(point -> joined.putIfAbsent(point.time(), point));
		});
		List<MetricTimeline> result = new ArrayList<>();
		first.forEach((tags, timeline) -> result.add(new MetricTimeline(null, timeline.metric(), timeline.tags(),
			timeline.resolution(), List.copyOf(points.get(tags).values()))));
		return result;
	}

	/**
	 * The names of all nodes with values in the given time range.
	 */
	List<String> loadNodes(long from, long to) throws SQLException {
		return read(connection -> {
			Set<String> nodes = new TreeSet<>();
			for (MetricResolution resolution : MetricResolution.values()) {
				try (ResultSet result = _selectNodes.executeQuery(connection, resolution.getMillis(),
					resolution.floor(from), to)) {
					while (result.next()) {
						nodes.add(MetricKey.decodeText(result.getString(1)));
					}
				}
			}
			return List.copyOf(nodes);
		});
	}

	private static List<MetricTimeline> timelines(List<Row> rows, String node, MetricResolution resolution) {
		Map<Series, TreeMap<Long, MetricSample>> stored = new LinkedHashMap<>();
		Map<Series, TreeMap<Long, MetricSample>> condensed = new LinkedHashMap<>();
		String nodeName = node == null ? null : nodeName(node);
		for (Row row : rows) {
			if (nodeName != null && !nodeName.equals(row.node())) {
				continue;
			}
			(row.resolution() == resolution ? stored : condensed)
				.computeIfAbsent(new Series(row.node(), row.sample().key()), key -> new TreeMap<>())
				.merge(resolution.floor(row.time()), row.sample(), MetricSample::append);
		}
		condensed.forEach((series, samples) -> {
			TreeMap<Long, MetricSample> target = stored.computeIfAbsent(series, key -> new TreeMap<>());
			samples.forEach(target::putIfAbsent);
		});

		List<MetricTimeline> result = new ArrayList<>();
		stored.forEach((series, samples) -> {
			List<MetricPoint> points = new ArrayList<>(samples.size());
			samples.forEach((time, sample) -> points
				.add(new MetricPoint(time, sample.count(), sample.sum(), sample.min(), sample.max())));
			result.add(new MetricTimeline(MetricKey.decodeText(series.node()), series.key().metric(), series.key().tags(), resolution,
				Collections.unmodifiableList(points)));
		});
		return result;
	}

	/** The finest resolution that is available for the whole time range and has not too many values. */
	private MetricResolution resolution(long from, long to, long now) {
		return to - from <= MAX_MINUTES_RANGE && from >= now - _minuteRetention ? MetricResolution.MINUTE
			: MetricResolution.HOUR;
	}

	private void write(long resolution, long time, Collection<MetricSample> samples, boolean append)
			throws SQLException {
		if (samples.isEmpty()) {
			return;
		}
		inTransaction(connection -> {
			Map<MetricKey, MetricSample> existing = new HashMap<>();
			try (ResultSet result = _selectPeriods.executeQuery(connection, _node, resolution, time,
				time + 1)) {
				while (result.next()) {
					MetricSample sample = readSample(result, 1);
					existing.put(sample.key(), sample);
				}
			}

			try (Batch inserts = _insert.createBatch(connection); Batch updates = _update.createBatch(connection)) {
				int insertCount = 0;
				int updateCount = 0;
				for (MetricSample sample : samples) {
					MetricSample former = existing.get(sample.key());
					if (former == null) {
						addRow(inserts, resolution, time, sample);
						insertCount++;
					} else {
						addRow(updates, resolution, time, append ? former.append(sample) : sample);
						updateCount++;
					}
				}
				if (insertCount > 0) {
					inserts.executeBatch();
				}
				if (updateCount > 0) {
					updates.executeBatch();
				}
			}
			return null;
		});
	}

	private void addRow(Batch batch, long resolution, long time, MetricSample sample)
			throws SQLException {
		batch.addBatch(_node, resolution, sample.key().encodeMetric(), sample.key().encodeTags(), time,
			sample.count(), sample.sum(), sample.min(), sample.max());
	}

	private List<Row> selectPeriods(MetricResolution resolution, long from, long to) throws SQLException {
		return read(connection -> {
			List<Row> rows = new ArrayList<>();
			try (ResultSet result =
				_selectPeriods.executeQuery(connection, _node, resolution.getMillis(), from, to)) {
				while (result.next()) {
					rows.add(new Row(_node, resolution, result.getLong(3), readSample(result, 1)));
				}
			}
			return rows;
		});
	}

	private List<Row> selectMetric(String metric, long rowType, MetricResolution resolution, long from, long to)
			throws SQLException {
		String name = MetricKey.create(metric, Map.of()).encodeMetric();
		return read(connection -> {
			List<Row> rows = new ArrayList<>();
			try (ResultSet result = _selectMetric.executeQuery(connection, name, rowType, from, to)) {
				while (result.next()) {
					rows.add(new Row(result.getString(1), resolution, result.getLong(4), readSample(result, 2)));
				}
			}
			return rows;
		});
	}

	/**
	 * Reads the columns {@link #METRIC}, {@link #TAGS}, {@link #START_TIME}, {@link #SAMPLE_COUNT},
	 * {@link #VALUE_SUM}, {@link #VALUE_MIN} and {@link #VALUE_MAX}, beginning at the given index.
	 */
	private static MetricSample readSample(ResultSet result, int index) throws SQLException {
		return new MetricSample(
			MetricKey.decode(result.getString(index), result.getString(index + 1)),
			result.getLong(index + 3),
			result.getDouble(index + 4),
			readDouble(result, index + 5),
			readDouble(result, index + 6));
	}

	private static Double readDouble(ResultSet result, int index) throws SQLException {
		double value = result.getDouble(index);
		return result.wasNull() ? null : Double.valueOf(value);
	}

	private Long selectTime(CompiledStatement select, Object... arguments) throws SQLException {
		return read(connection -> {
			try (ResultSet result = select.executeQuery(connection, arguments)) {
				if (!result.next()) {
					return null;
				}
				long time = result.getLong(1);
				return result.wasNull() ? null : Long.valueOf(time);
			}
		});
	}

	private <T> T read(DBOperation<T> operation) throws SQLException {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			return operation.run(connection);
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Runs the given changes in a transaction of their own.
	 *
	 * <p>
	 * Nodes deleting the same expired rows at the same time can fail because of each other. Another attempt
	 * succeeds.
	 * </p>
	 */
	private void inTransaction(DBOperation<?> operation) throws SQLException {
		int attempts = _pool.getSQLDialect().retryCount();
		while (true) {
			PooledConnection connection = _pool.borrowWriteConnection();
			try {
				operation.run(connection);
				connection.commit();
				return;
			} catch (SQLException ex) {
				if (--attempts <= 0) {
					throw ex;
				}
				Logger.debug("Writing metrics failed, trying again.", ex, MetricHistory.class);
			} finally {
				_pool.releaseWriteConnection(connection);
			}
		}
	}

	private interface DBOperation<T> {

		T run(PooledConnection connection) throws SQLException;

	}

	/** A row of the table. */
	private record Row(String node, MetricResolution resolution, long time, MetricSample sample) {
		// Pure data.
	}

	/** Identifies a {@link MetricTimeline}. */
	private record Series(String node, MetricKey key) {
		// Pure data.
	}

}
