/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeSet;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.db.sql.Batch;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLColumnDefinition;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLQuery.Parameter;
import com.top_logic.basic.db.sql.SQLSelect;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager.FlexDataValue;
import com.top_logic.knowledge.service.db2.ItemQuery.DirectItemResult;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.db2.RevisionXref;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.model.migration.Util;
import com.top_logic.util.TLContext;

/**
 * Move of dynamic attribute values to columns of the table storing the objects.
 *
 * <p>
 * Each row of the table gets the value that was valid in the revisions of the row. If a value
 * starts or ends within the revisions of a row, the row is split, so that each revision reads the
 * same value as before. The objects are processed in chunks: only the values of a limited number of
 * objects are held in memory.
 * </p>
 *
 * <p>
 * The move can be repeated after an interruption, since a value is deleted from its source in the
 * same transaction in which it is written to the column.
 * </p>
 */
public class FlexToColumnMove {

	/**
	 * Number of objects processed at once.
	 */
	private static final int CHUNK_SIZE = 500;

	/**
	 * Maximal number of statements in a batch.
	 */
	private static final int BATCH_SIZE = 100;

	/**
	 * Access to the values of the source table.
	 */
	public interface ValueReader {

		/**
		 * The columns of the source table that contain the value.
		 */
		List<String> getColumns();

		/**
		 * Reads the value of the current row.
		 *
		 * @param result
		 *        The current row.
		 * @param index
		 *        The index of the first of the {@link #getColumns()} in the given result.
		 * @param source
		 *        The row the value belongs to, without {@link SourceValue#getValue() value}.
		 */
		Object read(ResultSet result, int index, SourceValue source) throws SQLException;

	}

	/**
	 * The columns that store the values of an attribute.
	 */
	public interface Target {

		/**
		 * The columns to write to.
		 */
		DBAttribute[] getColumns();

		/**
		 * The values of the {@link #getColumns()} for the given attribute value.
		 */
		Object[] getColumnValues(Object value) throws SQLException, IOException;

	}

	/**
	 * Decision about the values to move.
	 */
	public interface Assignment {

		/**
		 * The target of the values of an attribute.
		 *
		 * @param type
		 *        The identifier of the type of the object.
		 * @param attribute
		 *        The name of the attribute in the source table.
		 * @return <code>null</code>, if the values are not moved.
		 */
		Target getTarget(TLID type, String attribute);

	}

	/**
	 * Consumer of the values to move.
	 */
	public interface Visitor {

		/**
		 * Called for each value that is moved.
		 */
		void visit(SourceValue value, TLID type, Target target);

	}

	/**
	 * A row of the source table.
	 */
	public static final class SourceValue {

		private final long _branch;

		private final TLID _id;

		private final String _attribute;

		private final long _revMin;

		private final long _revMax;

		private Object _value;

		SourceValue(long branch, TLID id, String attribute, long revMin, long revMax) {
			_branch = branch;
			_id = id;
			_attribute = attribute;
			_revMin = revMin;
			_revMax = revMax;
		}

		/** The branch of the object. */
		public long getBranch() {
			return _branch;
		}

		/** The identifier of the object. */
		public TLID getId() {
			return _id;
		}

		/** The name of the attribute. */
		public String getAttribute() {
			return _attribute;
		}

		/** The first revision with the value. */
		public long getRevMin() {
			return _revMin;
		}

		/** The last revision with the value. */
		public long getRevMax() {
			return _revMax;
		}

		/** The value. */
		public Object getValue() {
			return _value;
		}

	}

	/**
	 * A row of the table storing the objects.
	 */
	private static final class Row {

		final TLID _type;

		final long _revMin;

		final long _revMax;

		Row(TLID type, long revMin, long revMax) {
			_type = type;
			_revMin = revMin;
			_revMax = revMax;
		}

		boolean overlaps(SourceValue value) {
			return value.getRevMin() <= _revMax && value.getRevMax() >= _revMin;
		}

	}

	/**
	 * The statements writing the values of a {@link Target}.
	 */
	private static final class Update implements AutoCloseable {

		private final Batch _batch;

		private int _size;

		private long _rows;

		Update(Batch batch) {
			_batch = batch;
		}

		void add(Object... arguments) throws SQLException {
			_batch.addBatch(arguments);
			_size++;
			_rows++;
		}

		void flush() throws SQLException {
			if (_size > 0) {
				_batch.executeBatch();
				_size = 0;
			}
		}

		boolean isFull(int maxSize) {
			return _size >= maxSize;
		}

		@Override
		public void close() throws SQLException {
			_batch.close();
		}

	}

	private final Log _log;

	private final PooledConnection _connection;

	private final DBHelper _sqlDialect;

	private final Util _sqlUtil;

	private final boolean _hasBranch;

	private final MOStructure _table;

	private final String _tableName;

	private final String _typeColumn;

	private final String _sourceTable;

	private final ValueReader _reader;

	private final Set<String> _attributes;

	private final Assignment _assignment;

	private Collection<TLID> _types;

	private boolean _keepSource;

	private final NavigableSet<Long> _newRevisions = new TreeSet<>();

	private long _movedValues;

	private long _splitRows;

	private long _unreadableValues;

	private long _updatedRows;

	/**
	 * Creates a {@link FlexToColumnMove}.
	 *
	 * @param table
	 *        The table storing the objects.
	 * @param sourceTable
	 *        The database name of the table storing the attribute values.
	 * @param reader
	 *        Reads the values of the source table.
	 * @param attributes
	 *        The names of the attributes to move.
	 * @param assignment
	 *        The target of each attribute.
	 */
	public FlexToColumnMove(MigrationContext context, Log log, PooledConnection connection, MOStructure table,
			String sourceTable, ValueReader reader, Set<String> attributes, Assignment assignment)
			throws SQLException {
		_log = log;
		_connection = connection;
		_sqlDialect = connection.getSQLDialect();
		_sqlUtil = context.getSQLUtils();
		_hasBranch = context.hasBranchSupport();
		_table = table;
		_tableName = table.getDBMapping().getDBName();
		_typeColumn =
			((MOReference) table.getAttribute(PersistentObject.TYPE_REF)).getColumn(ReferencePart.name).getDBName();
		_sourceTable = sourceTable;
		_reader = reader;
		_attributes = attributes;
		_assignment = assignment;
	}

	/**
	 * Only processes the objects with the given types.
	 */
	public void setTypes(Collection<TLID> types) {
		_types = types;
	}

	/**
	 * Keeps the values in the source table.
	 */
	public void setKeepSource(boolean keepSource) {
		_keepSource = keepSource;
	}

	/**
	 * Reports all values to move, without changing the database.
	 */
	public void visit(Visitor visitor) throws SQLException {
		forEachChunk((branch, ids) -> {
			Map<TLID, List<Row>> rows = readRows(branch, ids);
			for (Entry<TLID, List<SourceValue>> entry : readValues(branch, ids).entrySet()) {
				List<Row> objectRows = rows.getOrDefault(entry.getKey(), Collections.emptyList());
				for (SourceValue value : entry.getValue()) {
					TLID type = type(objectRows);
					Target target = _assignment.getTarget(type, value.getAttribute());
					if (target != null && objectRows.stream().anyMatch(row -> row.overlaps(value))) {
						visitor.visit(value, type, target);
					}
				}
			}
		});
	}

	/**
	 * Moves the values.
	 */
	public void move() throws SQLException, IOException {
		long start = System.nanoTime();
		Map<Target, Update> updates = new HashMap<>();
		try (Update delete = new Update(deleteStatement().createBatch(_connection))) {
			forEachChunk((branch, ids) -> {
				moveChunk(updates, delete, branch, ids);
				writeNewRevisions(branch);
			});
			for (Update update : updates.values()) {
				_updatedRows += update._rows;
			}
		} finally {
			for (Update update : updates.values()) {
				update.close();
			}
		}
		_log.info("Moved " + _movedValues + " values of the attributes " + new TreeSet<>(_attributes) + " from table '"
			+ _sourceTable + "' to columns of the table '" + _tableName + "': " + _updatedRows + " updates, "
			+ _splitRows + " rows split (" + (System.nanoTime() - start) / 1000000 + " ms).");
		if (_unreadableValues > 0) {
			_log.info(_unreadableValues + " values of the attributes " + new TreeSet<>(_attributes) + " in table '"
				+ _sourceTable + "' were completely or partially not moved, since they belong to revisions, in which the"
				+ " object does not exist in the table '" + _tableName + "'.", Log.WARN);
		}
	}

	private void moveChunk(Map<Target, Update> updates, Update delete, long branch, List<TLID> ids)
			throws SQLException, IOException {
		Map<TLID, List<Row>> rows = readRows(branch, ids);
		for (Entry<TLID, List<SourceValue>> entry : readValues(branch, ids).entrySet()) {
			TLID id = entry.getKey();
			List<Row> objectRows = rows.getOrDefault(id, Collections.emptyList());
			TLID type = type(objectRows);

			Map<SourceValue, Target> values = new LinkedHashMap<>();
			for (SourceValue value : entry.getValue()) {
				Target target = _assignment.getTarget(type, value.getAttribute());
				if (target != null) {
					values.put(value, target);
				}
			}
			if (values.isEmpty()) {
				continue;
			}

			List<Row> pieces = isVersioned() ? split(branch, id, objectRows, values.keySet()) : objectRows;
			for (Entry<SourceValue, Target> valueEntry : values.entrySet()) {
				SourceValue value = valueEntry.getKey();
				Target target = valueEntry.getValue();
				// Without a value, the column stays empty.
				Object[] columnValues =
					value.getValue() == null ? null : target.getColumnValues(value.getValue());
				long covered = 0;
				for (Row piece : pieces) {
					if (!isValid(value, piece)) {
						continue;
					}
					covered += piece._revMax - piece._revMin;
					covered++;
					if (columnValues == null) {
						continue;
					}
					Update update = updateOf(updates, target);
					Object[] arguments = new Object[3 + columnValues.length];
					arguments[0] = Long.valueOf(branch);
					arguments[1] = id;
					arguments[2] = Long.valueOf(piece._revMin);
					System.arraycopy(columnValues, 0, arguments, 3, columnValues.length);
					update.add(arguments);
					if (update.isFull(maxBatchSize(arguments.length))) {
						update.flush();
					}
				}
				if (isVersioned() && covered != value.getRevMax() - value.getRevMin() + 1) {
					_unreadableValues++;
				}
				_movedValues++;
				if (!_keepSource) {
					delete.add(Long.valueOf(branch), id, value.getAttribute(), Long.valueOf(value.getRevMax()));
					if (delete.isFull(maxBatchSize(4))) {
						// The content of a value may be read when its update is executed.
						flushAll(updates.values());
						delete.flush();
					}
				}
			}
		}
		flushAll(updates.values());
		delete.flush();
	}

	private static void flushAll(Collection<Update> updates) throws SQLException {
		for (Update update : updates) {
			update.flush();
		}
	}

	private int maxBatchSize(int parameters) {
		return Math.min(BATCH_SIZE, _sqlDialect.getMaxBatchSize(parameters));
	}

	/**
	 * Whether the given row stores the given value.
	 */
	private boolean isValid(SourceValue value, Row row) {
		return isVersioned() ? row.overlaps(value) : value.getRevMax() >= row._revMax;
	}

	/**
	 * Whether the table has a row for each version of an object.
	 */
	private boolean isVersioned() {
		return !(_table instanceof MOClass type) || type.isVersioned();
	}

	private static TLID type(List<Row> rows) {
		return rows.isEmpty() ? null : rows.get(rows.size() - 1)._type;
	}

	/**
	 * Splits the rows of an object at the revisions, in which a value starts or ends.
	 *
	 * @return The rows after the split.
	 */
	private List<Row> split(long branch, TLID id, List<Row> rows, Collection<SourceValue> values)
			throws SQLException {
		List<Row> result = new ArrayList<>(rows.size());
		for (Row row : rows) {
			NavigableSet<Long> starts = new TreeSet<>();
			for (SourceValue value : values) {
				if (!row.overlaps(value)) {
					continue;
				}
				if (value.getRevMin() > row._revMin) {
					starts.add(Long.valueOf(value.getRevMin()));
				}
				if (value.getRevMax() < row._revMax) {
					starts.add(Long.valueOf(value.getRevMax() + 1));
				}
			}

			long revMin = row._revMin;
			for (Long start : starts) {
				Row piece = new Row(row._type, revMin, start.longValue() - 1);
				copyRow(branch, id, row, piece);
				result.add(piece);
				revMin = start.longValue();
				_newRevisions.add(start);
				_splitRows++;
			}
			if (starts.isEmpty()) {
				result.add(row);
			} else {
				Row last = new Row(row._type, revMin, row._revMax);
				query(update(table(_tableName), rowCondition(branch, id, row),
					columnNames(BasicTypes.REV_MIN_DB_NAME), expressions(literalLong(revMin))))
						.toSql(_sqlDialect).executeUpdate(_connection);
				result.add(last);
			}
		}
		return result;
	}

	/**
	 * Inserts a copy of the given row for a part of its revisions.
	 */
	private void copyRow(long branch, TLID id, Row row, Row copy) throws SQLException {
		List<String> columns = new ArrayList<>();
		List<SQLColumnDefinition> values = new ArrayList<>();
		for (DBAttribute column : _table.getDBMapping().getDBAttributes()) {
			String name = column.getDBName();
			columns.add(name);
			if (name.equals(BasicTypes.REV_MIN_DB_NAME)) {
				values.add(columnDef(literalLong(copy._revMin), name));
			} else if (name.equals(BasicTypes.REV_MAX_DB_NAME)) {
				values.add(columnDef(literalLong(copy._revMax), name));
			} else {
				values.add(columnDef(name));
			}
		}
		query(insert(table(_tableName), columns, select(values, table(_tableName), rowCondition(branch, id, row))))
			.toSql(_sqlDialect).executeUpdate(_connection);
	}

	private SQLExpression rowCondition(long branch, TLID id, Row row) {
		SQLExpression condition = and(
			eqSQL(column(BasicTypes.IDENTIFIER_DB_NAME), literalID(id)),
			eqSQL(column(BasicTypes.REV_MAX_DB_NAME), literalLong(row._revMax)));
		return _hasBranch ? and(eqSQL(column(BasicTypes.BRANCH_DB_NAME), literalLong(branch)), condition)
			: condition;
	}

	private void writeNewRevisions(long branch) throws SQLException {
		if (_newRevisions.isEmpty()) {
			return;
		}
		RevisionXref.addEntries(_connection, branch, Map.of(_table.getName(), _newRevisions));
		_newRevisions.clear();
	}

	private Update updateOf(Map<Target, Update> updates, Target target) throws SQLException {
		Update result = updates.get(target);
		if (result == null) {
			List<Parameter> parameters = new ArrayList<>();
			parameters.add(_sqlUtil.branchParamDef());
			parameters.add(parameterDef(DBType.ID, "id"));
			parameters.add(parameterDef(DBType.LONG, "revMin"));
			List<String> columns = new ArrayList<>();
			List<SQLExpression> values = new ArrayList<>();
			for (DBAttribute column : target.getColumns()) {
				String parameterName = "value" + columns.size();
				parameters.add(parameterDef(column.getSQLType(), parameterName));
				columns.add(column.getDBName());
				values.add(parameter(column.getSQLType(), parameterName));
			}
			result = new Update(query(parameters,
				update(table(_tableName),
					and(
						_sqlUtil.eqBranch(),
						eqSQL(column(BasicTypes.IDENTIFIER_DB_NAME), parameter(DBType.ID, "id")),
						eqSQL(column(BasicTypes.REV_MIN_DB_NAME), parameter(DBType.LONG, "revMin"))),
					columns, values)).toSql(_sqlDialect).createBatch(_connection));
			updates.put(target, result);
		}
		return result;
	}

	private CompiledStatement deleteStatement() {
		return query(
			parameters(
				_sqlUtil.branchParamDef(),
				parameterDef(DBType.ID, "id"),
				parameterDef(DBType.STRING, "attribute"),
				parameterDef(DBType.LONG, "revMax")),
			delete(table(_sourceTable),
				and(
					_sqlUtil.eqBranch(),
					eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME), literalString(_table.getName())),
					eqSQL(column(AbstractFlexDataManager.IDENTIFIER_DBNAME), parameter(DBType.ID, "id")),
					eqSQL(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), parameter(DBType.STRING, "attribute")),
					eqSQL(column(BasicTypes.REV_MAX_DB_NAME), parameter(DBType.LONG, "revMax")))))
						.toSql(_sqlDialect);
	}

	/**
	 * Processing of a number of objects.
	 */
	private interface ChunkProcessor<E extends Exception> {
		void process(long branch, List<TLID> ids) throws SQLException, E;
	}

	private <E extends Exception> void forEachChunk(ChunkProcessor<E> processor) throws SQLException, E {
		if (_types != null && _types.isEmpty()) {
			return;
		}
		int chunkSize = Math.min(CHUNK_SIZE, _sqlDialect.getMaxSetSize());
		CompiledStatement firstIds = idStatement(chunkSize, false);
		CompiledStatement nextIds = idStatement(chunkSize, true);
		for (Long branch : branches()) {
			List<TLID> ids = readIds(firstIds, branch);
			while (!ids.isEmpty()) {
				processor.process(branch.longValue(), ids);
				if (ids.size() < chunkSize) {
					break;
				}
				ids = readIds(nextIds, branch, ids.get(ids.size() - 1));
			}
		}
	}

	private List<Long> branches() throws SQLException {
		if (!_hasBranch) {
			return Collections.singletonList(Long.valueOf(TLContext.TRUNK_ID));
		}
		List<Long> result = new ArrayList<>();
		try (ResultSet branches = query(
			selectDistinct(columns(columnDef(BasicTypes.BRANCH_DB_NAME)), table(_tableName)))
				.toSql(_sqlDialect).executeQuery(_connection)) {
			while (branches.next()) {
				result.add(Long.valueOf(branches.getLong(1)));
			}
		}
		return result;
	}

	/**
	 * Selects the next objects in the order of their identifiers.
	 */
	private CompiledStatement idStatement(int chunkSize, boolean withStart) {
		List<Parameter> parameters = new ArrayList<>();
		parameters.add(_sqlUtil.branchParamDef());
		SQLExpression condition = _sqlUtil.eqBranch();
		if (withStart) {
			parameters.add(parameterDef(DBType.ID, "last"));
			condition =
				and(condition, gt(column(BasicTypes.IDENTIFIER_DB_NAME), parameter(DBType.ID, "last")));
		}
		if (_types != null) {
			condition = and(condition, inSet(column(_typeColumn), setLiteral(_types, DBType.ID)));
		}
		SQLSelect select = selectDistinct(
			columns(columnDef(BasicTypes.IDENTIFIER_DB_NAME)),
			table(_tableName),
			condition,
			orders(order(column(BasicTypes.IDENTIFIER_DB_NAME))));
		select.setLimit(limit(literalInteger(0), literalInteger(chunkSize)));
		return query(parameters, select).toSql(_sqlDialect);
	}

	private List<TLID> readIds(CompiledStatement statement, Object... arguments) throws SQLException {
		List<TLID> result = new ArrayList<>();
		try (ResultSet ids = statement.executeQuery(_connection, arguments)) {
			while (ids.next()) {
				result.add(IdentifierUtil.getId(ids, 1));
			}
		}
		return result;
	}

	/**
	 * The rows of the given objects in the order of their revisions.
	 */
	private Map<TLID, List<Row>> readRows(long branch, List<TLID> ids) throws SQLException {
		CompiledStatement statement = query(
			parameters(_sqlUtil.branchParamDef()),
			select(
				columns(
					columnDef(BasicTypes.IDENTIFIER_DB_NAME),
					columnDef(_typeColumn),
					columnDef(BasicTypes.REV_MIN_DB_NAME),
					columnDef(BasicTypes.REV_MAX_DB_NAME)),
				table(_tableName),
				and(_sqlUtil.eqBranch(), inSet(column(BasicTypes.IDENTIFIER_DB_NAME), ids, DBType.ID)),
				orders(order(column(BasicTypes.IDENTIFIER_DB_NAME)), order(column(BasicTypes.REV_MIN_DB_NAME)))))
					.toSql(_sqlDialect);
		Map<TLID, List<Row>> result = new HashMap<>();
		try (ResultSet rows = statement.executeQuery(_connection, Long.valueOf(branch))) {
			while (rows.next()) {
				result.computeIfAbsent(IdentifierUtil.getId(rows, 1), key -> new ArrayList<>())
					.add(new Row(IdentifierUtil.getId(rows, 2), rows.getLong(3), rows.getLong(4)));
			}
		}
		return result;
	}

	/**
	 * The attribute values of the given objects.
	 */
	private Map<TLID, List<SourceValue>> readValues(long branch, List<TLID> ids) throws SQLException {
		List<SQLColumnDefinition> columns = new ArrayList<>(columns(
			columnDef(AbstractFlexDataManager.IDENTIFIER_DBNAME),
			columnDef(AbstractFlexDataManager.ATTRIBUTE_DBNAME),
			columnDef(BasicTypes.REV_MIN_DB_NAME),
			columnDef(BasicTypes.REV_MAX_DB_NAME)));
		int valueIndex = columns.size() + 1;
		for (String column : _reader.getColumns()) {
			columns.add(columnDef(column));
		}
		CompiledStatement statement = query(
			parameters(_sqlUtil.branchParamDef()),
			select(columns, table(_sourceTable),
				and(
					_sqlUtil.eqBranch(),
					eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME), literalString(_table.getName())),
					inSet(column(AbstractFlexDataManager.IDENTIFIER_DBNAME), ids, DBType.ID),
					inSet(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), _attributes, DBType.STRING))))
						.toSql(_sqlDialect);
		Map<TLID, List<SourceValue>> result = new LinkedHashMap<>();
		try (ResultSet rows = statement.executeQuery(_connection, Long.valueOf(branch))) {
			while (rows.next()) {
				SourceValue value = new SourceValue(branch, IdentifierUtil.getId(rows, 1), rows.getString(2),
					rows.getLong(3), rows.getLong(4));
				value._value = _reader.read(rows, valueIndex, value);
				result.computeIfAbsent(value.getId(), key -> new ArrayList<>()).add(value);
			}
		}
		return result;
	}

	/**
	 * {@link ValueReader} for the table {@link AbstractFlexDataManager#FLEX_DATA}.
	 */
	public static ValueReader flexDataReader(DBHelper sqlDialect) {
		List<String> columns = List.of(
			AbstractFlexDataManager.DATA_TYPE_DBNAME,
			AbstractFlexDataManager.LONG_DATA_DBNAME,
			AbstractFlexDataManager.DOUBLE_DATA_DBNAME,
			AbstractFlexDataManager.VARCHAR_DATA_DBNAME,
			AbstractFlexDataManager.CLOB_DATA_DBNAME);
		return new ValueReader() {
			@Override
			public List<String> getColumns() {
				return columns;
			}

			@Override
			public Object read(ResultSet result, int index, SourceValue source) throws SQLException {
				return AbstractFlexDataManager.fetchValue(new FlexDataValue() {
					@Override
					public byte getDataType() throws SQLException {
						return result.getByte(index);
					}

					@Override
					public long getLongData() throws SQLException {
						return result.getLong(index + 1);
					}

					@Override
					public double getDoubleData() throws SQLException {
						return result.getDouble(index + 2);
					}

					@Override
					public String getVarcharData() throws SQLException {
						return result.getString(index + 3);
					}

					@Override
					public String getClobData() throws SQLException {
						return DirectItemResult.getClobStringValue(sqlDialect, result, index + 4);
					}
				});
			}
		};
	}

}
