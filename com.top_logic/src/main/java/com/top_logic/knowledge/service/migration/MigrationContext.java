/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.w3c.dom.Document;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Log;
import com.top_logic.basic.col.TypedAnnotationContainer;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.format.PrimitiveBooleanFormat;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.dob.MOFactory;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseConfiguration;
import com.top_logic.knowledge.service.KnowledgeBaseFactory;
import com.top_logic.knowledge.service.KnowledgeBaseFactoryConfig;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.DBKnowledgeTypeFactory;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.db2.MOKnowledgeItem;
import com.top_logic.knowledge.service.db2.RevisionXref;
import com.top_logic.model.migration.Util;

/**
 * Context for {@link MigrationProcessor}s.
 */
public class MigrationContext extends TypedAnnotationContainer {

	private KnowledgeBaseFactoryConfig _factoryConfig;

	private SchemaSetup _applicationSetup;

	private SchemaConfiguration _applicationSchema;

	private KnowledgeBaseConfiguration _kbConfig;

	private PooledConnection _connection;

	private final DBHelper _sqlDialect;

	private boolean _branchSupport;

	private final Log _log;

	private Util _util;

	private MORepository _schemaRepository;

	/**
	 * The tables whose {@link RevisionXref} entries must be rebuilt, indexed by their name.
	 *
	 * <p>
	 * A table restored by {@link #restoreXRef(Collection, Collection)} is only known by its name,
	 * its value is <code>null</code> until {@link #revalidateXRef(Log, PooledConnection)}
	 * resolves it.
	 * </p>
	 */
	private final Map<String, MOStructure> _xrefInvalidates = new HashMap<>();

	private final Set<String> _xrefDeleted = new HashSet<>();

	/**
	 * Creates a {@link MigrationContext}.
	 */
	public MigrationContext(Log log, PooledConnection connection) {
		_connection = connection;
		try {
			_sqlDialect = connection.getSQLDialect();
		} catch (SQLException ex) {
			throw new KnowledgeBaseRuntimeException("Unable to access the SQL dialect of the database.", ex);
		}
		try {
			_factoryConfig = (KnowledgeBaseFactoryConfig) ApplicationConfig.getInstance()
				.getServiceConfiguration(KnowledgeBaseFactory.class);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
		_kbConfig = _factoryConfig.getKnowledgeBases().get(PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME);
		_applicationSetup = KBUtils.getSchemaConfigResolved(_kbConfig);
		_applicationSchema = SchemaSetup.withExplicitLayout(_applicationSetup.getConfig(), _sqlDialect);
		MOFactory factory = new DBKnowledgeTypeFactory();
		_schemaRepository = _applicationSetup.createMORepository(_sqlDialect, factory);

		_log = log;
		reloadPersistentSchemaState();
	}

	/**
	 * Updates the state derived from the {@link #getPersistentSchema() stored schema} (e.g.
	 * {@link #hasBranchSupport()} and {@link #getSQLUtils()}) after the stored schema has been
	 * replaced.
	 */
	public void reloadPersistentSchemaState() {
		_branchSupport = hasStoredBranchSupport();
		_util = new Util(_log, _connection, _branchSupport);
	}

	private boolean hasStoredBranchSupport() {
		// Note: The schema can potentially not be loaded as typed configuration due to schema
		// changes.
		String xml = KBSchemaUtil.loadSchemaRaw(_connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME);
		if (xml != null && !xml.isBlank()) {
			Document document = DOMUtil.parse(xml);
			String value = document.getDocumentElement().getAttribute(SchemaConfiguration.MULTIPLE_BRANCHES_ATTRIBUTE);
			if (value == null || value.isBlank()) {
				return SchemaConfiguration.DEFAULT_MULTIPLE_BRANCHES_ATTRIBUTE;
			}

			try {
				return ((Boolean) PrimitiveBooleanFormat.INSTANCE.getValue(
					SchemaConfiguration.MULTIPLE_BRANCHES_ATTRIBUTE,
					value)).booleanValue();
			} catch (ConfigurationException ex) {
				return SchemaConfiguration.DEFAULT_MULTIPLE_BRANCHES_ATTRIBUTE;
			}
		}
		return _applicationSchema.hasMultipleBranches();
	}

	/**
	 * The schema currently stored as baseline in the database.
	 */
	public SchemaConfiguration getPersistentSchema() {
		return KBSchemaUtil.loadSchema(_connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME);
	}

	/**
	 * The resolved {@link #getPersistentSchema() type repository} read from the current DB.
	 *
	 * <p>
	 * Each call creates another repository. The types of the repositories of two calls are not
	 * related to each other: {@link MetaObject#isSubtypeOf(MetaObject)}
	 * answers <code>false</code> for a type of one repository and its super type taken from
	 * another one. A processor therefore fetches the repository once and uses it for all its type
	 * comparisons.
	 * </p>
	 *
	 * <p>
	 * The tables are {@link MOKnowledgeItem}s, as in the {@link #getSchemaRepository() repository of
	 * the application}.
	 * </p>
	 */
	public MORepository getPersistentRepository() {
		SchemaConfiguration persistentSchema = getPersistentSchema();
		SchemaSetup setup =
			new SchemaSetup(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, persistentSchema);
		return setup.createMORepository(_sqlDialect, new DBKnowledgeTypeFactory());
	}

	/**
	 * The configuration of the {@link KnowledgeBase} to be migrated.
	 */
	public KnowledgeBaseConfiguration getKnowledgeBaseConfiguration() {
		return _kbConfig;
	}

	/**
	 * The SQL dialect of the database to migrate.
	 */
	public DBHelper getSQLDialect() {
		return _sqlDialect;
	}

	/**
	 * The schema read from the application configuration.
	 * 
	 * <p>
	 * The layout options are set to their effective values for the database to migrate, see
	 * {@link SchemaSetup#withExplicitLayout(SchemaConfiguration, DBHelper)}.
	 * </p>
	 */
	public SchemaConfiguration getApplicationSchema() {
		return _applicationSchema;
	}

	/**
	 * The schema the existing database has after its automatic adaption.
	 *
	 * <p>
	 * This is the {@link #getApplicationSchema() schema of the application} including the
	 * {@link com.top_logic.dob.schema.config.AttributeConfig#isContributed() contributed} attributes
	 * that only the {@link #getPersistentSchema() stored schema} has.
	 * </p>
	 *
	 * @see ContributedAttributes#target(SchemaConfiguration, SchemaConfiguration)
	 */
	public SchemaConfiguration getTargetSchema() {
		SchemaConfiguration stored = getPersistentSchema();
		return stored == null ? getApplicationSchema() : ContributedAttributes.target(stored, getApplicationSchema());
	}

	/**
	 * The resolved {@link #getApplicationSchema() database schema}.
	 */
	public MORepository getSchemaRepository() {
		return _schemaRepository;
	}

	/**
	 * Whether the {@link KnowledgeBase} to be migrated has branches enabled.
	 * 
	 * @see SchemaConfiguration#hasMultipleBranches()
	 */
	public boolean hasBranchSupport() {
		return _branchSupport;
	}

	/**
	 * The {@link Util} object that can be used to update the model using SQL statements.
	 */
	public Util getSQLUtils() {
		return _util;
	}

	/**
	 * Requests rebuilding the {@link RevisionXref} table.
	 * 
	 * <p>
	 * The rebuild is deferred until the end of the migration or until
	 * {@link #revalidateXRef(Log, PooledConnection)} is called. This speeds up migration
	 * dramatically, because rebuilding the {@link RevisionXref} table is a time-consuming process.
	 * </p>
	 *
	 * @param table
	 *        The table that was modified. {@link RevisionXref} entries for this table must be
	 *        rebuilt.
	 */
	public void invalidateXRef(MOStructure table) {
		/* It is not sufficient to store the tables in a set, because an MOStructure is only equal
		 * to itself. It is possible that several MORepositories with the (logically) same tables
		 * are created during the migration. However, these MORepository's have different
		 * MOStructure instances for the same tables. */
		_xrefInvalidates.put(table.getName(), table);
		_xrefDeleted.remove(table.getName());
	}

	/**
	 * Announces that the table of the given type has been dropped.
	 * 
	 * <p>
	 * The {@link RevisionXref} entries of the table are removed by
	 * {@link #revalidateXRef(Log, PooledConnection)}, a previous
	 * {@link #invalidateXRef(MOStructure) invalidation} of the table is dropped.
	 * </p>
	 *
	 * @param tableName
	 *        The name of the type whose table was dropped.
	 */
	public void deletedTable(String tableName) {
		_xrefInvalidates.remove(tableName);
		_xrefDeleted.add(tableName);
	}

	/**
	 * The names of the tables whose {@link RevisionXref} entries are rebuilt by
	 * {@link #revalidateXRef(Log, PooledConnection)}.
	 *
	 * @see #invalidateXRef(MOStructure)
	 */
	public Set<String> getXRefInvalidated() {
		return Collections.unmodifiableSet(new TreeSet<>(_xrefInvalidates.keySet()));
	}

	/**
	 * The names of the dropped tables whose {@link RevisionXref} entries are removed by
	 * {@link #revalidateXRef(Log, PooledConnection)}.
	 *
	 * @see #deletedTable(String)
	 */
	public Set<String> getXRefDeleted() {
		return Collections.unmodifiableSet(new TreeSet<>(_xrefDeleted));
	}

	/**
	 * Restores the pending {@link RevisionXref} changes recorded by an interrupted migration.
	 *
	 * <p>
	 * The invalidated tables are resolved by their name in the {@link #getSchemaRepository()
	 * schema repository} when {@link #revalidateXRef(Log, PooledConnection)} rebuilds their
	 * entries.
	 * </p>
	 *
	 * @param invalidated
	 *        See {@link #getXRefInvalidated()}.
	 * @param deleted
	 *        See {@link #getXRefDeleted()}.
	 */
	public void restoreXRef(Collection<String> invalidated, Collection<String> deleted) {
		for (String tableName : invalidated) {
			_xrefInvalidates.putIfAbsent(tableName, null);
			_xrefDeleted.remove(tableName);
		}
		for (String tableName : deleted) {
			deletedTable(tableName);
		}
	}

	/**
	 * Re-builds the {@link RevisionXref} table for those tables that have been
	 * {@link #invalidateXRef(MOStructure) invalidated}.
	 *
	 * <p>
	 * A table has an entry for each revision in which one of its rows starts or ends.
	 * </p>
	 */
	public void revalidateXRef(Log log, PooledConnection connection) throws SQLException {
		resolveInvalidatedTables();

		for (String tableName : _xrefDeleted) {
			clearXRef(log, connection, tableName);
		}
		for (MOStructure table : _xrefInvalidates.values()) {
			clearXRef(log, connection, table.getName());
		}

		for (MOStructure table : _xrefInvalidates.values()) {
			CompiledStatement fillXref = query(
				insert(
					table(SQLH.mangleDBName(RevisionXref.REVISION_XREF_TYPE_NAME)),
					columnNames(
						SQLH.mangleDBName(RevisionXref.XREF_REV_ATTRIBUTE),
						SQLH.mangleDBName(RevisionXref.XREF_BRANCH_ATTRIBUTE),
						SQLH.mangleDBName(RevisionXref.XREF_TYPE_ATTRIBUTE)),
					selectDistinct(
						columns(
							columnDef(BasicTypes.REV_MIN_DB_NAME),
							getSQLUtils().branchColumnDef(),
							columnDef(literal(DBType.STRING, table.getName()))),
						table(table.getDBMapping().getDBName())))).toSql(connection.getSQLDialect());

			int readded = fillXref.executeUpdate(connection);
			addEndRevisions(connection, table);
			log.info("Re-added " + readded + " rows for table '" + table.getName() + "' to '"
				+ RevisionXref.REVISION_XREF_TYPE_NAME + ".");
		}

		_xrefInvalidates.clear();
		_xrefDeleted.clear();
	}

	/**
	 * Adds the revisions in which a row of the given table ends without a successor: a revision may
	 * only delete objects.
	 */
	private void addEndRevisions(PooledConnection connection, MOStructure table) throws SQLException {
		CompiledStatement endRevisions = query(
			selectDistinct(
				columns(
					columnDef(BasicTypes.REV_MAX_DB_NAME),
					getSQLUtils().branchColumnDef()),
				table(table.getDBMapping().getDBName()),
				lt(column(BasicTypes.REV_MAX_DB_NAME), literalLong(Revision.CURRENT_REV))))
					.toSql(connection.getSQLDialect());
		Map<Long, Set<Long>> revisionsByBranch = new HashMap<>();
		try (ResultSet result = endRevisions.executeQuery(connection)) {
			while (result.next()) {
				revisionsByBranch.computeIfAbsent(Long.valueOf(result.getLong(2)), key -> new TreeSet<>())
					.add(Long.valueOf(result.getLong(1) + 1));
			}
		}
		for (Map.Entry<Long, Set<Long>> entry : revisionsByBranch.entrySet()) {
			RevisionXref.addEntries(connection, entry.getKey().longValue(), Map.of(table.getName(), entry.getValue()));
		}
	}

	private void resolveInvalidatedTables() {
		for (Map.Entry<String, MOStructure> entry : _xrefInvalidates.entrySet()) {
			if (entry.getValue() != null) {
				continue;
			}
			String tableName = entry.getKey();
			MetaObject table = _schemaRepository.getTypeOrNull(tableName);
			if (!(table instanceof MOStructure)) {
				throw new KnowledgeBaseRuntimeException(
					"Table '" + tableName + "' with invalidated " + RevisionXref.REVISION_XREF_TYPE_NAME
						+ " entries is not part of the application schema.");
			}
			entry.setValue((MOStructure) table);
		}
	}

	private void clearXRef(Log log, PooledConnection connection, String tableName) throws SQLException {
		CompiledStatement removeXref = query(
			delete(table(SQLH.mangleDBName(RevisionXref.REVISION_XREF_TYPE_NAME)),
				eqSQL(
					column(SQLH.mangleDBName(RevisionXref.XREF_TYPE_ATTRIBUTE)),
					literal(DBType.STRING, tableName))))
						.toSql(connection.getSQLDialect());
		int removed = removeXref.executeUpdate(connection);
		log.info("Cleared " + removed + " rows for table '" + tableName + "' from '"
			+ RevisionXref.REVISION_XREF_TYPE_NAME + ".");
	}

}
