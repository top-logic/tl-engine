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

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.migration.MigrationContext;

/**
 * Move of the values of a column to other columns of the same table.
 */
public class ColumnToColumnMove extends ValuesToColumnsMove {

	private final String _attribute;

	private final DBAttribute _source;

	private final Target _target;

	/**
	 * Creates a {@link ColumnToColumnMove}.
	 *
	 * @param table
	 *        The table storing the objects.
	 * @param attribute
	 *        The name of the attribute with a single column that contains the values.
	 * @param target
	 *        The columns to move the values to.
	 */
	public ColumnToColumnMove(MigrationContext context, Log log, PooledConnection connection, MOStructure table,
			String attribute, Target target) throws SQLException {
		super(context, log, connection, table);
		_attribute = attribute;
		_source = table.getAttributeOrNull(attribute).getDbMapping()[0];
		_target = target;
	}

	@Override
	protected Target getTarget(TLID type, SourceValue value) {
		return _target;
	}

	@Override
	protected Map<TLID, List<SourceValue>> readValues(long branch, List<TLID> ids) throws SQLException {
		DBHelper sqlDialect = connection().getSQLDialect();
		CompiledStatement statement = query(
			parameters(sqlUtil().branchParamDef()),
			select(
				columns(
					columnDef(BasicTypes.IDENTIFIER_DB_NAME),
					columnDef(BasicTypes.REV_MIN_DB_NAME),
					columnDef(BasicTypes.REV_MAX_DB_NAME),
					columnDef(_source.getDBName())),
				table(tableName()),
				and(
					sqlUtil().eqBranch(),
					inSet(column(BasicTypes.IDENTIFIER_DB_NAME), ids, DBType.ID),
					not(isNull(column(_source.getDBName())))),
				orders(order(column(BasicTypes.IDENTIFIER_DB_NAME)), order(column(BasicTypes.REV_MIN_DB_NAME)))))
					.toSql(sqlDialect);
		Map<TLID, List<SourceValue>> result = new LinkedHashMap<>();
		try (ResultSet rows = statement.executeQuery(connection(), Long.valueOf(branch))) {
			while (rows.next()) {
				TLID id = IdentifierUtil.getId(rows, 1);
				SourceValue value = new SourceValue(branch, id, _attribute, rows.getLong(2), rows.getLong(3));
				value.setValue(sqlDialect.mapToJava(rows, 4, _source.getSQLType()));
				result.computeIfAbsent(id, key -> new ArrayList<>()).add(value);
			}
		}
		return result;
	}

	@Override
	protected CompiledStatement deleteStatement() throws SQLException {
		return query(
			parameters(
				sqlUtil().branchParamDef(),
				parameterDef(DBType.ID, "id"),
				parameterDef(DBType.LONG, "revMax")),
			update(table(tableName()),
				and(
					sqlUtil().eqBranch(),
					eqSQL(column(BasicTypes.IDENTIFIER_DB_NAME), parameter(DBType.ID, "id")),
					eqSQL(column(BasicTypes.REV_MAX_DB_NAME), parameter(DBType.LONG, "revMax"))),
				List.of(_source.getDBName()),
				List.of(literalNull(_source.getSQLType())))).toSql(connection().getSQLDialect());
	}

	@Override
	protected Object[] deleteArguments(SourceValue value) {
		return new Object[] { Long.valueOf(value.getBranch()), value.getId(), Long.valueOf(value.getRevMax()) };
	}

	@Override
	protected String getSourceDescription() {
		return "values of the column '" + _source.getDBName() + "'";
	}

	private String tableName() {
		return objectTable().getDBMapping().getDBName();
	}

}
