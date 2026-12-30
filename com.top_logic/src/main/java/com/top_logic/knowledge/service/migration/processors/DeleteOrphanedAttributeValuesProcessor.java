/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.model.migration.Util;

/**
 * {@link MigrationProcessor} deleting the values of dynamic attributes whose object does not exist.
 *
 * <p>
 * Such values are left behind, if the rows of objects are deleted without the values of their
 * dynamic attributes, e.g. by dropping the table of the objects. All
 * {@link Util#getFlexTables(PooledConnection) tables storing values of dynamic attributes} are
 * cleaned.
 * </p>
 *
 * <p>
 * An object exists, if its table has a row with its branch and identifier in any revision. The
 * values of an object that was deleted in the application, but is still part of the history, are
 * therefore retained. If the table of the objects does not exist, none of its objects exists.
 * </p>
 */
public class DeleteOrphanedAttributeValuesProcessor
		extends AbstractConfiguredInstance<DeleteOrphanedAttributeValuesProcessor.Config>
		implements MigrationProcessor {

	/**
	 * Configuration options of {@link DeleteOrphanedAttributeValuesProcessor}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<DeleteOrphanedAttributeValuesProcessor> {

		/**
		 * Tag name of {@link Config} in a migration script.
		 */
		String TAG_NAME = "delete-orphaned-attribute-values";

	}

	/** Alias of the table storing the values. */
	private static final String VALUES = "v";

	/** Alias of the table storing the objects. */
	private static final String OBJECTS = "o";

	/** Alias of the derived table with the identifiers of missing objects. */
	private static final String ORPHANS = "orphans";

	/**
	 * Creates a {@link DeleteOrphanedAttributeValuesProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DeleteOrphanedAttributeValuesProcessor(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		try {
			MORepository storedTypes = context.getPersistentRepository();
			for (String flexTable : Util.getFlexTables(connection)) {
				int total = 0;
				for (Map.Entry<String, List<Long>> entry : objectTables(context, connection, flexTable).entrySet()) {
					String type = entry.getKey();
					String objectTable = dbName(context, storedTypes, type);
					boolean exists = DBSchemaUtils.exists(connection, objectTable);

					int deleted = 0;
					for (Long branch : entry.getValue()) {
						deleted += deleteOrphans(context, connection, flexTable, type, branch.longValue(),
							exists ? objectTable : null);
					}
					if (deleted > 0) {
						log.info("Deleted " + deleted + " values of missing objects of table '" + type + "' from '"
							+ flexTable + "'" + (exists ? "." : ", the table of the objects does not exist."));
					}
					total += deleted;
				}
				log.info("Deleted " + total + " values of missing objects from '" + flexTable + "'.");
			}
		} catch (SQLException ex) {
			log.error("Failed to delete the attribute values of missing objects: " + ex.getMessage(), ex);
		}
	}

	/**
	 * The names of the tables whose objects have values in the given table, each with the branches
	 * of the values.
	 */
	private static Map<String, List<Long>> objectTables(MigrationContext context, PooledConnection connection,
			String flexTable) throws SQLException {
		CompiledStatement select = query(
			selectDistinct(
				columns(
					columnDef(AbstractFlexDataManager.TYPE_DBNAME),
					context.getSQLUtils().branchColumnDef()),
				table(flexTable))).toSql(connection.getSQLDialect());
		Map<String, List<Long>> result = new TreeMap<>();
		try (ResultSet rows = select.executeQuery(connection)) {
			while (rows.next()) {
				result.computeIfAbsent(rows.getString(1), key -> new ArrayList<>()).add(Long.valueOf(rows.getLong(2)));
			}
		}
		return result;
	}

	/**
	 * The database name of the table storing the objects of the given type.
	 *
	 * <p>
	 * A table that is not part of the stored schema may nevertheless exist in the database. The
	 * values of its objects must not be deleted.
	 * </p>
	 */
	private static String dbName(MigrationContext context, MORepository storedTypes, String type) {
		for (MORepository types : List.of(storedTypes, context.getSchemaRepository())) {
			MetaObject table = types.getTypeOrNull(type);
			if (table instanceof MOStructure structure) {
				return structure.getDBMapping().getDBName();
			}
		}
		return SQLH.mangleDBName(type);
	}

	/**
	 * Deletes the values of the missing objects of the given type in the given branch.
	 *
	 * @param objectTable
	 *        The database name of the table of the objects, <code>null</code> if there is none.
	 * @return The number of deleted values.
	 *
	 * @implNote The missing objects are found by an outer join instead of a negated set of all
	 *           existing objects, which some databases evaluate for each single value. MySQL cannot
	 *           read the table a statement deletes from, except through a derived table that it
	 *           does not merge into the statement, therefore the derived table is
	 *           <code>DISTINCT</code>.
	 */
	private static int deleteOrphans(MigrationContext context, PooledConnection connection, String flexTable,
			String type, long branch, String objectTable) throws SQLException {
		SQLExpression ofType = ofType(context, NO_TABLE_ALIAS, type, branch);
		SQLExpression condition;
		if (objectTable == null) {
			condition = ofType;
		} else {
			SQLExpression sameObject = eqSQL(
				column(OBJECTS, BasicTypes.IDENTIFIER_DB_NAME),
				column(VALUES, AbstractFlexDataManager.IDENTIFIER_DBNAME));
			if (context.hasBranchSupport()) {
				sameObject = and(sameObject, eqSQL(
					column(OBJECTS, BasicTypes.BRANCH_DB_NAME),
					column(VALUES, AbstractFlexDataManager.BRANCH_DBNAME)));
			}
			condition = and(
				ofType,
				inSetSelect(
					column(AbstractFlexDataManager.IDENTIFIER_DBNAME),
					select(
						columns(columnDef(AbstractFlexDataManager.IDENTIFIER_DBNAME)),
						subQuery(
							selectDistinct(
								columns(columnDef(AbstractFlexDataManager.IDENTIFIER_DBNAME, VALUES,
									AbstractFlexDataManager.IDENTIFIER_DBNAME)),
								leftJoin(table(flexTable, VALUES), table(objectTable, OBJECTS), sameObject),
								and(
									ofType(context, VALUES, type, branch),
									isNull(column(OBJECTS, BasicTypes.IDENTIFIER_DB_NAME)))),
							ORPHANS))));
		}
		return query(delete(table(flexTable), condition)).toSql(connection.getSQLDialect()).executeUpdate(connection);
	}

	private static SQLExpression ofType(MigrationContext context, String alias, String type, long branch) {
		SQLExpression result = eqSQL(
			column(alias, AbstractFlexDataManager.TYPE_DBNAME),
			literal(DBType.STRING, type));
		if (context.hasBranchSupport()) {
			result = and(result, eqSQL(column(alias, AbstractFlexDataManager.BRANCH_DBNAME), literalLong(branch)));
		}
		return result;
	}

}
