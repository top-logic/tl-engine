/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import javax.xml.xpath.XPathExpressionException;

import org.w3c.dom.Element;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.migration.DeleteTableProcessor;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.StoredSchemaTypes;

/**
 * {@link MigrationProcessor} that fails the migration when a table still holds live rows.
 *
 * <p>
 * Guards a following {@link DeleteTableProcessor}: dropping a table that still has rows destroys
 * those rows without a trace. Placing this processor in front turns that into a refused startup
 * with an actionable message, so the data is still there to be rescued.
 * </p>
 *
 * <p>
 * A non-empty table is reported as a {@link TableNotEmpty} error rather than as a logged error.
 * That is deliberate, see {@link TableNotEmpty}.
 * </p>
 *
 * <p>
 * Only the current rows are counted. A versioned {@code KnowledgeBase} keeps the historic versions
 * of already deleted objects in the same table, and those must not block the drop.
 * </p>
 *
 * <p>
 * A table that the database does not know at all is reported and accepted: an application that
 * never deployed the module owning the table has nothing to lose.
 * </p>
 *
 * <p>
 * The processor reads the definition of the table from the stored schema as DOM (see
 * {@link StoredSchemaTypes}), not as typed configuration. It typically runs as pre-processor in
 * front of a {@link DeleteTableProcessor}, at a time when pre-processors of other migrations may
 * not yet have adjusted the stored schema to the current code, e.g. removed a type whose
 * implementation class no longer exists.
 * </p>
 */
public class RequireEmptyTableProcessor
		extends AbstractConfiguredInstance<RequireEmptyTableProcessor.Config>
		implements MigrationProcessor {

	/**
	 * Configuration options of {@link RequireEmptyTableProcessor}.
	 */
	@TagName("require-empty-table")
	public interface Config extends PolymorphicConfiguration<RequireEmptyTableProcessor> {

		/** @see #getTable() */
		String TABLE = "table";

		/** @see #getHint() */
		String HINT = "hint";

		/**
		 * Name of the table type that must no longer contain rows.
		 *
		 * @see MetaObject#getName()
		 */
		@Mandatory
		@Name(TABLE)
		String getTable();

		/**
		 * Explains how to get the table emptied, appended to the error message.
		 */
		@Name(HINT)
		String getHint();
	}

	/**
	 * Creates a {@link RequireEmptyTableProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public RequireEmptyTableProcessor(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		String tableName = getConfig().getTable();
		List<Element> types;
		try {
			types = StoredSchemaTypes.findTypes(StoredSchemaTypes.loadStoredSchema(connection), List.of(tableName));
		} catch (ConfigurationException | XPathExpressionException ex) {
			throw new TableNotEmpty("Unable to look up table '" + tableName + "' in the persistent schema, so it"
				+ " cannot be established that dropping it is safe: " + ex.getMessage(), ex);
		}
		if (types.isEmpty()) {
			log.info("Table '" + tableName
				+ "' does not exist in the persistent schema, there is nothing to check.", Log.WARN);
			return;
		}
		Element type = types.get(0);
		if (!StoredSchemaTypes.hasTable(type)) {
			log.info("Type '" + tableName + "' has no table, there is nothing to check.");
			return;
		}

		String dbName = StoredSchemaTypes.tableName(type);
		long rows;
		try {
			if (!DBSchemaUtils.exists(connection, dbName)) {
				log.info("Table '" + dbName + "' does not exist in the database, there is nothing to check.",
					Log.WARN);
				return;
			}
			DBHelper sqlDialect = connection.getSQLDialect();
			String sql = "SELECT COUNT(*) FROM " + sqlDialect.tableRef(dbName)
				+ " WHERE " + sqlDialect.columnRef(BasicTypes.REV_MAX_DB_NAME) + " = " + Revision.CURRENT_REV;
			try (Statement statement = connection.createStatement();
					ResultSet result = statement.executeQuery(sql)) {
				result.next();
				rows = result.getLong(1);
			}
		} catch (SQLException ex) {
			throw new TableNotEmpty("Unable to count the rows of table '" + dbName + "', so it cannot be"
				+ " established that dropping it is safe: " + ex.getMessage(), ex);
		}

		if (rows > 0) {
			throw new TableNotEmpty("Table '" + dbName + "' still contains " + rows
				+ " row(s) and must not be dropped, because dropping it would delete them. "
				+ getConfig().getHint());
		}
		log.info("Table '" + dbName + "' holds no current rows, it can safely be dropped.");
	}

	/**
	 * Reports that the guarded table is not empty and stops the migration.
	 *
	 * <p>
	 * An {@link Error} on purpose. {@code DataMigration.processProcessors} catches every
	 * {@link Exception} a processor throws, turns it into a logged error and runs the remaining
	 * processors of the phase anyway, and the phase is committed afterwards - the collected errors
	 * only abort the boot later on, when the damage is already written. A precondition that has to
	 * keep the processors behind it from running therefore has to leave that loop as an
	 * {@link Error}.
	 * </p>
	 */
	public static final class TableNotEmpty extends Error {

		/**
		 * Creates a {@link TableNotEmpty} error.
		 *
		 * @param message
		 *        What is in the way and how to resolve it.
		 */
		public TableNotEmpty(String message) {
			super(message);
		}

		/**
		 * Creates a {@link TableNotEmpty} error for a table that cannot be checked.
		 *
		 * @param message
		 *        What cannot be checked.
		 * @param cause
		 *        The problem that prevents the check.
		 */
		public TableNotEmpty(String message, Throwable cause) {
			super(message, cause);
		}
	}

}
