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
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.top_logic.basic.Log;
import com.top_logic.basic.LongID;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationSchemaConstants;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLFactory;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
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
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.db2.migration.AlterColumnProcessor;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.knowledge.service.migration.DropColumnProcessor;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.processors.AddMOAttributeProcessor;
import com.top_logic.knowledge.service.migration.processors.AlignTableLayoutProcessor;
import com.top_logic.knowledge.service.migration.processors.SQLProcessor;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.WithStorageAttribute;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.impl.util.TLStructuredTypeColumns;
import com.top_logic.model.internal.PersistentModelPart;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.Module;
import com.top_logic.model.migration.data.QualifiedPartName;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;

/**
 * Adapts the stored values of a property, when a migration changes or deletes the property.
 *
 * <p>
 * The values are found under the {@link WithStorageAttribute#getStorageAttribute() storage attribute}
 * of the property, the column name of its {@link WithDBColumns} annotation, or its name. They are
 * either in a column derived from the model or in the tables of the dynamic attributes. A declared
 * column is not changed: it is part of the definition of the table.
 * </p>
 *
 * <p>
 * Only the values of objects that have the property are changed, i.e. instances of its owner and all
 * specializations. An unrelated type may have a property of the same name in the same table.
 * </p>
 */
class PropertyStorageMigration {

	private static final String PROPERTY_TABLE =
		SQLH.mangleDBName(ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE);

	private static final String COUNT_ALIAS = "cnt";

	private final MigrationContext _context;

	private final Log _log;

	private final PooledConnection _connection;

	private final Set<TLID> _types;

	private final String _property;

	PropertyStorageMigration(MigrationContext context, Log log, PooledConnection connection, String property,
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
	static boolean perform(MigrationContext context, Log log, PooledConnection connection, String partName,
			Update update) throws Exception {
		QualifiedPartName name = TypedConfiguration.newConfigItem(QualifiedPartName.class);
		name.setName(partName);
		Util util = context.getSQLUtils();
		Module module = util.getTLModule(connection, TLContext.TRUNK_ID, name.getModuleName());
		Type owner = module == null ? null : util.getTLTypeOrNull(connection, module, name.getTypeName());
		TypePart part = owner == null ? null : util.getTLTypePart(connection, owner, name.getPartName());
		return perform(context, log, connection, part, name, name, update);
	}

	/**
	 * Performs the given update of a property and moves its values accordingly.
	 *
	 * <p>
	 * If the property is moved to another type, the values of the objects that do not have the
	 * property anymore are deleted.
	 * </p>
	 *
	 * @param part
	 *        The updated property before the update.
	 * @param name
	 *        The name before the update.
	 * @param newName
	 *        The name after the update.
	 * @return Whether the stored model was changed.
	 */
	static boolean perform(MigrationContext context, Log log, PooledConnection connection, TypePart part,
			QualifiedPartName name, QualifiedPartName newName, Update update) throws Exception {
		if (!hasOwnValues(context, part)) {
			return update.perform();
		}
		Util util = context.getSQLUtils();
		Set<TLID> types = util.getTransitiveSpecializations(connection, part.getOwner());
		StorageName oldStorage = storageName(context, connection, part);
		boolean result = update.perform();
		StorageName newStorage = storageName(context, connection, part);

		String property = qualifiedName(name);
		if (!isSameType(name, newName)) {
			Set<TLID> newTypes =
				util.getTransitiveSpecializations(connection, util.getTLTypeOrFail(connection, newName));
			Set<TLID> lostTypes = new HashSet<>(types);
			lostTypes.removeAll(newTypes);
			types.retainAll(newTypes);
			if (!lostTypes.isEmpty()) {
				new PropertyStorageMigration(context, log, connection, property, lostTypes)
					.delete(part, oldStorage, false);
			}
		}

		if (oldStorage.explicit() == null && newStorage.explicit() == null) {
			new PropertyStorageMigration(context, log, connection, property, types)
				.rename(oldStorage.name(), oldStorage.column(), newStorage.name(), newStorage.column());
		}
		return result;
	}

	private static boolean isSameType(QualifiedPartName name, QualifiedPartName other) {
		return name.getModuleName().equals(other.getModuleName()) && name.getTypeName().equals(other.getTypeName());
	}

	/**
	 * Performs the given deletion of a property and deletes its values.
	 *
	 * @param part
	 *        The deleted property before the deletion.
	 * @param name
	 *        The name of the property.
	 * @return Whether the stored model was changed.
	 */
	static boolean delete(MigrationContext context, Log log, PooledConnection connection, TypePart part,
			QualifiedPartName name, Update deletion) throws Exception {
		if (!hasOwnValues(context, part)) {
			return deletion.perform();
		}
		Set<TLID> types = context.getSQLUtils().getTransitiveSpecializations(connection, part.getOwner());
		StorageName storage = storageName(context, connection, part);
		boolean result = deletion.perform();
		new PropertyStorageMigration(context, log, connection, qualifiedName(name), types).delete(part, storage, true);
		return result;
	}

	/**
	 * Whether the given part is a property that stores values.
	 *
	 * <p>
	 * The values belong to the definition, not to an override.
	 * </p>
	 */
	static boolean hasOwnValues(MigrationContext context, TypePart part) {
		return part != null && part.getKind() == TypePart.Kind.CLASS_PROPERTY
			&& Objects.equals(part.getDefinition(), part.getID()) && context.getPersistentSchema() != null;
	}

	static String qualifiedName(QualifiedPartName name) {
		return TLModelUtil.qualifiedTypePartName(name.getModuleName(), name.getTypeName(), name.getPartName());
	}

	/**
	 * The names under which the values of a property are stored.
	 *
	 * @param name
	 *        The name of the property.
	 * @param explicit
	 *        The {@link WithStorageAttribute#getStorageAttribute() storage attribute},
	 *        <code>null</code> if there is none.
	 * @param column
	 *        The {@link WithDBColumns#getName() column name}, <code>null</code> if there is none.
	 */
	record StorageName(String name, String explicit, String column) {

		static StorageName of(String name, String annotations) {
			if (StringServices.isEmpty(annotations)) {
				return new StorageName(name, null, null);
			}
			Element root = DOMUtil.parse(annotations).getDocumentElement();
			return new StorageName(name,
				attribute(root, TLStorage.TAG_NAME, TLStorage.class, WithStorageAttribute.STORAGE_ATTRIBUTE),
				attribute(root, WithDBColumns.TAG_NAME, WithDBColumns.class, WithDBColumns.NAME));
		}

		/**
		 * The value of the given attribute in the annotation or its direct contents.
		 *
		 * @implNote The annotations are not instantiated, since an annotation of a deleted property
		 *           may have a type that does not exist anymore.
		 */
		private static String attribute(Element root, String tag, Class<?> type, String attribute) {
			NodeList elements = root.getElementsByTagNameNS("*", "*");
			for (int n = 0; n < elements.getLength(); n++) {
				Element annotation = (Element) elements.item(n);
				if (!tag.equals(annotation.getLocalName()) && !type.getName().equals(annotation.getAttributeNS(
					ConfigurationSchemaConstants.CONFIG_NS, ConfigurationSchemaConstants.CONFIG_INTERFACE_ATTR))) {
					continue;
				}
				if (annotation.hasAttribute(attribute)) {
					return StringServices.nonEmpty(annotation.getAttribute(attribute));
				}
				for (Element content : DOMUtil.elements(annotation)) {
					if (content.hasAttribute(attribute)) {
						return StringServices.nonEmpty(content.getAttribute(attribute));
					}
				}
			}
			return null;
		}

		/** The name of the dynamic attribute. */
		String dynamicName() {
			return explicit == null ? name : explicit;
		}

		/** The name of the attribute in the given table. */
		String inTable(MOClass table) {
			return explicit == null && column != null && table.getAttributeOrNull(column) != null ? column
				: dynamicName();
		}

		/** Whether the property may be stored under the given name. */
		boolean matches(String storedName) {
			return storedName.equals(dynamicName()) || explicit == null && storedName.equals(column);
		}
	}

	static StorageName storageName(MigrationContext context, PooledConnection connection, TypePart part)
			throws SQLException {
		for (Property property : properties(context, connection, part.getBranch(),
			eqSQL(column(BasicTypes.IDENTIFIER_DB_NAME), literalID(part.getID())))) {
			return property.storage();
		}
		throw new SQLException("The property '" + part.getPartName() + "' does not exist.");
	}

	/** A property of the stored model. */
	private record Property(TLID id, TLID owner, TLID definition, StorageName storage) {
		// Pure data.
	}

	/** The current properties of all classes that fulfill the given condition. */
	private static List<Property> properties(MigrationContext context, PooledConnection connection, long branch,
			SQLExpression condition) throws SQLException {
		CompiledStatement select = query(select(
			columns(
				columnDef(BasicTypes.IDENTIFIER_DB_NAME),
				columnDef(Util.refID(ApplicationObjectUtil.META_ELEMENT_ATTR)),
				columnDef(Util.refID(TLStructuredTypePart.DEFINITION_ATTR)),
				columnDef(SQLH.mangleDBName(TLNamed.NAME)),
				columnDef(SQLH.mangleDBName(PersistentModelPart.ANNOTATIONS_MO_ATTRIBUTE))),
			table(PROPERTY_TABLE),
			and(
				context.hasBranchSupport() ? eqSQL(column(BasicTypes.BRANCH_DB_NAME), literalLong(branch)) : literalTrueLogical(),
				eqSQL(column(BasicTypes.REV_MAX_DB_NAME), literalLong(Revision.CURRENT_REV)),
				eqSQL(column(SQLH.mangleDBName(ApplicationObjectUtil.IMPLEMENTATION_NAME)),
					literalString(TLStructuredTypeColumns.CLASS_PROPERTY_IMPL)),
				condition))).toSql(connection.getSQLDialect());
		List<Property> result = new ArrayList<>();
		try (ResultSet rows = select.executeQuery(connection)) {
			while (rows.next()) {
				result.add(new Property(LongID.valueOf(rows.getLong(1)), LongID.valueOf(rows.getLong(2)),
					LongID.valueOf(rows.getLong(3)), StorageName.of(rows.getString(4), rows.getString(5))));
			}
		}
		return result;
	}

	/**
	 * Deletes the values of the objects.
	 *
	 * @param part
	 *        The deleted property. It may still exist for other objects.
	 * @param dropColumn
	 *        Whether to drop the column, if no other property uses it.
	 */
	private void delete(TypePart part, StorageName storage, boolean dropColumn) throws SQLException {
		for (String owner : columnOwners(storage.dynamicName(), storage.column())) {
			String column = contributes(owner, storage.column()) ? storage.column() : storage.dynamicName();
			deleteFromColumn(owner, column, otherTypes(part.getBranch(), column, Set.of(part.getID())), dropColumn);
			if (_log.hasErrors()) {
				return;
			}
		}

		PropertyStorageMigration deletion =
			withoutTypes(otherTypes(part.getBranch(), storage.dynamicName(), Set.of(part.getID())));
		deletion.deleteFlexAttribute(AbstractFlexDataManager.FLEX_DATA_DB_NAME, storage.dynamicName());
		if (DBSchemaUtils.exists(_connection, AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME)) {
			deletion.deleteFlexAttribute(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME, storage.dynamicName());
		}
	}

	/**
	 * Deletes the values of the objects from a column derived from the model.
	 *
	 * @param owner
	 *        The table defining the column.
	 * @param otherTypes
	 *        The types with another property in the column, see {@link #otherTypes(long, String, Set)}.
	 * @param dropColumn
	 *        Whether to drop the column, if there are no objects of the other types.
	 */
	void deleteFromColumn(String owner, String column, Set<TLID> otherTypes, boolean dropColumn)
			throws SQLException {
		PropertyStorageMigration others = withTypes(otherTypes);
		boolean shared = false;
		for (MOClass table : subTables(_context.getPersistentRepository(), owner)) {
			shared |= others.rowCount(table, others.ofTypes(table)) > 0;
		}
		if (dropColumn && !shared) {
			DropColumnProcessor.Config<?> config = TypedConfiguration.newConfigItem(DropColumnProcessor.Config.class);
			config.setTable(owner);
			config.setColumn(column);
			new DropColumnProcessor(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config)
				.doMigration(_context, _log, _connection);
			_context.reloadPersistentSchemaState();
		} else {
			withoutTypes(otherTypes).clearColumn(owner, column);
		}
	}

	/**
	 * The types with another property that is stored under the given name.
	 *
	 * @param excluded
	 *        The definitions of the properties that are not considered.
	 */
	Set<TLID> otherTypes(long branch, String storedName, Set<TLID> excluded) throws SQLException {
		Set<TLID> owners = new HashSet<>();
		for (Property property : properties(_context, _connection, branch, literalTrueLogical())) {
			if (!excluded.contains(property.definition()) && !excluded.contains(property.id())
				&& property.storage().matches(storedName)) {
				owners.add(property.owner());
			}
		}
		return _context.getSQLUtils().getTransitiveSpecializations(_connection, branch, owners);
	}

	private PropertyStorageMigration withTypes(Set<TLID> types) {
		return new PropertyStorageMigration(_context, _log, _connection, _property, types);
	}

	private PropertyStorageMigration withoutTypes(Set<TLID> types) {
		Set<TLID> remaining = new HashSet<>(_types);
		remaining.removeAll(types);
		return withTypes(remaining);
	}

	void clearColumn(String owner, String name) throws SQLException {
		for (MOClass table : subTables(_context.getPersistentRepository(), owner)) {
			DBAttribute[] columns = table.getAttributeOrNull(name).getDbMapping();
			int rows = query(update(
				table(dbName(table)),
				and(ofTypes(table), not(isNull(column(columns[0].getDBName())))),
				Arrays.stream(columns).map(DBAttribute::getDBName).toList(),
				Arrays.stream(columns).<SQLExpression> map(column -> literalNull(column.getSQLType())).toList()))
					.toSql(_connection.getSQLDialect()).executeUpdate(_connection);
			_log.info("Deleted " + rows + " values of the property '" + _property + "' from the column '"
				+ columns[0].getDBName() + "' of the table '" + dbName(table) + "'.");
		}
	}

	private void deleteFlexAttribute(String flexTable, String name) throws SQLException {
		for (MOClass table : flexTables(flexTable, name)) {
			int rows = query(SQLFactory.delete(table(flexTable),
				and(attributeName(name), ofObjects(table)))).toSql(_connection.getSQLDialect())
					.executeUpdate(_connection);
			_log.info("Deleted " + rows + " values of the property '" + _property + "' of objects of the type '"
				+ table.getName() + "' from the table '" + flexTable + "'.");
		}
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
	Set<String> columnOwners(String name, String column) {
		Set<String> result = new LinkedHashSet<>();
		for (String table : _context.getPersistentSchema().getMetaObjects().getTypes().keySet()) {
			if (contributes(table, column) || contributes(table, name)) {
				result.add(table);
			}
		}
		return result;
	}

	boolean contributes(String table, String column) {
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
		for (MOClass table : flexTables(flexTable, name)) {
			String tableName = table.getName();
			SQLExpression ofObjects = ofObjects(table);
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

	static SQLExpression attributeName(String name) {
		return eqSQL(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), literalString(name));
	}

	/** The tables of the objects with a dynamic attribute of the given name. */
	List<MOClass> flexTables(String flexTable, String name) throws SQLException {
		CompiledStatement types = query(selectDistinct(columns(columnDef(AbstractFlexDataManager.TYPE_DBNAME)),
			table(flexTable), attributeName(name))).toSql(_connection.getSQLDialect());
		MORepository repository = _context.getPersistentRepository();
		List<MOClass> result = new ArrayList<>();
		try (ResultSet rows = types.executeQuery(_connection)) {
			while (rows.next()) {
				if (repository.getTypeOrNull(rows.getString(1)) instanceof MOClass table
					&& table.getAttributeOrNull(PersistentObject.TYPE_REF) instanceof MOReference) {
					result.add(table);
				}
			}
		}
		return result;
	}

	/** The rows of a table of dynamic attributes that belong to the objects in the given table. */
	SQLExpression ofObjects(MOClass table) {
		return and(
			eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME), literalString(table.getName())),
			inSetSelect(column(AbstractFlexDataManager.IDENTIFIER_DBNAME),
				select(columns(columnDef(BasicTypes.IDENTIFIER_DB_NAME)), table(dbName(table)), ofTypes(table))));
	}

	SQLExpression ofTypes(MOClass table) {
		return inSet(column(((MOReference) table.getAttributeOrNull(PersistentObject.TYPE_REF))
			.getColumn(ReferencePart.name).getDBName()), _types, DBType.ID);
	}

	long rowCount(MOClass table, SQLExpression condition) throws SQLException {
		return rowCount(dbName(table), condition);
	}

	long rowCount(String table, SQLExpression condition) throws SQLException {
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
