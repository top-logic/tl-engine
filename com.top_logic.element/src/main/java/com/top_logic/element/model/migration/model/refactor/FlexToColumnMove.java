/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLColumnDefinition;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager.FlexDataValue;
import com.top_logic.knowledge.service.db2.ItemQuery.DirectItemResult;
import com.top_logic.knowledge.service.migration.MigrationContext;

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
public class FlexToColumnMove extends ValuesToColumnsMove {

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

	private final String _sourceTable;

	private final ValueReader _reader;

	private final Set<String> _attributes;

	private final Assignment _assignment;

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
		super(context, log, connection, table);
		_sourceTable = sourceTable;
		_reader = reader;
		_attributes = attributes;
		_assignment = assignment;
	}

	@Override
	protected Target getTarget(TLID type, SourceValue value) {
		return _assignment.getTarget(type, value.getAttribute());
	}

	@Override
	protected String getSourceDescription() {
		return "values of the attributes " + new TreeSet<>(_attributes) + " in the table '" + _sourceTable + "'";
	}

	@Override
	protected Object[] deleteArguments(SourceValue value) {
		return new Object[] { Long.valueOf(value.getBranch()), value.getId(), value.getAttribute(),
			Long.valueOf(value.getRevMax()) };
	}

	@Override
	protected CompiledStatement deleteStatement() throws SQLException {
		return query(
			parameters(
				sqlUtil().branchParamDef(),
				parameterDef(DBType.ID, "id"),
				parameterDef(DBType.STRING, "attribute"),
				parameterDef(DBType.LONG, "revMax")),
			delete(table(_sourceTable),
				and(
					sqlUtil().eqBranch(),
					eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME), literalString(objectTable().getName())),
					eqSQL(column(AbstractFlexDataManager.IDENTIFIER_DBNAME), parameter(DBType.ID, "id")),
					eqSQL(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), parameter(DBType.STRING, "attribute")),
					eqSQL(column(BasicTypes.REV_MAX_DB_NAME), parameter(DBType.LONG, "revMax")))))
						.toSql(connection().getSQLDialect());
	}

	@Override
	protected Map<TLID, List<SourceValue>> readValues(long branch, List<TLID> ids) throws SQLException {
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
			parameters(sqlUtil().branchParamDef()),
			select(columns, table(_sourceTable),
				and(
					sqlUtil().eqBranch(),
					eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME), literalString(objectTable().getName())),
					inSet(column(AbstractFlexDataManager.IDENTIFIER_DBNAME), ids, DBType.ID),
					inSet(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), _attributes, DBType.STRING))))
						.toSql(connection().getSQLDialect());
		Map<TLID, List<SourceValue>> result = new LinkedHashMap<>();
		try (ResultSet rows = statement.executeQuery(connection(), Long.valueOf(branch))) {
			while (rows.next()) {
				TLID id = IdentifierUtil.getId(rows, 1);
				String attribute = rows.getString(2);
				long revMin = rows.getLong(3);
				long revMax = rows.getLong(4);
				SourceValue value = new SourceValue(branch, id, attribute, revMin, revMax);
				value.setValue(_reader.read(rows, valueIndex, value));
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
