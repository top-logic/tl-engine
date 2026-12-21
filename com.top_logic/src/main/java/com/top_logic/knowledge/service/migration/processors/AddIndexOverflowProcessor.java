/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.OracleHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;

/**
 * {@link MigrationProcessor} giving every index-organized table of an Oracle database an overflow
 * segment.
 *
 * <p>
 * A table stored along its primary key is created on Oracle as index-organized table with an
 * overflow segment (see {@link OracleHelper}). Tables created before lack this segment. Such a
 * table works as long as its declared row length stays below the size limit of an index entry, but
 * adding columns that exceed the limit fails (ORA-01429). This processor adds the missing overflow
 * segment to all index-organized tables of the schema, so that existing tables have the same
 * layout as newly created ones and later schema changes apply to both alike.
 * </p>
 *
 * <p>
 * Adding the overflow segment does not move any data: rows that fit stay completely in the index.
 * On other databases, the processor does nothing.
 * </p>
 */
public class AddIndexOverflowProcessor extends AbstractConfiguredInstance<AddIndexOverflowProcessor.Config<?>>
		implements MigrationProcessor {

	/**
	 * Configuration options of {@link AddIndexOverflowProcessor}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config<I extends AddIndexOverflowProcessor> extends PolymorphicConfiguration<I> {

		/**
		 * Tag name of {@link Config} in a migration script.
		 */
		String TAG_NAME = "add-index-overflow";

	}

	/**
	 * Oracle query for the index-organized tables of the current schema without overflow segment.
	 */
	private static final String TABLES_WITHOUT_OVERFLOW = "SELECT t.TABLE_NAME FROM USER_TABLES t"
		+ " WHERE t.IOT_TYPE = 'IOT'"
		+ " AND NOT EXISTS (SELECT 1 FROM USER_TABLES o"
		+ " WHERE o.IOT_TYPE = 'IOT_OVERFLOW' AND o.IOT_NAME = t.TABLE_NAME)"
		+ " ORDER BY t.TABLE_NAME";

	/**
	 * Creates a {@link AddIndexOverflowProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AddIndexOverflowProcessor(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		DBHelper sqlDialect;
		try {
			sqlDialect = connection.getSQLDialect();
		} catch (SQLException ex) {
			log.error("Failed to access the SQL dialect: " + ex.getMessage(), ex);
			return;
		}
		if (!(sqlDialect instanceof OracleHelper)) {
			log.info("Dialect '" + sqlDialect.getClass().getSimpleName()
				+ "' has no index-organized tables; no overflow segment to add.");
			return;
		}

		List<String> tables;
		try {
			tables = tablesWithoutOverflow(connection);
		} catch (SQLException ex) {
			log.error("Failed to determine the index-organized tables without overflow segment: "
				+ ex.getMessage(), ex);
			return;
		}
		if (tables.isEmpty()) {
			log.info("All index-organized tables have an overflow segment.");
			return;
		}

		for (String table : tables) {
			// The name is the exact name of the data dictionary; quoting keeps its case.
			String sql = "ALTER TABLE \"" + table + "\" ADD OVERFLOW";
			try (Statement statement = connection.createStatement()) {
				statement.execute(sql);
			} catch (SQLException ex) {
				log.error("Failed to add an overflow segment to table '" + table + "': " + ex.getMessage(), ex);
				return;
			}
			log.info("Added an overflow segment to table '" + table + "'.");
		}
	}

	/**
	 * The names of the index-organized tables of the current schema without overflow segment.
	 *
	 * <p>
	 * Must only be called for an Oracle database.
	 * </p>
	 */
	public static List<String> tablesWithoutOverflow(PooledConnection connection) throws SQLException {
		List<String> result = new ArrayList<>();
		try (Statement statement = connection.createStatement();
				ResultSet tables = statement.executeQuery(TABLES_WITHOUT_OVERFLOW)) {
			while (tables.next()) {
				result.add(tables.getString(1));
			}
		}
		return result;
	}

}
