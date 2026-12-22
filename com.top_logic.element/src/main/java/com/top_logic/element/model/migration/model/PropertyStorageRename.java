/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.dob.DataObjectException;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.dob.xml.DOXMLConstants;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.db2.migration.AlterColumnProcessor;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.processors.AddMOAttributeProcessor;
import com.top_logic.knowledge.service.migration.processors.AlignTableLayoutProcessor;
import com.top_logic.knowledge.service.migration.processors.SQLProcessor;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.Module;
import com.top_logic.model.migration.data.QualifiedPartName;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;

/**
 * Moves the stored values of a property, when a migration changes the name under which the property
 * looks for them.
 *
 * <p>
 * This name is the column name of the {@link WithDBColumns} annotation, or the name of the property.
 * The values are either in a column derived from the model or in the tables of the dynamic
 * attributes. A declared column is not changed: its name is part of the definition of the table.
 * </p>
 *
 * <p>
 * Only the values of objects that have the property are moved, i.e. instances of its owner and all
 * specializations. An unrelated type may have a property of the same name in the same table.
 * </p>
 */
class PropertyStorageRename {

	private static final String COUNT_ALIAS = "cnt";

	private final MigrationContext _context;

	private final Log _log;

	private final PooledConnection _connection;

	private final Set<TLID> _types;

	private final String _property;

	private PropertyStorageRename(MigrationContext context, Log log, PooledConnection connection, String property,
			Set<TLID> types) {
		_context = context;
		_log = log;
		_connection = connection;
		_property = property;
		_types = types;
	}

	/**
	 * Modification of the definition of a property.
	 */
	interface Update {
		/**
		 * Performs the modification in the database and in the stored model.
		 *
		 * @return Whether the stored model was changed.
		 */
		boolean perform() throws Exception;
	}

	/**
	 * Performs the given update of the annotations of a part and moves the values of a property
	 * accordingly.
	 *
	 * @param partName
	 *        The qualified name of the part.
	 * @return Whether the stored model was changed.
	 */
	static boolean perform(MigrationContext context, Log log, PooledConnection connection, Document tlModel,
			String partName, Update update) throws Exception {
		QualifiedPartName name = TypedConfiguration.newConfigItem(QualifiedPartName.class);
		name.setName(partName);
		Util util = context.getSQLUtils();
		Module module = util.getTLModule(connection, TLContext.TRUNK_ID, name.getModuleName());
		Type owner = module == null ? null : util.getTLTypeOrNull(connection, module, name.getTypeName());
		TypePart part = owner == null ? null : util.getTLTypePart(connection, owner, name.getPartName());
		return perform(context, log, connection, part, tlModel, name, name, update);
	}

	/**
	 * Performs the given update of a property and moves its values accordingly.
	 *
	 * @param part
	 *        The updated property before the update.
	 * @param tlModel
	 *        The stored model, <code>null</code> if there is none.
	 * @param name
	 *        The name before the update.
	 * @param newName
	 *        The name after the update.
	 * @return Whether the stored model was changed.
	 */
	static boolean perform(MigrationContext context, Log log, PooledConnection connection, TypePart part,
			Document tlModel, QualifiedPartName name, QualifiedPartName newName, Update update) throws Exception {
		if (part == null || part.getKind() != TypePart.Kind.CLASS_PROPERTY
			|| !Objects.equals(part.getDefinition(), part.getID()) || context.getPersistentSchema() == null) {
			// The values belong to the definition, not to an override.
			return update.perform();
		}
		Set<TLID> types = context.getSQLUtils().getTransitiveSpecializations(connection, part.getOwner());
		String oldColumn = columnName(log, tlModel, name);
		boolean result = update.perform();
		String newColumn = columnName(log, tlModel, newName);

		new PropertyStorageRename(context, log, connection,
			TLModelUtil.qualifiedTypePartName(name.getModuleName(), name.getTypeName(), name.getPartName()), types)
			.rename(name.getPartName(), oldColumn, newName.getPartName(), newColumn);
		return result;
	}

	/**
	 * The column name in the {@link WithDBColumns} annotation of the given property.
	 */
	private static String columnName(Log log, Document tlModel, QualifiedPartName name) {
		if (tlModel == null) {
			return null;
		}
		Element part;
		try {
			Element module = MigrationUtils.getTLModuleOrFail(tlModel, name.getModuleName());
			part = MigrationUtils.getTLTypePartOrFail(log,
				MigrationUtils.getTLTypeOrFail(log, module, name.getTypeName()), name.getPartName());
		} catch (MigrationException ex) {
			// The stored model does not have the property.
			return null;
		}
		Element annotations = MigrationUtils.getModelPartAnnotations(log, part);
		if (annotations != null) {
			for (Element annotation : DOMUtil.elements(annotations)) {
				if (WithDBColumns.TAG_NAME.equals(annotation.getLocalName())
					&& annotation.hasAttribute(WithDBColumns.NAME)) {
					return annotation.getAttribute(WithDBColumns.NAME);
				}
			}
		}
		return null;
	}

	private void rename(String oldName, String oldColumn, String newName, String newColumn) throws SQLException {
		String requested = newColumn == null ? newName : newColumn;
		if (!requested.equals(oldColumn == null ? oldName : oldColumn)) {
			for (String owner : columnOwners(oldName, oldColumn)) {
				renameColumn(owner, contributes(owner, oldColumn) ? oldColumn : oldName, requested,
					newColumn != null);
				if (_log.hasErrors()) {
					return;
				}
			}
		}
		if (!oldName.equals(newName)) {
			renameFlexAttribute(AbstractFlexDataManager.FLEX_DATA_DB_NAME, oldName, newName);
			if (DBSchemaUtils.exists(_connection, AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME)) {
				renameFlexAttribute(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME, oldName, newName);
			}
		}
	}

	/** The tables defining the column that stores the property. */
	private Set<String> columnOwners(String name, String column) {
		Set<String> result = new LinkedHashSet<>();
		for (String table : _context.getPersistentSchema().getMetaObjects().getTypes().keySet()) {
			if (contributes(table, column) || contributes(table, name)) {
				result.add(table);
			}
		}
		return result;
	}

	private boolean contributes(String table, String column) {
		AttributeConfig attribute = column == null ? null : definition(table, column);
		return attribute != null && attribute.isContributed();
	}

	private AttributeConfig definition(String table, String column) {
		var type = ContributedAttributes.type(_context.getPersistentSchema(), table);
		return type == null ? null : ContributedAttributes.attribute(type, column);
	}

	/**
	 * Gives the column a new name, or moves the values to another column, if objects without the
	 * property use the column, too.
	 */
	private void renameColumn(String owner, String name, String newName, boolean explicitName) throws SQLException {
		if (name.equals(newName)) {
			return;
		}
		List<MOClass> tables = subTables(_context.getPersistentRepository(), owner);
		boolean used = false;
		boolean shared = false;
		boolean exists = false;
		for (MOClass table : tables) {
			String column = dbColumn(table, name).getDBName();
			SQLExpression hasValue = not(isNull(column(column)));
			used |= rowCount(table, and(hasValue, ofTypes(table))) > 0;
			shared |= rowCount(table, and(hasValue, not(ofTypes(table)))) > 0;
			exists |= table.getAttributeOrNull(newName) != null;
		}
		if (!used) {
			// The property is not stored in these tables, or has no values.
			return;
		}
		if (!shared && !exists) {
			AlterColumnProcessor.Config<?> config =
				TypedConfiguration.newConfigItem(AlterColumnProcessor.Config.class);
			config.setTable(owner);
			config.setColumn(name);
			config.setNewName(newName);
			config.setNewDbName(explicitName ? newName : null);
			new AlterColumnProcessor(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config)
				.doMigration(_context, _log, _connection);
			return;
		}

		if (!createColumn(owner, name, newName, explicitName)) {
			return;
		}
		for (MOClass table : subTables(_context.getPersistentRepository(), owner)) {
			String source = dbColumn(table, name).getDBName();
			String target = dbColumn(table, newName).getDBName();
			if (rowCount(table, and(ofTypes(table), not(isNull(column(source))), not(isNull(column(target))))) > 0) {
				_log.error("The values of the renamed property '" + _property + "' cannot be moved to the column '"
					+ target + "' of the table '" + dbName(table) + "', since the objects have values in this column.");
				return;
			}
			CompiledStatement move = query(update(
				table(dbName(table)),
				and(ofTypes(table), not(isNull(column(source)))),
				List.of(target, source),
				List.of(column(source), literalNull(dbColumn(table, name).getSQLType()))))
					.toSql(_connection.getSQLDialect());
			_log.info("Moved " + move.executeUpdate(_connection) + " values of the renamed property '" + _property
				+ "' from the column '" + source + "' to '" + target + "' of the table '" + dbName(table) + "'.");
		}
	}

	/**
	 * Creates the new column with the type of the existing one.
	 *
	 * @return Whether all tables have the column.
	 */
	private boolean createColumn(String owner, String name, String newName, boolean explicitName)
			throws SQLException {
		List<MOClass> missing = new ArrayList<>();
		for (MOClass table : subTables(_context.getPersistentRepository(), owner)) {
			MOAttribute target = table.getAttributeOrNull(newName);
			if (target == null) {
				missing.add(table);
				continue;
			}
			DBAttribute source = dbColumn(table, name);
			DBAttribute existing = target.getDbMapping()[0];
			if (existing.getSQLType() != source.getSQLType() || existing.isBinary() != source.isBinary()
				|| existing.getSQLSize() < source.getSQLSize()
				|| existing.getSQLPrecision() < source.getSQLPrecision()) {
				_log.error("The values of the renamed property '" + _property + "' cannot be moved to the column '"
					+ existing.getDBName() + "' of the table '" + dbName(table)
					+ "', since its type differs from the column '" + source.getDBName() + "'.");
				return false;
			}
		}
		if (missing.isEmpty()) {
			return true;
		}

		SchemaConfiguration schema = TypedConfiguration.copy(_context.getPersistentSchema());
		for (MOClass table : missing) {
			if (missing.stream().anyMatch(other -> other != table && table.isSubtypeOf(other))) {
				// Inherits the column.
				continue;
			}
			String definingTable = missing.size() == subTables(_context.getPersistentRepository(), owner).size()
				? owner : table.getName();
			var definition = ContributedAttributes.type(schema, definingTable);
			if (ContributedAttributes.attribute(definition, newName) == null) {
				AttributeConfig attribute = TypedConfiguration.copy(definition(owner, name));
				attribute.setAttributeName(newName);
				attribute.update(attribute.descriptor().getProperty(DOXMLConstants.DB_NAME_ATTRIBUTE),
					explicitName ? newName : null);
				definition.getAttributes().add(attribute);
			}
		}
		MORepository types;
		try {
			types = AlignTableLayoutProcessor.createRepository(_connection, schema,
				!_context.getKnowledgeBaseConfiguration().getDisableVersioning());
		} catch (ConfigurationException | DataObjectException ex) {
			throw new SQLException("Cannot create the types of the database schema.", ex);
		}
		for (MOClass table : missing) {
			DBAttribute column = dbColumn((MOClass) types.getTypeOrNull(table.getName()), newName);
			DBTable existing =
				DBSchemaUtils.extractTable(_connection, DBSchemaUtils.newDBSchema(), dbName(table));
			if (existing.getColumn(column.getDBName()) == null) {
				Map<DBAttribute, Object> added = new LinkedHashMap<>();
				added.put(column, null);
				AddMOAttributeProcessor.createColumns(_log, new SQLProcessor(_connection), dbName(table), added);
			}
		}
		if (_log.hasErrors()) {
			return false;
		}
		AddMOAttributeProcessor.updateStoredSchema(_log, _connection, schema);
		_context.reloadPersistentSchemaState();
		return !_log.hasErrors();
	}

	/** The concrete tables with the columns of the given one. */
	private static List<MOClass> subTables(MORepository types, String owner) {
		MetaObject ownerType = types.getTypeOrNull(owner);
		List<MOClass> result = new ArrayList<>();
		for (MetaObject type : types.getMetaObjects()) {
			if (type instanceof MOClass table && !table.isAbstract() && table.isSubtypeOf(ownerType)
				&& table.getAttributeOrNull(PersistentObject.TYPE_REF) instanceof MOReference) {
				result.add(table);
			}
		}
		return result;
	}

	/**
	 * Changes the name of the dynamic attribute of all objects that have the property.
	 */
	private void renameFlexAttribute(String flexTable, String name, String newName) throws SQLException {
		for (String tableName : flexTypes(flexTable, name)) {
			if (!(_context.getPersistentRepository().getTypeOrNull(tableName) instanceof MOClass table)
				|| !(table.getAttributeOrNull(PersistentObject.TYPE_REF) instanceof MOReference)) {
				continue;
			}
			SQLExpression ofObjects = and(
				eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME), literalString(tableName)),
				inSetSelect(column(AbstractFlexDataManager.IDENTIFIER_DBNAME),
					select(columns(columnDef(BasicTypes.IDENTIFIER_DB_NAME)), table(dbName(table)), ofTypes(table))));
			SQLExpression oldRows = and(attributeName(name), ofObjects);
			if (rowCount(flexTable, oldRows) == 0) {
				continue;
			}
			if (rowCount(flexTable, and(attributeName(newName), ofObjects)) > 0) {
				_log.error("The values of the renamed property '" + _property + "' cannot be moved in the table '"
					+ flexTable + "', since objects of the type '" + tableName
					+ "' already have values of an attribute '" + newName + "'. Obsolete values must be deleted before.");
				return;
			}
			int rows = query(update(table(flexTable), oldRows, List.of(AbstractFlexDataManager.ATTRIBUTE_DBNAME),
				List.of(literalString(newName)))).toSql(_connection.getSQLDialect()).executeUpdate(_connection);
			_log.info("Moved " + rows + " values of the renamed property '" + _property + "' of objects of the type '"
				+ tableName + "' to the name '" + newName + "' in the table '" + flexTable + "'.");
		}
	}

	private static SQLExpression attributeName(String name) {
		return eqSQL(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), literalString(name));
	}

	private List<String> flexTypes(String flexTable, String name) throws SQLException {
		CompiledStatement types = query(selectDistinct(columns(columnDef(AbstractFlexDataManager.TYPE_DBNAME)),
			table(flexTable), attributeName(name))).toSql(_connection.getSQLDialect());
		List<String> result = new ArrayList<>();
		try (ResultSet rows = types.executeQuery(_connection)) {
			while (rows.next()) {
				result.add(rows.getString(1));
			}
		}
		return result;
	}

	private SQLExpression ofTypes(MOClass table) {
		return inSet(column(((MOReference) table.getAttributeOrNull(PersistentObject.TYPE_REF))
			.getColumn(ReferencePart.name).getDBName()), _types, DBType.ID);
	}

	private long rowCount(MOClass table, SQLExpression condition) throws SQLException {
		return rowCount(dbName(table), condition);
	}

	private long rowCount(String table, SQLExpression condition) throws SQLException {
		CompiledStatement statement =
			query(select(columns(columnDef(count(literalInteger(1)), COUNT_ALIAS)),
				table(table), condition)).toSql(_connection.getSQLDialect());
		try (ResultSet result = statement.executeQuery(_connection)) {
			result.next();
			return result.getLong(1);
		}
	}

	private static String dbName(MOClass table) {
		return table.getDBMapping().getDBName();
	}

	private static DBAttribute dbColumn(MOClass table, String attribute) {
		return table.getAttributeOrNull(attribute).getDbMapping()[0];
	}

}
