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
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.sql.Batch;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLQuery.Parameter;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.model.migration.model.PropertyStorageMigration.StorageName;
import com.top_logic.element.model.migration.model.refactor.ColumnToColumnMove;
import com.top_logic.element.model.migration.model.refactor.FlexToColumnMove;
import com.top_logic.element.model.migration.model.refactor.ValuesToColumnsMove;
import com.top_logic.element.model.migration.model.refactor.ValuesToColumnsMove.SourceValue;
import com.top_logic.element.model.schema.LosslessColumn;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.util.TLPrimitiveColumns;
import com.top_logic.model.internal.PersistentType;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.QualifiedPartName;
import com.top_logic.model.migration.data.TypePart;
import com.top_logic.model.util.TLModelUtil;

/**
 * Conversion of the values of a property to the data type of another property.
 *
 * <p>
 * The converted values are written to the table of the dynamic attributes, and from there to the
 * column of the target property, if its table has one. A column derived from the model that does not
 * exist yet is created and filled after all processors.
 * </p>
 *
 * @see PropertyStorageMigration
 */
class PropertyConversion {

	private static final int BATCH_SIZE = 100;

	/** Number of values in the error message. */
	private static final int MAX_EXAMPLES = 5;

	/** Number of characters of a value in the error message. */
	private static final int MAX_EXAMPLE_LENGTH = 50;

	private static final String STORAGE_MAPPING_TAG = "config";

	/** {@link ValuesToColumnsMove.Target} for reading the values without moving them. */
	private static final ValuesToColumnsMove.Target NO_COLUMNS = new ValuesToColumnsMove.Target() {
		@Override
		public DBAttribute[] getColumns() {
			return new DBAttribute[0];
		}

		@Override
		public Object[] getColumnValues(Object value) {
			return new Object[0];
		}
	};

	/** One of the two properties. */
	private record StoredProperty(String name, TypePart part, StorageName storage, TLPrimitive type,
			boolean multiple) {
		// Pure data.
	}

	private final MigrationContext _context;

	private final Log _log;

	private final PooledConnection _connection;

	private final PropertyValueConversion _conversion;

	private final StoredProperty _source;

	private final StoredProperty _target;

	private final PropertyStorageMigration _storage;

	private final Set<TLID> _types;

	private long _converted;

	private long _failures;

	private final Set<String> _examples = new LinkedHashSet<>();

	/**
	 * Creates a {@link PropertyConversion}.
	 */
	PropertyConversion(MigrationContext context, Log log, PooledConnection connection, QualifiedPartName source,
			QualifiedPartName target, PropertyValueConversion conversion)
			throws SQLException, MigrationException, ConfigurationException {
		_context = context;
		_log = log;
		_connection = connection;
		_conversion = conversion;
		_source = property(source);
		_target = property(target);

		Util util = context.getSQLUtils();
		_types = util.getTransitiveSpecializations(connection, _source.part().getOwner());
		Set<TLID> lostTypes = new HashSet<>(_types);
		_types.retainAll(util.getTransitiveSpecializations(connection, _target.part().getOwner()));
		lostTypes.removeAll(_types);
		if (!lostTypes.isEmpty()) {
			log.info("The values of the property '" + _source.name() + "' are not converted for the objects without the"
				+ " property '" + _target.name() + "'.", Log.WARN);
		}
		_storage = new PropertyStorageMigration(context, log, connection, _source.name(), _types);
	}

	private StoredProperty property(QualifiedPartName name)
			throws SQLException, MigrationException, ConfigurationException {
		String qualifiedName = PropertyStorageMigration.qualifiedName(name);
		TypePart part = _context.getSQLUtils().getTLTypePartOrFail(_connection, name);
		if (!PropertyStorageMigration.hasOwnValues(_context, part)) {
			throw new MigrationException("'" + qualifiedName
				+ "' has no own values. Only a property that does not override another one can be converted.");
		}
		TLID typeId;
		boolean multiple;
		try (ResultSet row = current(ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE, part.getBranch(), part.getID(),
			Util.refID(TLStructuredTypePart.TYPE_ATTR), SQLH.mangleDBName(TLStructuredTypePart.MULTIPLE_ATTR))) {
			row.next();
			typeId = IdentifierUtil.getId(row, 1);
			multiple = row.getBoolean(2);
		}
		TLPrimitive type = dataType(part.getBranch(), typeId);
		if (type == null) {
			throw new MigrationException("The property '" + qualifiedName + "' has no data type.");
		}
		return new StoredProperty(qualifiedName, part,
			PropertyStorageMigration.storageName(_context, _connection, part), type, multiple);
	}

	/**
	 * The data type with the given identifier.
	 *
	 * @return <code>null</code>, if there is no such data type.
	 */
	private TLPrimitive dataType(long branch, TLID id) throws SQLException, ConfigurationException {
		String name;
		TLID moduleId;
		TLPrimitive.Kind kind;
		DBType dbType;
		Integer size;
		Integer precision;
		boolean binary;
		String mapping;
		try (ResultSet row = current(TLPrimitiveColumns.OBJECT_TYPE, branch, id,
			SQLH.mangleDBName(TLNamed.NAME),
			Util.refID(PersistentType.MODULE_REF),
			SQLH.mangleDBName(TLPrimitiveColumns.KIND_ATTR),
			SQLH.mangleDBName(TLPrimitiveColumns.DB_TYPE_ATTR),
			SQLH.mangleDBName(TLPrimitiveColumns.DB_SIZE_ATTR),
			SQLH.mangleDBName(TLPrimitiveColumns.DB_PRECISION_ATTR),
			SQLH.mangleDBName(TLPrimitiveColumns.BINARY_ATTR),
			SQLH.mangleDBName(TLPrimitiveColumns.STORAGE_MAPPING))) {
			if (!row.next()) {
				return null;
			}
			name = row.getString(1);
			moduleId = IdentifierUtil.getId(row, 2);
			kind = ConfigUtil.getEnum(TLPrimitive.Kind.class, row.getString(3));
			dbType = ConfigUtil.getEnum(DBType.class, row.getString(4));
			size = (Integer) _connection.getSQLDialect().mapToJava(row, 5, DBType.INT);
			precision = (Integer) _connection.getSQLDialect().mapToJava(row, 6, DBType.INT);
			binary = row.getBoolean(7);
			mapping = (String) _connection.getSQLDialect().mapToJava(row, 8, DBType.CLOB);
		}
		String moduleName;
		try (ResultSet row = current(ApplicationObjectUtil.MODULE_OBJECT_TYPE, branch, moduleId,
			SQLH.mangleDBName(ApplicationObjectUtil.MODULE_NAME_ATTR))) {
			row.next();
			moduleName = row.getString(1);
		}

		@SuppressWarnings("unchecked")
		PolymorphicConfiguration<StorageMapping<?>> mappingConfig = TypedConfiguration.parse(STORAGE_MAPPING_TAG,
			PolymorphicConfiguration.class, CharacterContents.newContent(mapping));
		TLModule module = TLModelUtil.addModule(new TLModelImpl(), moduleName);
		TLPrimitive result = TLModelUtil.addDatatype(module, module, name, kind,
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(mappingConfig));
		result.setDBType(dbType);
		result.setDBSize(size);
		result.setDBPrecision(precision);
		result.setBinary(Boolean.valueOf(binary));
		return result;
	}

	/** Selects the given columns of the current version of a model element. */
	private ResultSet current(String table, long branch, TLID id, String... columnNames) throws SQLException {
		return query(select(
			Arrays.stream(columnNames).map(name -> columnDef(name)).toList(),
			table(SQLH.mangleDBName(table)),
			and(
				_context.hasBranchSupport() ? eqSQL(column(BasicTypes.BRANCH_DB_NAME), literalLong(branch))
					: literalTrueLogical(),
				eqSQL(column(BasicTypes.REV_MAX_DB_NAME), literalLong(Revision.CURRENT_REV)),
				eqSQL(column(BasicTypes.IDENTIFIER_DB_NAME), literalID(id))))).toSql(_connection.getSQLDialect())
					.executeQuery(_connection);
	}

	/**
	 * Converts all values.
	 */
	void perform() throws Exception {
		String sourceName = _source.storage().dynamicName();
		String targetName = _target.storage().dynamicName();
		Set<String> dynamicTables = new HashSet<>();
		for (MOClass table : _storage.flexTables(AbstractFlexDataManager.FLEX_DATA_DB_NAME, sourceName)) {
			dynamicTables.add(table.getName());
		}

		// The columns that contain the values of both properties.
		Set<String> sameColumns = new LinkedHashSet<>();
		List<String> convertedTables = new ArrayList<>();
		for (MOClass table : tables()) {
			String sourceColumn = columnOf(_source, table);
			String targetColumn = columnOf(_target, table);
			boolean sameColumn = sourceColumn != null && sourceColumn.equals(targetColumn);
			boolean sameDynamicName = sourceColumn == null && sourceName.equals(targetName);
			if (sourceColumn == null && !dynamicTables.contains(table.getName())) {
				continue;
			}
			if (!sameColumn && !sameDynamicName && hasTargetValues(table, targetColumn, targetName)) {
				_log.error("The values of the property '" + _source.name() + "' cannot be converted, since objects in the"
					+ " table '" + table.getName() + "' already have values of the property '" + _target.name() + "'.");
				return;
			}
			ValuesToColumnsMove values = sourceColumn == null
				? new FlexToColumnMove(_context, _log, _connection, table, AbstractFlexDataManager.FLEX_DATA_DB_NAME,
					FlexToColumnMove.flexDataReader(_connection.getSQLDialect()), Set.of(sourceName),
					(type, attribute) -> NO_COLUMNS)
				: new ColumnToColumnMove(_context, _log, _connection, table, sourceColumn, NO_COLUMNS);
			values.setTypes(_types);
			try (Writer writer = new Writer(table, targetName, sameDynamicName)) {
				writer.convert(values);
			}
			convertedTables.add(table.getName());
			if (sameColumn) {
				sameColumns.add(sourceColumn);
			}
		}
		countBinaryValues(sourceName);
		if (_failures > 0) {
			_log.error(_failures + " values of the property '" + _source.name()
				+ "' cannot be converted to the data type '" + TLModelUtil.qualifiedName(_target.type())
				+ "' of the property '" + _target.name() + "', for example: " + String.join(", ", _examples) + ".");
			return;
		}

		for (String column : sameColumns) {
			deleteFromColumn(column);
			if (_log.hasErrors()) {
				return;
			}
		}
		for (String table : convertedTables) {
			moveToColumn((MOClass) _context.getPersistentRepository().getTypeOrNull(table), targetName);
		}
		_log.info("Converted " + _converted + " values of the property '" + _source.name() + "' to the property '"
			+ _target.name() + "'.");
	}

	/** The concrete tables with typed objects. */
	private List<MOClass> tables() {
		List<MOClass> result = new ArrayList<>();
		for (MetaObject type : _context.getPersistentRepository().getMetaObjects()) {
			if (type instanceof MOClass table && !table.isAbstract()
				&& table.getAttributeOrNull(PersistentObject.TYPE_REF) instanceof MOReference) {
				result.add(table);
			}
		}
		return result;
	}

	/**
	 * The name of the attribute of the table that stores the property.
	 *
	 * @return <code>null</code>, if the property is stored as dynamic attribute.
	 */
	private static String columnOf(StoredProperty property, MOClass table) {
		String name = property.storage().inTable(table);
		MOAttribute attribute = table.getAttributeOrNull(name);
		return attribute == null || attribute instanceof MOReference || attribute.getDbMapping().length != 1 ? null
			: name;
	}

	private boolean hasTargetValues(MOClass table, String column, String name) throws SQLException {
		if (column != null) {
			MOAttribute attribute = table.getAttributeOrNull(column);
			// A mandatory column has a value in each row.
			return !attribute.isMandatory() && _storage.rowCount(table, and(_storage.ofTypes(table),
				not(isNull(column(attribute.getDbMapping()[0].getDBName()))))) > 0;
		}
		return _storage.rowCount(AbstractFlexDataManager.FLEX_DATA_DB_NAME,
			and(PropertyStorageMigration.attributeName(name), _storage.ofObjects(table))) > 0;
	}

	private void countBinaryValues(String name) throws SQLException {
		String binaryTable = AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME;
		if (!DBSchemaUtils.exists(_connection, binaryTable)) {
			return;
		}
		for (MOClass table : _storage.flexTables(binaryTable, name)) {
			long count = _storage.rowCount(binaryTable,
				and(PropertyStorageMigration.attributeName(name), _storage.ofObjects(table)));
			if (count > 0) {
				_failures += count;
				addExample("binary data in the table '" + binaryTable + "'");
			}
		}
	}

	/**
	 * Removes the old values from a column that is also used by the target property.
	 */
	private void deleteFromColumn(String column) throws SQLException {
		StorageName storage = _source.storage();
		Set<TLID> otherTypes = _storage.otherTypes(_source.part().getBranch(), column,
			Set.of(_source.part().getID(), _target.part().getID()));
		Set<String> owners = _storage.columnOwners(storage.dynamicName(), storage.column());
		for (String owner : owners) {
			if (_storage.contributes(owner, column)) {
				// The column is created again with the type of the target property.
				_storage.deleteFromColumn(owner, column, otherTypes, true);
			}
		}
		for (MOClass table : tables()) {
			if (columnOf(_target, table) != null && column.equals(columnOf(_target, table))) {
				_storage.clearColumn(table.getName(), column);
			}
		}
	}

	private void moveToColumn(MOClass table, String name) throws Exception {
		String column = columnOf(_target, table);
		if (column == null) {
			return;
		}
		LosslessColumn target = new LosslessColumn(table.getAttributeOrNull(column).getDbMapping()[0]);
		FlexToColumnMove move =
			new FlexToColumnMove(_context, _log, _connection, table, AbstractFlexDataManager.FLEX_DATA_DB_NAME,
				FlexToColumnMove.flexDataReader(_connection.getSQLDialect()), Set.of(name),
				(type, attribute) -> target);
		move.setTypes(_types);
		move.move();
	}

	/**
	 * Converts the stored value.
	 *
	 * @return The value to store for the target property, <code>null</code> for no value.
	 */
	private Object convert(Object storedValue) {
		StorageMapping<?> sourceMapping = _source.type().getStorageMapping();
		Collection<?> values;
		if (_source.multiple()) {
			values = PrimitiveStorage.fromJson(true, sourceMapping, (String) storedValue);
		} else {
			Object stored = storedValue instanceof Character ? storedValue.toString() : storedValue;
			values = Collections.singletonList(sourceMapping.getBusinessObject(stored));
		}

		StorageMapping<?> targetMapping = _target.type().getStorageMapping();
		List<Object> result = new ArrayList<>();
		for (Object value : values) {
			Object converted = value == null ? null : _conversion.convert(_source.type(), _target.type(), value);
			if (!targetMapping.isCompatible(converted)) {
				throw new IllegalArgumentException("the result of the conversion has the type '"
					+ converted.getClass().getName() + "' instead of '" + targetMapping.getApplicationType().getName()
					+ "'");
			}
			if (converted != null || _source.multiple() && value == null) {
				result.add(converted);
			}
		}
		if (_target.multiple()) {
			return result.isEmpty() && !_source.multiple() ? null
				: PrimitiveStorage.toJson(_target.name(), targetMapping, result);
		}
		if (result.size() > 1) {
			throw new IllegalArgumentException("the property '" + _target.name() + "' has a single value");
		}
		return result.isEmpty() || result.get(0) == null ? null : targetMapping.getStorageObject(result.get(0));
	}

	private void addFailure(Object storedValue, RuntimeException problem) {
		_failures++;
		if (_examples.size() >= MAX_EXAMPLES) {
			return;
		}
		Class<?> type = _source.type().getStorageMapping().getApplicationType();
		String value;
		if (type == String.class || type == Boolean.class || type.isPrimitive()
			|| Number.class.isAssignableFrom(type) || Date.class.isAssignableFrom(type)) {
			value = String.valueOf(storedValue);
			if (value.length() > MAX_EXAMPLE_LENGTH) {
				value = value.substring(0, MAX_EXAMPLE_LENGTH) + "...";
			}
		} else {
			// The stored value may be confidential.
			value = type.getName();
		}
		String reason = problem.getMessage() == null ? problem.toString() : problem.getMessage();
		addExample("'" + value + "' (" + reason + ")");
	}

	private void addExample(String example) {
		if (_examples.size() < MAX_EXAMPLES) {
			_examples.add(example);
		}
	}

	/**
	 * Writes the converted values of the objects in a table to the table of the dynamic attributes.
	 */
	private class Writer implements AutoCloseable {

		private static final int DATA_TYPE = 6;

		private static final int COLUMNS = 11;

		private final String _table;

		private final String _name;

		private final Batch _insert;

		private final Batch _delete;

		private final int _batchSize =
			Math.min(BATCH_SIZE, _connection.getSQLDialect().getMaxBatchSize(COLUMNS));

		private int _inserts;

		private int _deletes;

		/** The value that is not written yet, since the following revisions may have the same one. */
		private SourceValue _pending;

		private Object _pendingValue;

		private long _pendingRevMax;

		/**
		 * Creates a {@link Writer}.
		 *
		 * @param replace
		 *        Whether to delete the source values.
		 */
		Writer(MOClass table, String name, boolean replace) throws SQLException {
			_table = table.getName();
			_name = name;
			_insert = insertStatement().createBatch(_connection);
			_delete = replace ? deleteStatement().createBatch(_connection) : null;
		}

		private CompiledStatement insertStatement() throws SQLException {
			Map<String, DBType> columns = new LinkedHashMap<>();
			columns.put(AbstractFlexDataManager.TYPE_DBNAME, DBType.STRING);
			columns.put(AbstractFlexDataManager.IDENTIFIER_DBNAME, DBType.ID);
			columns.put(BasicTypes.REV_MAX_DB_NAME, DBType.LONG);
			columns.put(AbstractFlexDataManager.ATTRIBUTE_DBNAME, DBType.STRING);
			columns.put(BasicTypes.REV_MIN_DB_NAME, DBType.LONG);
			columns.put(AbstractFlexDataManager.DATA_TYPE_DBNAME, DBType.BYTE);
			columns.put(AbstractFlexDataManager.LONG_DATA_DBNAME, DBType.LONG);
			columns.put(AbstractFlexDataManager.DOUBLE_DATA_DBNAME, DBType.DOUBLE);
			columns.put(AbstractFlexDataManager.VARCHAR_DATA_DBNAME, DBType.STRING);
			columns.put(AbstractFlexDataManager.CLOB_DATA_DBNAME, DBType.CLOB);

			List<Parameter> parameters = new ArrayList<>();
			List<String> names = new ArrayList<>();
			List<SQLExpression> values = new ArrayList<>();
			parameters.add(_context.getSQLUtils().branchParamDef());
			if (_context.hasBranchSupport()) {
				names.add(AbstractFlexDataManager.BRANCH_DBNAME);
				values.add(_context.getSQLUtils().branchParamOrNull());
			}
			columns.forEach((name, type) -> {
				parameters.add(parameterDef(type, name));
				names.add(name);
				values.add(parameter(type, name));
			});
			return query(parameters, insert(table(AbstractFlexDataManager.FLEX_DATA_DB_NAME), names, values))
				.toSql(_connection.getSQLDialect());
		}

		private CompiledStatement deleteStatement() throws SQLException {
			return query(
				parameters(
					_context.getSQLUtils().branchParamDef(),
					parameterDef(DBType.ID, AbstractFlexDataManager.IDENTIFIER_DBNAME),
					parameterDef(DBType.LONG, BasicTypes.REV_MAX_DB_NAME)),
				delete(table(AbstractFlexDataManager.FLEX_DATA_DB_NAME),
					and(
						_context.getSQLUtils().eqBranch(),
						eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME), literalString(_table)),
						PropertyStorageMigration.attributeName(_name),
						eqSQL(column(AbstractFlexDataManager.IDENTIFIER_DBNAME),
							parameter(DBType.ID, AbstractFlexDataManager.IDENTIFIER_DBNAME)),
						eqSQL(column(BasicTypes.REV_MAX_DB_NAME),
							parameter(DBType.LONG, BasicTypes.REV_MAX_DB_NAME)))))
								.toSql(_connection.getSQLDialect());
		}

		void convert(ValuesToColumnsMove values) throws SQLException {
			SQLException[] problem = { null };
			values.visit((value, type, target) -> {
				if (problem[0] != null) {
					return;
				}
				try {
					convert(value);
				} catch (SQLException ex) {
					problem[0] = ex;
				}
			});
			if (problem[0] != null) {
				throw problem[0];
			}
			writePending();
			flush();
		}

		private void convert(SourceValue value) throws SQLException {
			Object result;
			try {
				result = value.getValue() == null ? null : PropertyConversion.this.convert(value.getValue());
			} catch (RuntimeException ex) {
				addFailure(value.getValue(), ex);
				return;
			}
			if (_failures > 0) {
				// Nothing is stored, only the remaining problems are collected.
				return;
			}
			_converted++;
			if (_delete != null) {
				_delete.addBatch(Long.valueOf(value.getBranch()), value.getId(), Long.valueOf(value.getRevMax()));
				if (++_deletes >= _batchSize) {
					flushDeletes();
				}
			}
			if (_pending != null && _pending.getId().equals(value.getId()) && _pending.getBranch() == value.getBranch()
				&& _pendingRevMax + 1 == value.getRevMin() && _pendingValue.equals(result)) {
				_pendingRevMax = value.getRevMax();
				return;
			}
			writePending();
			if (result != null) {
				_pending = value;
				_pendingValue = result;
				_pendingRevMax = value.getRevMax();
			}
		}

		private void writePending() throws SQLException {
			if (_pending == null) {
				return;
			}
			Object[] arguments = new Object[COLUMNS];
			arguments[0] = Long.valueOf(_pending.getBranch());
			arguments[1] = _table;
			arguments[2] = _pending.getId();
			arguments[3] = Long.valueOf(_pendingRevMax);
			arguments[4] = _name;
			arguments[5] = Long.valueOf(_pending.getRevMin());
			AbstractFlexDataManager.setData(_pending.getRevMin(), arguments, _pendingValue, DATA_TYPE, DATA_TYPE + 1,
				DATA_TYPE + 2, DATA_TYPE + 3, DATA_TYPE + 4);
			_insert.addBatch(arguments);
			_pending = null;
			if (++_inserts >= _batchSize) {
				flush();
			}
		}

		private void flush() throws SQLException {
			// The key of a new value may be the one of a deleted value.
			flushDeletes();
			if (_inserts > 0) {
				_insert.executeBatch();
				_inserts = 0;
			}
		}

		private void flushDeletes() throws SQLException {
			if (_deletes > 0) {
				_delete.executeBatch();
				_deletes = 0;
			}
		}

		@Override
		public void close() throws SQLException {
			try {
				_insert.close();
			} finally {
				if (_delete != null) {
					_delete.close();
				}
			}
		}

	}

}
