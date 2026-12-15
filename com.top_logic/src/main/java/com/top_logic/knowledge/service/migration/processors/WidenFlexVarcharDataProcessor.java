/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.SQLException;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;

/**
 * {@link MigrationProcessor} giving the regular text column of a table of dynamic attribute values
 * its declared size, and moving the texts that fit from the column for long texts into it.
 *
 * <p>
 * A text of up to {@value AbstractFlexDataManager#VARCHAR_DATA_ATTR_LEN} characters is stored in the
 * regular text column, only a longer one in the column for long texts. A table with a smaller text
 * column contains shorter texts in the column for long texts. This processor brings such a table to
 * the layout of a newly created one: It widens the text column and moves each text that fits. All
 * other columns, especially the keys and revision ranges, are left untouched, longer texts stay where
 * they are.
 * </p>
 *
 * <p>
 * If the type is not part of the persistent schema, or its table does not exist, there is nothing to
 * do and the processor only logs this fact. The processor can be applied repeatedly.
 * </p>
 *
 * @implNote The type is created by
 *           {@link AbstractFlexDataManager#createFlexDataType(String, String, boolean, boolean)}. The
 *           persistent schema does not tell the size of the existing column, since the type is not
 *           stored there but contributed by the application code. Therefore, the size is read from the
 *           database.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class WidenFlexVarcharDataProcessor extends AbstractConfiguredInstance<WidenFlexVarcharDataProcessor.Config<?>>
		implements MigrationProcessor {

	/**
	 * Configuration options for {@link WidenFlexVarcharDataProcessor}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config<I extends WidenFlexVarcharDataProcessor> extends PolymorphicConfiguration<I> {

		/** Tag name of a {@link WidenFlexVarcharDataProcessor} in a migration script. */
		String TAG_NAME = "widen-flex-varchar-data";

		/** Configuration name of {@link #getType()}. */
		String TYPE = "type";

		/**
		 * Name of the type of the table of dynamic attribute values to process.
		 *
		 * <p>
		 * The type has the layout of the generic table of dynamic attribute values
		 * {@link AbstractFlexDataManager#FLEX_DATA}, which is the default.
		 * </p>
		 */
		@Name(TYPE)
		@NonNullable
		@StringDefault(AbstractFlexDataManager.FLEX_DATA)
		String getType();

	}

	/**
	 * Creates a {@link WidenFlexVarcharDataProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public WidenFlexVarcharDataProcessor(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		String typeName = getConfig().getType();
		try {
			MOStructure type = (MOStructure) context.getPersistentRepository().getTypeOrNull(typeName);
			if (type == null) {
				log.info("No type '" + typeName + "' in the schema, no texts to move.");
				return;
			}
			String tableName = type.getDBMapping().getDBName();
			if (!DBSchemaUtils.exists(connection, tableName)) {
				log.info("No table '" + tableName + "' in the database, no texts to move.");
				return;
			}

			boolean widened = widenColumn(log, connection, type, tableName);
			int moved = moveTexts(connection, tableName);
			log.info("Moved " + moved + " texts of up to " + AbstractFlexDataManager.VARCHAR_DATA_ATTR_LEN
				+ " characters of table '" + tableName + "' to column '" + AbstractFlexDataManager.VARCHAR_DATA_DBNAME
				+ "'.");

			if (widened || moved > 0) {
				MigrationUtil.analyzeTables(log, connection, List.of(tableName));
			}
		} catch (SQLException ex) {
			log.error("Failed to move texts to the regular text column of type '" + typeName + "': "
				+ ex.getMessage(), ex);
		}
	}

	/**
	 * Gives the text column its declared size, if it is smaller.
	 *
	 * @return Whether the column was changed.
	 */
	private static boolean widenColumn(Log log, PooledConnection connection, MOStructure type, String tableName)
			throws SQLException {
		DBAttribute declared = type.getAttributeOrNull(AbstractFlexDataManager.VARCHAR_DATA).getDbMapping()[0];
		long currentSize = columnSize(connection, tableName, declared.getDBName());

		// Note: DB2 reports the size in bytes, where the declared size is multiplied by 4. The column
		// created for 254 characters has 1016 bytes there, which is also less than the declared size.
		if (currentSize >= declared.getSQLSize()) {
			log.info("Column '" + declared.getDBName() + "' of table '" + tableName + "' already has size "
				+ currentSize + ".");
			return false;
		}

		query(modifyColumnType(table(tableName), declared.getDBName(), declared.getSQLType(),
			declared.isSQLNotNull(), declared.isBinary(), declared.getSQLSize(), declared.getSQLPrecision()))
				.toSql(connection.getSQLDialect()).executeUpdate(connection);
		log.info("Widened column '" + declared.getDBName() + "' of table '" + tableName + "' from size " + currentSize
			+ " to " + declared.getSQLSize() + ".");
		return true;
	}

	private static long columnSize(PooledConnection connection, String tableName, String columnName)
			throws SQLException {
		DBTable table = DBSchemaUtils.extractTable(connection, DBSchemaFactory.createDBSchema(), tableName);
		for (DBColumn column : table.getColumns()) {
			if (columnName.equalsIgnoreCase(column.getDBName())) {
				return column.getSize();
			}
		}
		throw new SQLException("No column '" + columnName + "' in table '" + tableName + "'.");
	}

	/**
	 * Moves the texts with the same rule, by which
	 * {@link AbstractFlexDataManager#setData(long, Object[], Object, int, int, int, int, int)} chooses
	 * the column of a text.
	 *
	 * @implNote An empty text must not be moved: Oracle would store <code>null</code> in the text
	 *           column. Such a row is kept unchanged.
	 */
	private static int moveTexts(PooledConnection connection, String tableName) throws SQLException {
		return query(
			update(table(tableName),
				and(
					eqSQL(column(AbstractFlexDataManager.DATA_TYPE_DBNAME),
						literal(DBType.INT, AbstractFlexDataManager.CLOB_TYPE)),
					gt(stringLength(column(AbstractFlexDataManager.CLOB_DATA_DBNAME)), literalInteger(0)),
					le(stringLength(column(AbstractFlexDataManager.CLOB_DATA_DBNAME)),
						literalInteger(AbstractFlexDataManager.VARCHAR_DATA_ATTR_LEN))),
				columnNames(
					AbstractFlexDataManager.VARCHAR_DATA_DBNAME,
					AbstractFlexDataManager.CLOB_DATA_DBNAME,
					AbstractFlexDataManager.DATA_TYPE_DBNAME),
				expressions(
					column(AbstractFlexDataManager.CLOB_DATA_DBNAME),
					literalNull(DBType.CLOB),
					literal(DBType.INT, AbstractFlexDataManager.STRING_TYPE))))
						.toSql(connection.getSQLDialect()).executeUpdate(connection);
	}

}
