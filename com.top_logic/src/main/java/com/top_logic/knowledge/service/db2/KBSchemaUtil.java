/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.sql.SQLException;

import com.top_logic.basic.Log;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;

/**
 * Utilities for loading and saving the {@link KnowledgeBase} schema to the {@link DBProperties}
 * table.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@FrameworkInternal
public class KBSchemaUtil {

	/**
	 * Suffix of the property name to store the configuration of the {@link SchemaSetup} in the
	 * {@link DBProperties}.
	 */
	private static final String DB_PROPERTIES_SCHEMA_SUFFIX = "schemaSetup";

	private static final String DB_PROPERTIES_PREFIX = "KnowledgeBase.";

	/**
	 * Property name to store the configuration of the {@link SchemaSetup} in the
	 * {@link DBProperties}.
	 * 
	 * <p>
	 * The actual property name for the {@link KnowledgeBase} with name "foo" is
	 * "KnowledgeBase.foo.schemaSetup".
	 * </p>
	 * 
	 * @param kbName
	 *        Name of the {@link KnowledgeBase}.
	 * 
	 * @see KBSchemaUtil#DB_PROPERTIES_SCHEMA_SUFFIX
	 */
	@FrameworkInternal
	public static String dbPropertiesSchemaSetup(String kbName) {
		return KBSchemaUtil.dbPropertiesPrefix(kbName).append(KBSchemaUtil.DB_PROPERTIES_SCHEMA_SUFFIX).toString();
	}

	/**
	 * Loads the ({@link SchemaSetup#resolve(InstantiationContext) resolved}) {@link SchemaSetup}
	 * stored for the {@link KnowledgeBase} with the given name.
	 * 
	 * @return The loaded {@link SchemaConfiguration} or <code>null</code> if no stored schema
	 *         exists.
	 * 
	 * @throws KnowledgeBaseException
	 *         If loading or parsing the schema fails.
	 */
	public static SchemaConfiguration loadSchema(PooledConnection connection, String kbName)
			throws KnowledgeBaseException {
		String xml = loadSchemaRaw(connection, kbName);
		if (xml == null) {
			return null;
		}
		try {
			return parseSchema(xml);
		} catch (ConfigurationException ex) {
			throw new KnowledgeBaseException("Unable to parse schema configuration: " + xml, ex);
		}
	}

	/**
	 * Loads the {@link SchemaConfiguration} as raw XML string as stored in the DB.
	 */
	public static String loadSchemaRaw(PooledConnection connection, String kbName) {
		String propertyName = dbPropertiesSchemaSetup(kbName);
	
		try {
			if (!DBProperties.tableExists(connection)) {
				return null;
			}
			return DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, propertyName);
		} catch (SQLException ex) {
			throw new KnowledgeBaseException("Unable to fetch DB property '" + propertyName + ".", ex);
		}
	}

	/**
	 * Parses a XML serialized {@link SchemaConfiguration} (as stored in the {@link DBProperties}
	 * table).
	 * 
	 * <p>
	 * A stored schema without an explicit {@link SchemaConfiguration#getBranchLast()} value
	 * describes tables with the branch column in front of the indexes, see
	 * {@link SchemaConfiguration#DEFAULT_BRANCH_LAST_ATTRIBUTE}. The returned schema has the value
	 * set explicitly, so that it does not depend on the database it is used with.
	 * </p>
	 */
	public static SchemaConfiguration parseSchema(String xml) throws ConfigurationException {
		SchemaConfiguration result = (SchemaConfiguration) TypedConfiguration.fromString(xml);
		if (result.getBranchLast() == null) {
			result.setBranchLast(Boolean.valueOf(SchemaConfiguration.DEFAULT_BRANCH_LAST_ATTRIBUTE));
		}
		return result;
	}

	/**
	 * Stores the given {@link SchemaConfiguration} for the {@link KnowledgeBase} with the given
	 * name to the {@link DBProperties} table.
	 * 
	 * <p>
	 * The stored schema contains the effective layout options for the database of the given
	 * connection, see {@link SchemaSetup#withExplicitLayout(SchemaConfiguration, DBHelper)}.
	 * </p>
	 */
	public static void storeSchema(PooledConnection connection, String kbName, SchemaConfiguration schema)
			throws SQLException {
		storeSchemaRaw(connection, kbName,
			serializeSchema(SchemaSetup.withExplicitLayout(schema, connection.getSQLDialect())));
	}

	/**
	 * Stores the given raw XML {@link SchemaConfiguration} string for the {@link KnowledgeBase}
	 * with the given name to the {@link DBProperties} table.
	 */
	public static void storeSchemaRaw(PooledConnection connection, String kbName, String xml) throws SQLException {
		String propertyName = KBSchemaUtil.dbPropertiesSchemaSetup(kbName);
		DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, propertyName, xml);
	}

	/**
	 * Serializes a given {@link SchemaConfiguration} to XML.
	 */
	public static String serializeSchema(SchemaConfiguration schema) {
		String xml = TypedConfiguration.toString(schema);
		return xml;
	}

	/**
	 * The definitions of all tables of the given {@link KnowledgeBase}: the tables of its concrete
	 * types and its {@link SchemaConfiguration#getAdditionalTables() additional tables}.
	 */
	public static DBSchema tableDefinitions(KnowledgeBase kb) {
		DBSchema additionalTables = kb.getSchemaSetup().getConfig().getAdditionalTables();
		DBSchema result =
			additionalTables == null ? DBSchemaUtils.newDBSchema() : TypedConfiguration.copy(additionalTables);
		SchemaSetup.addTables(result, kb.getMORepository());
		return result;
	}

	/**
	 * Compares the tables of the database with the {@link #tableDefinitions(KnowledgeBase) table
	 * definitions} the given {@link KnowledgeBase} uses.
	 * 
	 * @param log
	 *        The {@link Protocol} to report one error to for each table with differences, see
	 *        {@link DBSchemaUtils#checkCompatible(Protocol, PooledConnection, DBSchema, boolean)}.
	 * @param kb
	 *        The {@link KnowledgeBase} to check, must be initialized but not necessarily started.
	 * @throws SQLException
	 *         If access to the database fails.
	 */
	public static void checkTables(Protocol log, KnowledgeBase kb) throws SQLException {
		ConnectionPool pool = KBUtils.getConnectionPool(kb);
		PooledConnection connection = pool.borrowReadConnection();
		try {
			DBSchemaUtils.checkCompatible(log, connection, tableDefinitions(kb), false);
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Creates the primary keys that tables of the given {@link KnowledgeBase} do not have, although
	 * their {@link #tableDefinitions(KnowledgeBase) definitions} require them.
	 * 
	 * @param log
	 *        The {@link Log} to report the changes to.
	 * @param kb
	 *        The {@link KnowledgeBase} with the tables, must be initialized but not necessarily
	 *        started.
	 * @return Whether a table was changed.
	 * @throws SQLException
	 *         If access to the database fails.
	 * 
	 * @see DBSchemaUtils#restorePrimaryKeys(Log, PooledConnection, DBSchema)
	 */
	public static boolean restorePrimaryKeys(Log log, KnowledgeBase kb) throws SQLException {
		ConnectionPool pool = KBUtils.getConnectionPool(kb);
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			boolean result = DBSchemaUtils.restorePrimaryKeys(log, connection, tableDefinitions(kb));
			connection.commit();
			return result;
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Prefix for the properties in the {@link DBProperties} table used by {@link KnowledgeBase}
	 * implementations.
	 * 
	 * <p>
	 * The actual prefix for the {@link KnowledgeBase} with name "foo" is "KnowledgeBase.foo.".
	 * </p>
	 * 
	 * @param kbName
	 *        Name of the {@link KnowledgeBase}.
	 * 
	 * @see KBSchemaUtil#DB_PROPERTIES_PREFIX
	 */
	private static StringBuilder dbPropertiesPrefix(String kbName) {
		return new StringBuilder().append(KBSchemaUtil.DB_PROPERTIES_PREFIX).append(kbName).append('.');
	}

}
