/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.sql.SQLPart;
import com.top_logic.basic.db.sql.SQLQuery;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.H2Helper;
import com.top_logic.basic.sql.MSSQLHelper;
import com.top_logic.basic.sql.MySQLHelper;
import com.top_logic.basic.sql.Oracle12Helper;
import com.top_logic.basic.sql.PostgreSQLHelper;
import com.top_logic.knowledge.search.RevisionQuery;
import com.top_logic.knowledge.service.db2.expr.transform.sql.SQLBuilder;

/**
 * Creates the SQL of a {@link RevisionQuery} in the dialect of a database without a connection to
 * this database.
 */
public class DialectSQL {

	/** The dialect of MSSQL, which does not accept a boolean value as condition. */
	public static DBHelper mssql() {
		return dialect(MSSQLHelper.Config.class, MSSQLHelper.class);
	}

	/** The dialect of Oracle, which does not accept a boolean value as condition. */
	public static DBHelper oracle() {
		return dialect(Oracle12Helper.Config.class, Oracle12Helper.class);
	}

	/** The dialects of the supported databases. */
	public static List<DBHelper> all() {
		return Arrays.asList(
			mssql(),
			oracle(),
			dialect(H2Helper.Config.class, H2Helper.class),
			dialect(MySQLHelper.Config.class, MySQLHelper.class),
			dialect(PostgreSQLHelper.Config.class, PostgreSQLHelper.class));
	}

	private static DBHelper dialect(Class<? extends DBHelper.Config> configType,
			Class<? extends DBHelper> dialectClass) {
		DBHelper.Config config = TypedConfiguration.newConfigItem(configType);
		config.setImplementationClass(dialectClass);
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * Creates the statements that are executed for the given query and checks them with
	 * {@link ConditionCheck}.
	 * 
	 * @param query
	 *        The query to translate. It is modified and cannot be used again.
	 * @param arguments
	 *        The values of the parameters declared in the query.
	 * @return The source code of the statements.
	 */
	public static List<String> createSQL(DBHelper dialect, DBKnowledgeBase kb, RevisionQuery<?> query,
			boolean fullLoad, Object... arguments) {
		List<String> result = new ArrayList<>();
		for (RevisionQuery<?> monomorphicQuery : kb.preprocessSearch(query).values()) {
			SQLPart sql =
				SQLBuilder.createRevisionSearchSQL(dialect, kb.moRepository, monomorphicQuery, fullLoad);
			Map<String, Integer> argumentIndexByName = monomorphicQuery.getArgumentIndexByName();
			String source = SQLQuery.toSql(dialect, sql, argumentIndexByName)
				.toString(allArguments(arguments, argumentIndexByName.size()));
			ConditionCheck.check(sql, source);
			result.add(source);
		}
		return result;
	}

	/** Adds values for the synthetic parameters, which identify a revision or a branch. */
	private static Object[] allArguments(Object[] arguments, int size) {
		Object[] result = Arrays.copyOf(arguments, size, Object[].class);
		Arrays.fill(result, arguments.length, size, Long.valueOf(1));
		return result;
	}

}
