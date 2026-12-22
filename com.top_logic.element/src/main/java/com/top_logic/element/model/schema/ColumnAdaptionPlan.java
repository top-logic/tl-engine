/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBIndex;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLSelect;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.migration.processors.SQLProcessor;
import com.top_logic.dob.DataObjectException;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.dob.xml.DOXMLConstants;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.meta.kbbased.storage.StorageAttributeName;
import com.top_logic.element.model.migration.model.refactor.FlexToColumnMove;
import com.top_logic.element.model.migration.model.refactor.ValuesToColumnsMove;
import com.top_logic.element.model.schema.DBColumnDerivation.ColumnType;
import com.top_logic.element.model.schema.DBIndexDerivation.OversizedIndex;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.db2.migration.AlterColumnProcessor;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.processors.AddMOAttributeProcessor;
import com.top_logic.knowledge.service.migration.processors.AddMOReferenceProcessor;
import com.top_logic.knowledge.service.migration.processors.AlignTableLayoutProcessor;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.access.WithStorageAttribute;
import com.top_logic.model.annotate.util.DBColumnRequests;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.Type;
import com.top_logic.util.TLContext;

/**
 * The changes that adapt the tables of an existing database to the columns and indexes derived from a
 * model.
 *
 * <p>
 * For each property, the place of its values with the stored schema and the stored model is compared
 * with the place, where the application looks for them with the target schema and the model it
 * starts with. The type of an object decides, since properties of the same name may have different
 * columns in the same table.
 * </p>
 *
 * <p>
 * An index is dropped, when the model does not request it any longer. A column is never dropped.
 * </p>
 *
 * <p>
 * The plan compares with the real tables. It can therefore be executed again after an interruption
 * that has left a part of the changes in the database, but not the new stored schema.
 * </p>
 */
class ColumnAdaptionPlan {

	static final String MIGRATION_REQUIRED = " A migration is required.";

	/**
	 * A property of a concrete type and the place of its values.
	 *
	 * @param table
	 *        The table of the objects.
	 * @param oldColumn
	 *        The attribute of the stored table with the values, <code>null</code> if they are stored
	 *        as dynamic attribute.
	 * @param oldName
	 *        The name of the attribute that stores the values.
	 * @param newName
	 *        The name of the column the property requests.
	 * @param ownName
	 *        The name of the attribute in a table without this column.
	 */
	private record Usage(TLClass type, TLStructuredTypePart property, String table, String oldColumn, String oldName,
			String newName, String ownName) {

		/** The name of the attribute in a table with the given type. */
		String nameIn(MOClass tableType) {
			return tableType.getAttributeOrNull(newName) != null ? newName : ownName;
		}

		/** Whether the column belongs to a reference, see {@link ReferenceAdaption}. */
		boolean isReference() {
			return property instanceof TLReference;
		}
	}

	/**
	 * A column of the stored schema.
	 *
	 * @param owner
	 *        The type defining the column.
	 */
	private record ColumnId(String owner, String name) {
		// Pure data.
	}

	/**
	 * The change of a column.
	 *
	 * @param before
	 *        The definition of the existing column, <code>null</code> to create the column.
	 * @param renamed
	 *        Whether the real column has its final name already.
	 * @param fillValue
	 *        The value of a created column in existing rows.
	 */
	private record ColumnChange(DBAttribute before, DBAttribute after, boolean exists, boolean renamed,
			Object fillValue) {
		// Pure data.
	}

	/**
	 * The assignment of the type to the values of a reference that gets targets in several tables.
	 *
	 * @param targetTable
	 *        The table of all targets so far.
	 */
	private record TypeAssignment(DBAttribute typeColumn, DBAttribute idColumn, String targetTable) {
		// Pure data.
	}

	/**
	 * The changes of a table.
	 */
	private static class TableChange {

		final MOClass _type;

		final List<ColumnChange> _columns = new ArrayList<>();

		final List<TypeAssignment> _typeAssignments = new ArrayList<>();

		/** Whether indexes of the table are created or dropped. */
		boolean _changesIndexes;

		/** Dynamic attributes to move for all types without a different assignment. */
		final Map<String, ValuesToColumnsMove.Target> _moves = new TreeMap<>();

		/** Columns by attribute name for the objects of some types. */
		final Map<TLID, Map<String, ValuesToColumnsMove.Target>> _movesByType = new HashMap<>();

		TableChange(MOClass type) {
			_type = type;
		}

		String dbName() {
			return _type.getDBMapping().getDBName();
		}

		Set<String> movedAttributes() {
			Set<String> result = new TreeSet<>(_moves.keySet());
			_movesByType.values().forEach(moves -> result.addAll(moves.keySet()));
			return result;
		}

		ValuesToColumnsMove.Target target(TLID type, String attribute) {
			Map<String, ValuesToColumnsMove.Target> moves = _movesByType.get(type);
			if (moves != null && moves.containsKey(attribute)) {
				return moves.get(attribute);
			}
			return _moves.get(attribute);
		}
	}

	private final MigrationContext _context;

	private final Log _log;

	private final PooledConnection _connection;

	private final Util _sqlUtil;

	private final SchemaConfiguration _stored;

	private final MORepository _storedTypes;

	private final SchemaConfiguration _configured;

	private final MORepository _configuredTypes;

	private final List<Usage> _usages = new ArrayList<>();

	private final ReferenceAdaption _references;

	/** The old names of renamed attributes by owner and new name. */
	private final Map<ColumnId, String> _oldNames = new HashMap<>();

	private SchemaConfiguration _adopted;

	private MORepository _adoptedTypes;

	private final List<String> _problems = new ArrayList<>();

	private final List<TableChange> _changes = new ArrayList<>();

	private final Map<TLType, Type> _typeIds = new HashMap<>();

	/**
	 * Creates a {@link ColumnAdaptionPlan}. The database is only read.
	 *
	 * <p>
	 * An error is reported to the log, if the adaption is not possible without a migration.
	 * </p>
	 *
	 * @param oldModel
	 *        The model the values were stored with.
	 * @param model
	 *        The model the application starts with.
	 */
	ColumnAdaptionPlan(MigrationContext context, Log log, PooledConnection connection, TLModel oldModel, TLModel model)
			throws SQLException {
		_context = context;
		_log = log;
		_connection = connection;
		_sqlUtil = context.getSQLUtils();
		_stored = context.getPersistentSchema();
		_storedTypes = types(_stored);
		_references = new ReferenceAdaption(this, context, log, connection, model, _stored, _storedTypes);
		_configured = _references.complete(context.getApplicationSchema());
		_configuredTypes = types(_configured);
		if (reportProblems()) {
			return;
		}

		collectUsages(oldModel, model);
		SchemaConfiguration renamed = rename();
		if (reportProblems()) {
			return;
		}
		SchemaConfiguration target = ContributedAttributes.target(renamed, _configured);
		if (target == _configured) {
			target = TypedConfiguration.copy(target);
		}
		_references.removeUnused(target);
		checkTypesAndSizes(target);
		if (reportProblems()) {
			return;
		}
		_adopted = ContributedAttributes.adopt(renamed, target);
		_adoptedTypes = types(_adopted);
		checkIndexes();
		planTables();
		_references.planMoves(_adoptedTypes);
		reportProblems();
	}

	/**
	 * Reports all problems in a single error, since only the first error is part of the message that
	 * stops the start.
	 *
	 * @return Whether there are problems.
	 */
	private boolean reportProblems() {
		if (_problems.isEmpty()) {
			return false;
		}
		_log.error("The tables of the database cannot be adapted to the model: " + String.join("\n", _problems));
		_problems.clear();
		return true;
	}

	private MORepository types(SchemaConfiguration schema) throws SQLException {
		try {
			return AlignTableLayoutProcessor.createRepository(_connection, schema,
				!_context.getKnowledgeBaseConfiguration().getDisableVersioning());
		} catch (ConfigurationException | DataObjectException ex) {
			throw new SQLException("Cannot create the types of the database schema.", ex);
		}
	}

	private static MOClass tableType(MORepository types, String name) {
		return AlignTableLayoutProcessor.tableType(types.getTypeOrNull(name));
	}

	/**
	 * Reports a reason, why the tables cannot be adapted.
	 */
	void addProblem(String problem) {
		if (!_problems.contains(problem)) {
			_problems.add(problem);
		}
	}

	/**
	 * Adds a column of the stored schema that stores a reference.
	 *
	 * @param type
	 *        The type of the objects in the table.
	 */
	void addColumnUser(TLClass type, TLReference reference, String table, String oldColumn, String column) {
		Usage usage = new Usage(type, reference, table, oldColumn, oldColumn, column, column);
		if (!_usages.contains(usage)) {
			_usages.add(usage);
		}
	}

	private void collectUsages(TLModel oldModel, TLModel model) throws SQLException {
		for (TLModule module : model.getModules()) {
			for (TLType type : module.getTypes()) {
				if (type instanceof TLClass classType && !classType.isAbstract()) {
					collectUsages(oldModel, classType);
				}
			}
		}
	}

	private void collectUsages(TLModel oldModel, TLClass type) throws SQLException {
		String tableName = TLAnnotations.getTable(type);
		MOClass stored = tableType(_storedTypes, tableName);
		if (stored == null || TLAnnotations.GENERIC_TABLE_NAME.equals(tableName)) {
			return;
		}
		TLModule oldModule = oldModel.getModule(type.getModule().getName());
		if (oldModule == null || !(oldModule.getType(type.getName()) instanceof TLClass oldType)
			|| oldType.isAbstract() || !tableName.equals(TLAnnotations.getTable(oldType))) {
			// There are no objects.
			return;
		}
		_references.addType(oldType, type, tableName);
		MOClass configured = tableType(_configuredTypes, tableName);
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (part instanceof TLReference) {
				continue;
			}
			TLStructuredTypePart oldPart = oldType.getPart(part.getName());
			WithStorageAttribute storage = columnStorage(part);
			WithStorageAttribute oldStorage = oldPart == null ? null : columnStorage(oldPart);
			if (storage == null || oldStorage == null
				|| storage.getStorageAttribute() != null && oldStorage.getStorageAttribute() != null) {
				continue;
			}
			String oldName = StorageAttributeName.of(oldStorage, oldPart).inTable(stored);
			StorageAttributeName name = StorageAttributeName.of(storage, part);
			String newName = name.getRequestedName();
			String ownName = name.inTable(null);
			String oldColumn = stored.getAttributeOrNull(oldName) == null ? null : oldName;
			boolean exists = stored.getAttributeOrNull(newName) != null
				|| configured != null && configured.getAttributeOrNull(newName) != null;
			_usages.add(new Usage(type, part, tableName, oldColumn, oldName,
				exists || oldColumn != null && !oldColumn.equals(ownName) ? newName : ownName, ownName));
		}
	}

	private static WithStorageAttribute columnStorage(TLStructuredTypePart part) {
		if (part.isAbstract()) {
			return null;
		}
		PolymorphicConfiguration<?> storage = PrimitiveStorage.storageConfig(part);
		return storage instanceof WithStorageAttribute result
			&& ColumnStorage.class.isAssignableFrom(storage.getImplementationClass()) ? result : null;
	}

	/**
	 * Renames the columns of the properties with a changed column name in the stored schema.
	 */
	private SchemaConfiguration rename() throws SQLException {
		Map<ColumnId, List<Usage>> users = new LinkedHashMap<>();
		for (Usage usage : _usages) {
			if (usage.oldColumn() != null) {
				users.computeIfAbsent(storedColumn(usage), key -> new ArrayList<>()).add(usage);
			}
		}

		SchemaConfiguration result = null;
		for (Entry<ColumnId, List<Usage>> entry : users.entrySet()) {
			ColumnId column = entry.getKey();
			List<Usage> moved = entry.getValue().stream()
				.filter(usage -> !usage.newName().equals(column.name())).collect(Collectors.toList());
			if (moved.isEmpty()) {
				continue;
			}
			String problem = renameProblem(column, entry.getValue(), moved);
			if (problem != null) {
				_problems.add("The column name of " + properties(moved) + " changes from '" + column.name() + "' to '"
					+ moved.get(0).newName() + "' in the table '" + column.owner()
					+ "'. The column cannot be renamed automatically: " + problem + "." + MIGRATION_REQUIRED);
				continue;
			}
			if (result == null) {
				result = TypedConfiguration.copy(_stored);
			}
			renameAttribute(result, column, moved.get(0));
		}
		return result == null ? _stored : result;
	}

	private ColumnId storedColumn(Usage usage) {
		MOAttribute attribute = tableType(_storedTypes, usage.table()).getAttributeOrNull(usage.oldColumn());
		return new ColumnId(attribute.getOwner().getName(), usage.oldColumn());
	}

	private String renameProblem(ColumnId column, List<Usage> users, List<Usage> moved) throws SQLException {
		String newName = moved.get(0).newName();
		if (ContributedAttributes.contributedOwner(_stored, column.owner(), column.name()) == null) {
			return "the column is declared in the definition of the table";
		}
		for (Usage usage : moved) {
			if (!usage.newName().equals(newName)) {
				return properties(List.of(usage)) + " gets the different column name '" + usage.newName() + "'";
			}
		}
		if (moved.size() < users.size()) {
			return "the column is also used by "
				+ properties(users.stream().filter(usage -> !moved.contains(usage)).collect(Collectors.toList()));
		}
		MetaObject owner = _storedTypes.getTypeOrNull(column.owner());
		Set<String> tables = new TreeSet<>();
		for (MetaObject type : _storedTypes.getMetaObjects()) {
			if (type instanceof MOClass table && table.isSubtypeOf(owner)) {
				if (table.getAttributeOrNull(newName) != null) {
					return "the table '" + table.getName() + "' already has a column '" + newName + "'";
				}
				if (!table.isAbstract()) {
					tables.add(table.getName());
				}
			}
		}
		for (String table : tables) {
			MOClass configured = tableType(_configuredTypes, table);
			if (configured != null && configured.getAttributeOrNull(newName) != null
				&& ContributedAttributes.contributedOwner(_configured, table, newName) == null) {
				return "the table '" + table + "' declares the column '" + newName + "'";
			}
			if (hasForeignValues(table, column.name(), users)) {
				return "the table '" + table + "' has values in the column that belong to objects of other types";
			}
		}
		List<Usage> others = _usages.stream()
			.filter(usage -> tables.contains(usage.table()) && !users.contains(usage)
				&& usage.newName().equals(column.name()))
			.collect(Collectors.toList());
		return others.isEmpty() ? null : properties(others) + " gets this column";
	}

	/**
	 * Whether the column has values of objects whose types do not have one of the given properties.
	 */
	private boolean hasForeignValues(String tableName, String columnName, List<Usage> users) throws SQLException {
		MOClass table = tableType(_storedTypes, tableName);
		String dbName = table.getDBMapping().getDBName();
		if (!hasColumns(table, columnName)) {
			return false;
		}
		Set<TLID> known = new HashSet<>();
		for (Usage usage : users) {
			known.addAll(specializations(usage.type()));
		}
		String typeColumn =
			((MOReference) table.getAttribute(PersistentObject.TYPE_REF)).getColumn(ReferencePart.name).getDBName();
		CompiledStatement types = query(selectDistinct(columns(columnDef(typeColumn)), table(dbName),
			hasValue(table, columnName))).toSql(_connection.getSQLDialect());
		try (ResultSet result = types.executeQuery(_connection)) {
			while (result.next()) {
				if (!known.contains(IdentifierUtil.getId(result, 1))) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Whether the database has the columns of the given attributes.
	 */
	boolean hasColumns(MOClass table, String... attributes) throws SQLException {
		DBTable existing = existingTable(table.getDBMapping().getDBName());
		if (existing == null) {
			return false;
		}
		for (String attribute : attributes) {
			for (DBAttribute column : table.getAttributeOrNull(attribute).getDbMapping()) {
				if (realColumn(existing, column.getDBName()) == null) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Whether a row matching the condition has a value of the given attribute.
	 */
	boolean exists(MOClass table, String attribute, SQLExpression condition) throws SQLException {
		if (!hasColumns(table, attribute)) {
			return false;
		}
		SQLSelect select = select(columns(columnDef(BasicTypes.IDENTIFIER_DB_NAME)),
			table(table.getDBMapping().getDBName()), and(hasValue(table, attribute), condition));
		select.setLimit(limit(literalInteger(0), literalInteger(1)));
		try (ResultSet rows = query(select).toSql(_connection.getSQLDialect()).executeQuery(_connection)) {
			return rows.next();
		}
	}

	private static SQLExpression hasValue(MOClass table, String attribute) {
		if (table.getAttributeOrNull(attribute) instanceof MOReference reference) {
			return ReferenceAdaption.hasValue(column(reference.getColumn(ReferencePart.name).getDBName()));
		}
		return not(isNull(column(dbColumn(table, attribute).getDBName())));
	}

	private void renameAttribute(SchemaConfiguration schema, ColumnId column, Usage usage) {
		String newName = usage.newName();
		AttributeConfig attribute =
			ContributedAttributes.attribute(ContributedAttributes.type(schema, column.owner()), column.name());
		attribute.setAttributeName(newName);

		MetaObjectConfig configuredOwner =
			ContributedAttributes.contributedOwner(_configured, column.owner(), newName);
		boolean explicitName = configuredOwner != null
			? ReferenceAdaption.hasExplicitName(ContributedAttributes.attribute(configuredOwner, newName))
			: newName.equals(DBColumnRequests.getColumnName(usage.property()));
		DBColumnDerivation.set(attribute, DOXMLConstants.DB_NAME_ATTRIBUTE, explicitName ? newName : null);
		_oldNames.put(new ColumnId(column.owner(), newName), column.name());
	}

	/**
	 * Checks that the columns have the types of the properties, and enlarges them if necessary.
	 */
	private void checkTypesAndSizes(SchemaConfiguration target) {
		Set<ColumnId> reported = new HashSet<>();
		for (Usage usage : _usages) {
			if (usage.isReference()) {
				continue;
			}
			for (String name : new LinkedHashSet<>(List.of(usage.newName(), usage.ownName()))) {
				MetaObjectConfig owner = ContributedAttributes.contributedOwner(target, usage.table(), name);
				if (owner == null) {
					continue;
				}
				PrimitiveAttributeConfig column =
					(PrimitiveAttributeConfig) ContributedAttributes.attribute(owner, name);
				ColumnType existing = ColumnType.of(column);
				ColumnType required = DBColumnDerivation.computeColumnType(usage.property());
				if (required == null || !required.matches(existing)) {
					if (reported.add(new ColumnId(owner.getObjectName(), name))) {
						_problems.add("The column '" + name + "' of the table '" + owner.getObjectName()
							+ "' has the type " + existing + ", but the property "
							+ DBColumnDerivation.quoted(usage.property()) + " requires "
							+ (required == null ? "a storage without column" : required.toString()) + "."
							+ MIGRATION_REQUIRED);
					}
				} else {
					PrimitiveAttributeConfig needed = TypedConfiguration.copy(column);
					needed.setDBSize(required.size());
					ContributedAttributes.enlarge(column, needed);
				}
				break;
			}
		}
	}

	/**
	 * Checks that the database can index the columns of the adapted tables.
	 */
	private void checkIndexes() throws SQLException {
		for (OversizedIndex index : DBIndexDerivation.oversizedIndexes(_adopted, _adoptedTypes,
			_connection.getSQLDialect())) {
			MOClass table = (MOClass) _adoptedTypes.getTypeOrNull(index.table());
			List<Usage> users = _usages.stream()
				.filter(usage -> index.attribute().equals(usage.newName())
					&& DBColumnRequests.requestsIndex(usage.property())
					&& tableType(_adoptedTypes, usage.table()).isSubtypeOf(table))
				.collect(Collectors.toList());
			_problems.add(index.problem(users.isEmpty() ? "the model" : properties(users))
				+ " An existing column is not made smaller automatically." + MIGRATION_REQUIRED);
		}
	}

	/**
	 * The indexes of the given table by name, with their columns and uniqueness.
	 */
	private static Map<String, Object> indexes(DBTable table) {
		Map<String, Object> result = new HashMap<>();
		for (DBIndex index : table.getIndices()) {
			result.put(index.getName(), List.of(index.isUnique(),
				index.getColumns().stream().map(DBColumn::getDBName).collect(Collectors.toList())));
		}
		return result;
	}

	private void planTables() throws SQLException {
		for (MetaObject type : _adoptedTypes.getMetaObjects()) {
			MOClass adopted = AlignTableLayoutProcessor.tableType(type);
			MOClass stored = adopted == null ? null : tableType(_storedTypes, adopted.getName());
			if (stored == null) {
				continue;
			}
			TableChange change = new TableChange(adopted);
			Set<String> added = new TreeSet<>();
			DBTable existing = null;
			for (MOAttribute attribute : adopted.getAttributes()) {
				MetaObjectConfig owner =
					ContributedAttributes.contributedOwner(_adopted, adopted.getName(), attribute.getName());
				if (owner == null) {
					continue;
				}
				String oldName = _oldNames.getOrDefault(new ColumnId(owner.getObjectName(), attribute.getName()),
					attribute.getName());
				MOAttribute oldAttribute = stored.getAttributeOrNull(oldName);
				if (oldAttribute != null && sameColumns(oldAttribute, attribute)) {
					continue;
				}
				if (existing == null) {
					existing = existingTable(adopted.getDBMapping().getDBName());
					if (existing == null) {
						// Reported by the comparison of the tables with their definitions.
						break;
					}
				}
				if (attribute instanceof MOReference reference) {
					planReference(change, stored, existing, oldAttribute, reference);
					continue;
				}
				if (oldAttribute == null) {
					added.add(attribute.getName());
				} else if (oldAttribute instanceof MOReference) {
					_problems.add("The column '" + attribute.getName() + "' of the table '" + adopted.getName()
						+ "' stores a reference, but the model requires another type." + MIGRATION_REQUIRED);
					continue;
				}
				planColumn(change, existing, oldAttribute == null ? null : oldAttribute.getDbMapping()[0],
					attribute.getDbMapping()[0], null);
			}
			planMoves(change, added);
			change._changesIndexes = !indexes(tableDefinition(stored)).equals(indexes(tableDefinition(adopted)));
			if (!change._columns.isEmpty() || !change.movedAttributes().isEmpty() || change._changesIndexes) {
				_changes.add(change);
			}
		}
	}

	/**
	 * Plans the change of the columns of a reference.
	 */
	private void planReference(TableChange change, MOClass stored, DBTable existing, MOAttribute oldAttribute,
			MOReference reference) throws SQLException {
		if (oldAttribute != null && !(oldAttribute instanceof MOReference)) {
			_problems.add("The column '" + reference.getName() + "' of the table '" + change._type.getName()
				+ "' stores a property, but the model requires a reference." + MIGRATION_REQUIRED);
			return;
		}
		MOReference old = (MOReference) oldAttribute;
		boolean hasValues = old != null && exists(stored, old.getName(), literalTrueLogical());
		if (hasValues && old.isMonomorphic() && reference.isMonomorphic()
			&& !old.getMetaObject().getName().equals(reference.getMetaObject().getName())) {
			_problems.add("The reference in the column '" + reference.getName() + "' of the table '"
				+ change._type.getName() + "' has targets in the table '" + old.getMetaObject().getName()
				+ "', but the model requires targets in the table '" + reference.getMetaObject().getName() + "'."
				+ MIGRATION_REQUIRED);
			return;
		}
		for (ReferencePart part : ReferencePart.values()) {
			DBAttribute before = old == null ? null : old.getColumn(part);
			DBAttribute after = reference.getColumn(part);
			if (before == null && after == null) {
				continue;
			}
			if (after == null || before == null && hasValues && part != ReferencePart.type) {
				_problems.add("The reference in the column '" + reference.getName() + "' of the table '"
					+ change._type.getName() + "' stores another kind of revision than the model requires."
					+ MIGRATION_REQUIRED);
				return;
			}
			if (before == null || !sameColumn(before, after)) {
				planColumn(change, existing, before, after, AddMOReferenceProcessor.nullValue(part));
			}
			if (hasValues && before == null) {
				change._typeAssignments.add(new TypeAssignment(after, reference.getColumn(ReferencePart.name),
					old.getMetaObject().getName()));
			}
		}
	}

	private void planColumn(TableChange change, DBTable existing, DBAttribute before, DBAttribute after,
			Object fillValue) throws SQLException {
		String location = "The column '" + after.getDBName() + "' of the table '" + change.dbName() + "'";
		DBColumn real = realColumn(existing, after.getDBName());
		if (before == null) {
			if (real != null) {
				BufferingProtocol problems = new BufferingProtocol();
				DBColumn required = SchemaSetup.createColumn(after);
				if (fillValue != null) {
					// An interrupted creation is completed.
					required.setMandatory(real.isMandatory());
				}
				DBSchemaUtils.checkCompatible(problems, _connection.getSQLDialect(), required, real, false);
				if (problems.hasErrors()) {
					_problems.add(location + " exists, but does not match its definition: "
						+ String.join(" ", problems.getErrors()) + MIGRATION_REQUIRED);
				}
			}
			change._columns.add(new ColumnChange(null, after, real != null, true, fillValue));
			return;
		}

		if (before.getSQLType() != after.getSQLType() || before.isBinary() != after.isBinary()
			|| before.getSQLPrecision() != after.getSQLPrecision()) {
			String table = change._type.getName();
			String attribute = after.getAttribute().getName();
			List<Usage> users = _usages.stream()
				.filter(usage -> usage.table().equals(table) && usage.nameIn(change._type).equals(attribute))
				.collect(Collectors.toList());
			_problems.add(location + " has the type " + before.getSQLType().getExternalName() + ", but "
				+ (users.isEmpty() ? "the model" : properties(users)) + " requires "
				+ after.getSQLType().getExternalName() + "." + MIGRATION_REQUIRED);
			return;
		}
		boolean renamed = false;
		if (!before.getDBName().equals(after.getDBName())) {
			boolean hasNew = existing.getColumn(after.getDBName()) != null;
			boolean hasOld = existing.getColumn(before.getDBName()) != null;
			if (hasNew && hasOld) {
				_problems.add(location + " exists, although the values are in the column '" + before.getDBName() + "'."
					+ MIGRATION_REQUIRED);
			}
			renamed = hasNew;
		}
		change._columns.add(new ColumnChange(before, after, true, renamed, fillValue));
	}

	/**
	 * Plans the move of dynamic attributes to the columns of the table.
	 *
	 * @param added
	 *        The attributes that the stored table does not have.
	 */
	private void planMoves(TableChange change, Set<String> added) throws SQLException {
		MOClass table = change._type;
		Map<String, ValuesToColumnsMove.Target> targets = new HashMap<>();
		for (String name : added) {
			// The storage of an object uses a column for each attribute of the same name.
			change._moves.put(name, target(targets, table, name));
		}

		Map<TLID, Map<String, ValuesToColumnsMove.Target>> inherited = new HashMap<>();
		for (Usage usage : _usages) {
			if (usage.oldColumn() != null || !usage.table().equals(table.getName())) {
				continue;
			}
			String column = usage.nameIn(table);
			if (table.getAttributeOrNull(column) == null
				|| column.equals(usage.oldName()) && added.contains(column)) {
				continue;
			}
			Type type = typeId(usage.type());
			if (type == null) {
				continue;
			}
			ValuesToColumnsMove.Target target = target(targets, table, column);
			change._movesByType.computeIfAbsent(type.getID(), key -> new HashMap<>()).put(usage.oldName(), target);
			for (TLID specialization : specializations(usage.type())) {
				inherited.computeIfAbsent(specialization, key -> new HashMap<>()).put(usage.oldName(), target);
			}
		}

		// Types that exist only in the database use the columns of their generalizations.
		Set<TLID> modelTypes = new HashSet<>();
		if (!inherited.isEmpty()) {
			for (Usage usage : _usages) {
				if (usage.table().equals(table.getName())) {
					Type type = typeId(usage.type());
					if (type != null) {
						modelTypes.add(type.getID());
					}
				}
			}
		}
		inherited.forEach((type, moves) -> {
			if (!modelTypes.contains(type)) {
				change._movesByType.putIfAbsent(type, moves);
			}
		});
		restrictToExisting(change);
	}

	/**
	 * Removes the attributes without values.
	 */
	private void restrictToExisting(TableChange change) throws SQLException {
		Set<String> attributes = change.movedAttributes();
		if (attributes.isEmpty()) {
			return;
		}
		Set<String> existing = existingAttributes(change, AbstractFlexDataManager.FLEX_DATA_DB_NAME, attributes);
		if (DBSchemaUtils.exists(_connection, AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME)) {
			checkNoBinaries(change, attributes);
		}
		change._moves.keySet().retainAll(existing);
		change._movesByType.values().forEach(moves -> moves.keySet().retainAll(existing));
	}

	private Set<String> existingAttributes(TableChange change, String flexTable, Set<String> attributes)
			throws SQLException {
		Set<String> result = new TreeSet<>();
		CompiledStatement statement = query(selectDistinct(
			columns(columnDef(AbstractFlexDataManager.ATTRIBUTE_DBNAME)),
			table(flexTable),
			and(
				eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME), literalString(change._type.getName())),
				inSet(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), attributes, DBType.STRING))))
					.toSql(_connection.getSQLDialect());
		try (ResultSet names = statement.executeQuery(_connection)) {
			while (names.next()) {
				result.add(names.getString(1));
			}
		}
		return result;
	}

	private void checkNoBinaries(TableChange change, Set<String> attributes) throws SQLException {
		Set<String> binaries =
			existingAttributes(change, AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME, attributes);
		if (binaries.isEmpty()) {
			return;
		}
		Set<String> affected = new TreeSet<>();
		FlexToColumnMove move = new FlexToColumnMove(_context, _log, _connection, tableType(_storedTypes,
			change._type.getName()), AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME,
			new FlexToColumnMove.ValueReader() {
				@Override
				public List<String> getColumns() {
					return List.of();
				}

				@Override
				public Object read(ResultSet result, int index, ValuesToColumnsMove.SourceValue source) {
					return null;
				}
			}, binaries, change::target);
		move.visit((value, type, target) -> affected.add(value.getAttribute()));
		if (!affected.isEmpty()) {
			_problems.add("Objects in the table '" + change.dbName() + "' have binary values of the attributes " + affected
				+ ", which get a column of the same name." + MIGRATION_REQUIRED);
		}
	}

	private static ValuesToColumnsMove.Target target(Map<String, ValuesToColumnsMove.Target> targets, MOClass table,
			String name) {
		return targets.computeIfAbsent(name, key -> new LosslessColumn(dbColumn(table, key)));
	}

	/**
	 * Checks that all values can be moved.
	 */
	void check() throws SQLException {
		for (TableChange change : _changes) {
			checkValues(change);
		}
		_references.check();
		reportProblems();
	}

	/**
	 * Values of an attribute that a column cannot store.
	 */
	private static class Problem {

		int _count;

		int _maxLength;

		String _example;

		void add(ValuesToColumnsMove.SourceValue value, LosslessColumn column, String description) {
			if (_count++ == 0) {
				_example = description + " (object " + value.getId() + ", revision " + value.getRevMin() + ")";
			}
			_maxLength = Math.max(_maxLength, column.getExcessLength(value.getValue()));
		}
	}

	private void checkValues(TableChange change) throws SQLException {
		Set<String> attributes = change.movedAttributes();
		if (attributes.isEmpty()) {
			return;
		}
		Map<String, Problem> problems = new TreeMap<>();
		// The table is read in its stored state.
		FlexToColumnMove move = move(change, tableType(_storedTypes, change._type.getName()), attributes);
		move.visit((value, type, target) -> {
			LosslessColumn column = (LosslessColumn) target;
			String problem = column.getProblem(value.getValue());
			if (problem != null) {
				problems.computeIfAbsent(property(change, type, value.getAttribute()), key -> new Problem())
					.add(value, column, problem);
			}
		});
		for (Entry<String, Problem> entry : problems.entrySet()) {
			Problem problem = entry.getValue();
			_problems.add("The table '" + change.dbName() + "' cannot get a column for " + entry.getKey() + ", since "
				+ problem._count + " existing values (including former revisions) do not fit into the column"
				+ (problem._maxLength > 0 ? ", the longest text has " + problem._maxLength + " characters" : "")
				+ ". Example: " + problem._example + ". Either a larger size or another type must be configured, or <"
				+ WithDBColumns.TAG_NAME + " value=\"false\"/> keeps the values out of the table.");
		}
	}

	private String property(TableChange change, TLID typeId, String attribute) {
		for (Usage usage : _usages) {
			if (usage.table().equals(change._type.getName()) && usage.oldName().equals(attribute)) {
				try {
					Type type = typeId(usage.type());
					if (type != null && type.getID().equals(typeId)) {
						return properties(List.of(usage));
					}
				} catch (SQLException ex) {
					throw new RuntimeException(ex);
				}
			}
		}
		return "the attribute '" + attribute + "'";
	}

	private FlexToColumnMove move(TableChange change, MOClass table, Set<String> attributes) throws SQLException {
		return new FlexToColumnMove(_context, _log, _connection, table, AbstractFlexDataManager.FLEX_DATA_DB_NAME,
			FlexToColumnMove.flexDataReader(_connection.getSQLDialect()), attributes, change::target);
	}

	/**
	 * Changes the tables and finally the stored schema.
	 */
	void apply() throws SQLException {
		Set<String> retyped = new LinkedHashSet<>();
		for (TableChange change : _changes) {
			dropIndexes(change);
			applyColumns(change, retyped);
			if (_log.hasErrors()) {
				return;
			}
			Set<String> attributes = change.movedAttributes();
			if (!attributes.isEmpty()) {
				try {
					move(change, change._type, attributes).move();
				} catch (IOException ex) {
					throw new SQLException("Cannot move the values of the table '" + change.dbName() + "'.", ex);
				}
			}
			createIndexes(change);
		}
		_references.move();
		MigrationUtil.analyzeTables(_log, _connection, retyped);

		if (_adopted != _stored) {
			KBSchemaUtil.storeSchema(_connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME, _adopted);
			_context.reloadPersistentSchemaState();
			_log.info("Stored the schema with the columns derived from the model.");
		}
		logLargerColumns();
	}

	/**
	 * Drops the indexes that the adapted table does not have, or has with other columns.
	 */
	private void dropIndexes(TableChange change) throws SQLException {
		if (change._changesIndexes) {
			DBSchemaUtils.alignIndexes(_log, _connection, storedDefinition(change), remainingDefinition(change));
		}
	}

	/**
	 * Creates the indexes that the stored table does not have.
	 */
	private void createIndexes(TableChange change) throws SQLException {
		if (change._changesIndexes) {
			DBSchemaUtils.alignIndexes(_log, _connection, remainingDefinition(change),
				tableDefinition(change._type));
		}
	}

	private DBTable storedDefinition(TableChange change) {
		return tableDefinition(tableType(_storedTypes, change._type.getName()));
	}

	/**
	 * The stored table without the indexes that change.
	 */
	private DBTable remainingDefinition(TableChange change) {
		DBTable result = storedDefinition(change);
		Map<String, Object> stored = indexes(result);
		Map<String, Object> adapted = indexes(tableDefinition(change._type));
		result.getIndices()
			.removeIf(index -> !stored.get(index.getName()).equals(adapted.get(index.getName())));
		return result;
	}

	private void applyColumns(TableChange change, Set<String> retyped) throws SQLException {
		if (change._columns.isEmpty()) {
			return;
		}
		long start = System.nanoTime();
		String table = change.dbName();
		Map<DBAttribute, Object> added = new LinkedHashMap<>();
		for (ColumnChange column : change._columns) {
			if (column.before() == null) {
				if (!column.exists()) {
					added.put(column.after(), column.fillValue());
				} else if (column.fillValue() != null) {
					completeColumn(table, column);
				}
				continue;
			}
			DBAttribute before = column.before();
			if (column.renamed()) {
				before = (DBAttribute) before.getAttribute().copy(before.getAttribute().getName(),
					before.getAttribute().getMetaObject());
				before.setDBName(column.after().getDBName());
			}
			if (AlterColumnProcessor.adjustColumn(_log, _connection, table, before, column.after())) {
				retyped.add(table);
			}
		}
		if (!added.isEmpty()) {
			AddMOAttributeProcessor.createColumns(_log, new SQLProcessor(_connection), table, added);
		}
		for (TypeAssignment assignment : change._typeAssignments) {
			String typeColumn = assignment.typeColumn().getDBName();
			query(update(table(table),
				and(isNull(column(typeColumn)), ReferenceAdaption.hasValue(column(assignment.idColumn().getDBName()))),
				List.of(typeColumn), List.of(literalString(assignment.targetTable()))))
					.toSql(_connection.getSQLDialect()).executeUpdate(_connection);
		}
		_log.info("Adapted " + change._columns.size() + " columns of the table '" + table + "' ("
			+ (System.nanoTime() - start) / 1000000 + " ms).");
	}

	/**
	 * Completes the creation of a mandatory column.
	 */
	private void completeColumn(String table, ColumnChange change) throws SQLException {
		DBAttribute column = change.after();
		String name = column.getDBName();
		query(update(table(table), isNull(column(name)), List.of(name),
			List.of(literal(column.getSQLType(), change.fillValue()))))
				.toSql(_connection.getSQLDialect()).executeUpdate(_connection);
		DBColumn real = realColumn(existingTable(table), name);
		if (!real.isMandatory()) {
			query(modifyColumnMandatory(table(table), SchemaSetup.createColumn(column)))
				.toSql(_connection.getSQLDialect()).executeUpdate(_connection);
		}
	}

	private static DBTable tableDefinition(MOClass type) {
		DBTable result = SchemaSetup.createTable(type);
		DBSchemaUtils.newDBSchema().getTables().add(result);
		return result;
	}

	/**
	 * Reports the columns that are larger than the configured size.
	 */
	private void logLargerColumns() {
		for (MetaObject type : _adoptedTypes.getMetaObjects()) {
			MOClass table = AlignTableLayoutProcessor.tableType(type);
			MOClass configured = table == null ? null : tableType(_configuredTypes, table.getName());
			if (configured == null) {
				continue;
			}
			for (MOAttribute attribute : table.getAttributes()) {
				if (configured.getAttributeOrNull(attribute.getName()) == null || ContributedAttributes
					.contributedOwner(_adopted, table.getName(), attribute.getName()) == null) {
					continue;
				}
				DBAttribute column = dbColumn(table, attribute.getName());
				DBAttribute required = dbColumn(configured, attribute.getName());
				if (column.getSQLType() == DBType.STRING && column.getSQLSize() > required.getSQLSize()) {
					_log.info("The column '" + column.getDBName() + "' of the table '"
						+ table.getDBMapping().getDBName() + "' keeps the size " + column.getSQLSize()
						+ ", the model requires " + required.getSQLSize() + ".");
				}
			}
		}
	}

	private static boolean sameColumns(MOAttribute left, MOAttribute right) {
		DBAttribute[] leftColumns = left.getDbMapping();
		DBAttribute[] rightColumns = right.getDbMapping();
		if (leftColumns.length != rightColumns.length) {
			return false;
		}
		for (int n = 0; n < leftColumns.length; n++) {
			if (!sameColumn(leftColumns[n], rightColumns[n])) {
				return false;
			}
		}
		// The type of the target is no column of a monomorphic reference.
		return !(left instanceof MOReference leftReference && right instanceof MOReference rightReference)
			|| leftReference.isMonomorphic() == rightReference.isMonomorphic()
				&& (!leftReference.isMonomorphic()
					|| left.getMetaObject().getName().equals(right.getMetaObject().getName()));
	}

	private static boolean sameColumn(DBAttribute left, DBAttribute right) {
		return left.getDBName().equals(right.getDBName()) && left.getSQLType() == right.getSQLType()
			&& left.isBinary() == right.isBinary() && left.getSQLSize() == right.getSQLSize()
			&& left.getSQLPrecision() == right.getSQLPrecision() && left.isSQLNotNull() == right.isSQLNotNull();
	}

	private static DBAttribute dbColumn(MOClass table, String attribute) {
		return table.getAttributeOrNull(attribute).getDbMapping()[0];
	}

	private DBTable existingTable(String dbName) throws SQLException {
		return DBSchemaUtils.extractTable(_connection, DBSchemaUtils.newDBSchema(), dbName);
	}

	private static DBColumn realColumn(DBTable table, String dbName) {
		DBColumn exact = table.getColumn(dbName);
		if (exact != null) {
			return exact;
		}
		return table.getColumns().stream().filter(column -> column.getDBName().equalsIgnoreCase(dbName)).findFirst()
			.orElse(null);
	}

	/**
	 * The persistent type, <code>null</code> if it is not yet created.
	 */
	Type typeId(TLClass type) throws SQLException {
		if (_typeIds.containsKey(type)) {
			return _typeIds.get(type);
		}
		Type result;
		try {
			result = _sqlUtil.getTLTypeOrNull(_connection, TLContext.TRUNK_ID,
				type.getModule().getName(), type.getName());
		} catch (MigrationException ex) {
			throw new SQLException("Cannot find the type " + DBColumnDerivation.quoted(type) + ".", ex);
		}
		_typeIds.put(type, result);
		return result;
	}

	Collection<TLID> specializations(TLClass type) throws SQLException {
		Type persistentType = typeId(type);
		return persistentType == null ? Set.of()
			: _sqlUtil.getTransitiveSpecializations(_connection, persistentType);
	}

	private static String properties(List<Usage> usages) {
		Set<String> names = new TreeSet<>();
		for (Usage usage : usages) {
			names.add(DBColumnDerivation.quoted(usage.property()));
		}
		boolean references = usages.stream().allMatch(Usage::isReference);
		return (names.size() == 1 ? references ? "the reference " : "the property "
			: references ? "the references " : "the properties ") + String.join(", ", names);
	}

}
