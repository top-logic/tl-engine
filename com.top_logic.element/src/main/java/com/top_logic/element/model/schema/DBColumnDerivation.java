/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.basic.Log;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.IndexConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.MetaObjectName;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.dob.schema.config.ReferenceAttributeConfig;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.dob.xml.DOXMLConstants;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.meta.kbbased.storage.StorageAttributeName;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.element.model.schema.InlineReferenceDerivation.InlineColumn;
import com.top_logic.element.model.schema.InlineReferenceDerivation.Retained;
import com.top_logic.knowledge.objects.meta.DefaultMOFactory;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences.InlineReference;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.access.WithStorageAttribute;
import com.top_logic.model.annotate.TLSize;
import com.top_logic.model.annotate.util.DBColumnRequests;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.config.annotation.TableName;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.config.annotation.WithDBIndex;
import com.top_logic.model.util.TLModelUtil;

/**
 * Derivation of table columns from the {@link WithDBColumns} annotations of a model, and of indexes
 * from its {@link WithDBIndex} annotations.
 *
 * <p>
 * Each table with objects of concrete types gets a nullable column for each property that requests
 * one, for all types stored in the table. A column that several properties use has the largest size
 * that one of them needs. A column that a super table has is not repeated.
 * </p>
 *
 * <p>
 * Only a property whose value is stored by a {@link ColumnStorage} gets a column. Its type is the
 * column type of the {@link TLPrimitive data type}. The size of a text column is the upper bound of
 * the {@link TLSize} annotation of the property, or without an upper bound the size of the data
 * type. Multiple values are stored as one text of unlimited length, their column is a
 * {@link DBType#CLOB}. A binary value has no derived column: a column would copy its content to
 * each version of the row.
 * </p>
 *
 * <p>
 * The columns of references are described at {@link InlineReferenceDerivation}, the indexes for the
 * columns at {@link DBIndexDerivation}.
 * </p>
 */
public class DBColumnDerivation {

	private static final Pattern COLUMN_NAME = Pattern.compile(WithDBColumns.NAME_PATTERN);

	private static final Pattern TABLE_NAME = Pattern.compile(MetaObjectName.OBJECT_NAME_REXEXP_PATTERN);

	static final String ANNOTATION = "<" + WithDBColumns.TAG_NAME + ">";

	/**
	 * The type of a column.
	 *
	 * @param valueType
	 *        The type of the stored values.
	 * @param size
	 *        See {@link DBAttribute#getSQLSize()}, <code>null</code> for the default.
	 * @param precision
	 *        See {@link DBAttribute#getSQLPrecision()}, <code>null</code> for the default.
	 * @param binary
	 *        See {@link DBAttribute#isBinary()}, <code>null</code> for the default.
	 */
	record ColumnType(MetaObject valueType, DBType dbType, Integer size, Integer precision, Boolean binary) {

		/**
		 * The type of the column defined by the given attribute.
		 */
		static ColumnType of(PrimitiveAttributeConfig attribute) {
			DBType dbType = attribute.getDBType();
			if (dbType == null && attribute.getValueType() instanceof MOPrimitive primitive) {
				dbType = primitive.getDefaultSQLType();
			}
			return new ColumnType(attribute.getValueType(), dbType, attribute.getDBSize(), attribute.getDBPrecision(),
				attribute.isBinary());
		}

		boolean matches(ColumnType other) {
			return valueType() == other.valueType() && dbType() == other.dbType()
				&& Objects.equals(precision(), other.precision())
				&& Boolean.TRUE.equals(binary()) == Boolean.TRUE.equals(other.binary());
		}

		@Override
		public String toString() {
			return dbType().getExternalName() + (precision() == null ? "" : ", precision " + precision())
				+ (Boolean.TRUE.equals(binary()) ? ", binary" : "");
		}
	}

	/**
	 * A property storing its value in an attribute of a table.
	 *
	 * @param requested
	 *        Whether the property requests the column for objects of some type in the table.
	 * @param explicitName
	 *        Whether the {@link Column#_name} is the name of the column in the database.
	 */
	private record Usage(TLStructuredTypePart property, ColumnType type, boolean requested, boolean explicitName) {
		// Pure data.
	}

	/**
	 * The usages of an attribute of a table.
	 */
	private static class Column {

		final String _name;

		final List<Usage> _usages = new ArrayList<>();

		Column(String name) {
			_name = name;
		}

		boolean isRequested() {
			return _usages.stream().anyMatch(Usage::requested);
		}

		/** A property requesting the column. */
		TLStructuredTypePart property() {
			return _usages.stream().filter(Usage::requested).findFirst().get().property();
		}

		boolean hasExplicitName() {
			return _usages.stream().anyMatch(Usage::explicitName);
		}

		/** The size for all usages, <code>null</code> for the default. */
		Integer size() {
			return _usages.stream().map(usage -> usage.type().size()).filter(Objects::nonNull)
				.max(Comparator.naturalOrder()).orElse(null);
		}
	}

	/**
	 * A table that stores objects of concrete types.
	 */
	static class Table {

		final String _name;

		/** The declaration, or the one of the super table for a table without declaration. */
		final MOClass _declaration;

		final boolean _declared;

		final List<TLClass> _types = new ArrayList<>();

		/** All attributes with a property, by name. */
		final Map<String, Column> _columns = new TreeMap<>();

		/** The columns that are added to this table. */
		final Map<String, Column> _derived = new TreeMap<>();

		/** The attributes for references that are added to this table. */
		final Map<String, InlineColumn> _inlineColumns = new TreeMap<>();

		/** A property for each name under which a value is stored. */
		final Map<String, TLStructuredTypePart> _propertyNames = new TreeMap<>();

		Table(String name, MOClass declaration, boolean declared) {
			_name = name;
			_declaration = declaration;
			_declared = declared;
		}
	}

	private final Log _log;

	private final TLModel _model;

	private final SchemaConfiguration _schema;

	private final MORepository _repository;

	private final DBHelper _dialect;

	private final Collection<DBHelper> _otherDialects;

	private final Map<String, Table> _tables = new TreeMap<>();

	private final Map<TLStructuredTypePart, ColumnType> _columnTypes = new HashMap<>();

	private final InlineReferenceDerivation _references;

	private DBColumnDerivation(Log log, TLModel model, SchemaConfiguration schema, DBHelper dialect,
			Collection<DBHelper> otherDialects, Map<String, Retained> retained) {
		_log = log;
		_model = model;
		_schema = schema;
		_repository = resolve(schema);
		_dialect = dialect;
		_otherDialects = otherDialects;
		_references = new InlineReferenceDerivation(this, _repository, retained);
	}

	/**
	 * Computes the columns and indexes requested by the given model that the given schema does not
	 * declare.
	 *
	 * @param log
	 *        The {@link Log} to report errors and annotations without effect to.
	 * @param model
	 *        The model with the {@link WithDBColumns} annotations.
	 * @param schema
	 *        The declared tables. The schema is not modified.
	 * @param dialect
	 *        The database to check the length of names for, <code>null</code> to skip the check.
	 * @return For each table with derived columns or indexes, a definition with these parts only. The
	 *         definition of a table that is not declared is complete.
	 *
	 * @see #addTo(SchemaConfiguration, Collection)
	 */
	public static List<MetaObjectConfig> derive(Log log, TLModel model, SchemaConfiguration schema, DBHelper dialect) {
		return derive(log, model, schema, dialect, List.of());
	}

	/**
	 * Computes the columns and indexes requested by the given model, and warns about indexes that
	 * other databases do not support.
	 *
	 * @param otherDialects
	 *        The databases that the application may use instead of the given one.
	 *
	 * @see #derive(Log, TLModel, SchemaConfiguration, DBHelper)
	 */
	static List<MetaObjectConfig> derive(Log log, TLModel model, SchemaConfiguration schema, DBHelper dialect,
			Collection<DBHelper> otherDialects) {
		return new DBColumnDerivation(log, model, schema, dialect, otherDialects, Map.of()).derive();
	}

	/**
	 * Computes the columns requested by the given model, and those of references that are stored in
	 * columns without being requested any longer.
	 *
	 * @param retained
	 *        The columns of these references by the qualified name of the reference.
	 *
	 * @see #derive(Log, TLModel, SchemaConfiguration, DBHelper)
	 */
	static List<MetaObjectConfig> derive(Log log, TLModel model, SchemaConfiguration schema, DBHelper dialect,
			Map<String, Retained> retained) {
		return new DBColumnDerivation(log, model, schema, dialect, List.of(), retained).derive();
	}

	/**
	 * Adds the given derived definitions to the given schema.
	 *
	 * @param schema
	 *        The schema to modify.
	 * @param derived
	 *        The result of {@link #derive(Log, TLModel, SchemaConfiguration, DBHelper)} for the
	 *        given schema.
	 */
	public static void addTo(SchemaConfiguration schema, Collection<? extends MetaObjectConfig> derived) {
		Map<String, MetaObjectName> types = schema.getMetaObjects().getTypes();
		for (MetaObjectConfig table : derived) {
			MetaObjectConfig copy = TypedConfiguration.copy(table);
			if (types.get(table.getObjectName()) instanceof MetaObjectConfig declared) {
				List<AttributeConfig> columns = new ArrayList<>(copy.getAttributes());
				copy.getAttributes().clear();
				declared.getAttributes().addAll(columns);
				List<IndexConfig> indexes = new ArrayList<>(copy.getIndex());
				copy.getIndex().clear();
				declared.getIndex().addAll(indexes);
				List<InlineReference> references = new ArrayList<>(ContributedAttributes.references(copy));
				for (InlineReference reference : references) {
					if (ContributedAttributes.reference(declared, reference.getName()) == null) {
						ContributedAttributes.addReference(declared, TypedConfiguration.copy(reference));
					}
				}
			} else {
				types.put(copy.getObjectName(), copy);
			}
		}
		ContributedAttributes.completeKeyAttributes(schema);
	}

	/**
	 * The tables of the given schema.
	 */
	static MORepository resolve(SchemaConfiguration schema) {
		SchemaConfiguration copy = TypedConfiguration.copy(schema);
		if (copy.getBranchLast() == null) {
			// The order of the columns in the indexes is not relevant here.
			copy.setBranchLast(Boolean.valueOf(SchemaConfiguration.DEFAULT_BRANCH_LAST_ATTRIBUTE));
		}
		SchemaSetup setup = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(copy);
		return setup.createMORepository(null, DefaultMOFactory.INSTANCE);
	}

	private List<MetaObjectConfig> derive() {
		List<TLStructuredType> types = new ArrayList<>();
		for (TLModule module : _model.getModules()) {
			for (TLType type : module.getTypes()) {
				checkTypeAnnotation(type);
				if (type instanceof TLStructuredType structuredType) {
					types.add(structuredType);
				}
			}
		}
		for (TLStructuredType type : types) {
			for (TLStructuredTypePart part : type.getLocalParts()) {
				checkPartAnnotation(part);
			}
		}
		if (_log.hasErrors()) {
			return Collections.emptyList();
		}

		for (TLStructuredType type : types) {
			if (type instanceof TLClass classType && !classType.isAbstract()) {
				addType(classType);
				_references.addType(classType, TLAnnotations.getTable(classType));
			}
		}
		_references.checkOwners();
		for (String table : _references.tables()) {
			_tables.computeIfAbsent(table, this::createTable);
		}
		warnGenericTable(types);

		List<Table> tables = new ArrayList<>(_tables.values());
		// A table must be processed after its super tables.
		tables.sort(Comparator.comparingInt(table -> table._declared ? depth(table._declaration) : Integer.MAX_VALUE));
		for (Table table : tables) {
			deriveColumns(table);
			_references.deriveColumns(table);
		}
		for (Table table : tables) {
			_references.checkProperties(table);
			checkNames(table);
		}
		if (_log.hasErrors()) {
			return Collections.emptyList();
		}
		List<MetaObjectConfig> result = tables.stream().filter(this::isContributed).map(this::createDefinition)
			.collect(Collectors.toCollection(ArrayList::new));
		deriveIndexes(result, types);
		return _log.hasErrors() ? Collections.emptyList() : result;
	}

	/**
	 * Adds the indexes to the given definitions, and definitions for tables that only get an index.
	 */
	private void deriveIndexes(List<MetaObjectConfig> definitions, List<TLStructuredType> types) {
		List<TLClass> concreteTypes = new ArrayList<>();
		boolean requested = false;
		for (TLStructuredType type : types) {
			if (type instanceof TLClass classType && !classType.isAbstract()) {
				concreteTypes.add(classType);
				requested = requested || type.getAllParts().stream().anyMatch(DBColumnRequests::requestsIndex);
			}
		}
		if (!requested) {
			return;
		}
		SchemaConfiguration schema = TypedConfiguration.copy(_schema);
		addTo(schema, definitions);
		new DBIndexDerivation(this, schema, _dialect, _otherDialects).derive(concreteTypes).forEach((table, indexes) -> {
			MetaObjectConfig definition = definitions.stream()
				.filter(candidate -> table.equals(candidate.getObjectName())).findFirst().orElse(null);
			if (definition == null) {
				definition = TypedConfiguration.newConfigItem(MetaObjectConfig.class);
				set(definition, MetaObjectName.OBJECT_NAME_ATTRIBUTE, table);
				definitions.add(definition);
			}
			definition.getIndex().addAll(indexes);
		});
	}

	/**
	 * The number of super tables of the given table.
	 */
	static int depth(MOClass table) {
		int result = 0;
		for (MOClass ancestor = table.getSuperclass(); ancestor != null; ancestor = ancestor.getSuperclass()) {
			result++;
		}
		return result;
	}

	private void checkTypeAnnotation(TLType type) {
		WithDBColumns annotation = type.getAnnotationLocal(WithDBColumns.class);
		if (annotation != null) {
			if (annotation.getName() != null) {
				_log.error("The annotation " + ANNOTATION + " of the type " + quoted(type)
					+ " must not have a name: only a single property has a column name.");
			}
			if (!(type instanceof TLClass)) {
				warn("The annotation " + ANNOTATION + " of the type " + quoted(type)
					+ " has no effect, since the type is not a class.");
			}
		}
		if (type instanceof TLClass classType) {
			List<TLClass> conflict = DBColumnRequests.getConflictingDefaults(classType);
			if (!conflict.isEmpty()) {
				_log.error("The type " + quoted(type) + " inherits contradicting annotations " + ANNOTATION
					+ ": enabled by " + quoted(conflict.get(0)) + ", disabled by " + quoted(conflict.get(1))
					+ ". The type must be annotated itself.");
			}
		}
	}

	private void checkPartAnnotation(TLStructuredTypePart part) {
		if (part instanceof TLReference reference && part.getOwner() instanceof TLClass) {
			_references.check(reference);
		}
		if (!(part.getOwner() instanceof TLClass) && DBColumnRequests.requestsIndex(part)) {
			warn("The annotation " + DBIndexDerivation.ANNOTATION + " of " + quoted(part)
				+ " has no effect: only the properties and references of a class can have a column.");
		}
		WithDBColumns annotation = part.getAnnotationLocal(WithDBColumns.class);
		if (annotation == null) {
			return;
		}
		if (!(part.getOwner() instanceof TLClass)
			|| !(part instanceof TLProperty) && !(part instanceof TLReference)) {
			_log.error("The annotation " + ANNOTATION + " of " + quoted(part)
				+ " is not supported: only the properties and references of a class can request a column.");
			return;
		}
		String name = annotation.getName();
		if (name != null && !COLUMN_NAME.matcher(name).matches()) {
			_log.error("Invalid column name '" + name + "' of " + quoted(part)
				+ ": a name consists of letters, digits and underscores and starts with a letter.");
		}
		if (part instanceof TLReference && !annotation.getValue()) {
			return;
		}
		String effectiveName = storageName(part);
		for (TLClassPart overridden : TLModelUtil.getOverriddenParts((TLClassPart) part)) {
			String overriddenName = storageName(overridden);
			if (!Objects.equals(effectiveName, overriddenName)) {
				_log.error(quoted(part) + " with the column name '" + effectiveName
					+ "' overrides " + quoted(overridden) + " with the column name '" + overriddenName
					+ "'. Both must have the same name.");
			}
		}
		if (part instanceof TLProperty && annotation.getValue() && !part.isAbstract() && columnType(part) == null) {
			warn("The annotation " + ANNOTATION + " of the property " + quoted(part) + " has no effect: "
				+ (isBinary(part)
					? "binary content is stored in " + AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME
						+ ". A column for small content can be declared in the definition of the table."
					: "its value is not stored in a column."));
		}
	}

	private static String storageName(TLStructuredTypePart part) {
		String name = DBColumnRequests.getColumnName(part);
		return name == null ? part.getName() : name;
	}

	private void addType(TLClass type) {
		String tableName = TLAnnotations.getTable(type);
		if (TLAnnotations.GENERIC_TABLE_NAME.equals(tableName)) {
			return;
		}
		Table table = _tables.computeIfAbsent(tableName, this::createTable);
		if (table._declaration.isAbstract() && table._declared) {
			return;
		}
		table._types.add(type);

		Map<String, TLStructuredTypePart> partsByAttribute = new HashMap<>();
		for (TLStructuredTypePart part : type.getAllParts()) {
			ColumnType columnType = columnType(part);
			if (columnType == null) {
				continue;
			}
			boolean requested = DBColumnRequests.requestsColumn(type, part);
			WithStorageAttribute storage = (WithStorageAttribute) PrimitiveStorage.storageConfig(part);
			boolean explicitName =
				storage.getStorageAttribute() == null && DBColumnRequests.getColumnName(part) != null;
			String attributeName = StorageAttributeName.of(storage, part).getRequestedName();

			table._propertyNames.putIfAbsent(attributeName, part);
			if (storage.getStorageAttribute() == null) {
				table._propertyNames.putIfAbsent(part.getName(), part);
			}
			TLStructuredTypePart clash = partsByAttribute.put(attributeName, part);
			if (clash != null && (requested || DBColumnRequests.requestsColumn(type, clash))) {
				_log.error("The properties " + quoted(clash) + " and " + quoted(part) + " of the type " + quoted(type)
					+ " are stored in the same column '" + attributeName + "'. " + suggestName(part));
			}

			List<Usage> usages = table._columns.computeIfAbsent(attributeName, Column::new)._usages;
			Usage usage = new Usage(part, columnType, requested, explicitName);
			if (!usages.contains(usage)) {
				usages.add(usage);
			}
		}
	}

	private Table createTable(String tableName) {
		if (_repository.getTypeOrNull(tableName) instanceof MOClass declaration) {
			return new Table(tableName, declaration, true);
		}
		return new Table(tableName, baseTable(), false);
	}

	private MOClass baseTable() {
		return (MOClass) _repository.getMetaObject(PersistentObject.OBJECT_TYPE);
	}

	/**
	 * The type of the column for the given property.
	 *
	 * @return <code>null</code>, if the property cannot have a derived column.
	 */
	private ColumnType columnType(TLStructuredTypePart part) {
		return _columnTypes.computeIfAbsent(part, DBColumnDerivation::computeColumnType);
	}

	/**
	 * The type of the column that can store the values of the given property.
	 *
	 * @return <code>null</code>, if the property cannot have a derived column.
	 */
	static ColumnType computeColumnType(TLStructuredTypePart part) {
		if (!(part instanceof TLProperty) || part.isAbstract() || !(part.getType() instanceof TLPrimitive dataType)) {
			return null;
		}
		PolymorphicConfiguration<?> storage = PrimitiveStorage.storageConfig(part);
		if (!(storage instanceof WithStorageAttribute)
			|| !ColumnStorage.class.isAssignableFrom(storage.getImplementationClass())) {
			return null;
		}
		if (part.isMultiple()) {
			return new ColumnType(MOPrimitive.CLOB, DBType.CLOB, null, null, null);
		}
		DBType dbType = dataType.getDBType();
		if (dbType == null || isBinary(part)) {
			return null;
		}

		StorageMapping<?> mapping = dataType.getStorageMapping();
		if (storage instanceof PrimitiveStorage.Config<?> primitiveStorage
			&& primitiveStorage.getStorageMapping() != null) {
			mapping = TypedConfigUtil.createInstance(primitiveStorage.getStorageMapping());
		}
		return new ColumnType(valueType(dbType, mapping), dbType, columnSize(part, dataType, mapping),
			dataType.getDBPrecision(), dataType.isBinary());
	}

	/**
	 * Whether the values of the given property are binary contents.
	 */
	static boolean isBinary(TLStructuredTypePart part) {
		return part.getType() instanceof TLPrimitive dataType
			&& (dataType.getKind() == TLPrimitive.Kind.BINARY || dataType.getDBType() == DBType.BLOB);
	}

	/**
	 * The type of the values stored in a column of the given type.
	 *
	 * <p>
	 * The storage mapping decides about the type of a number: a data type can store e.g. an
	 * {@link Integer} in a {@link DBType#SHORT} column.
	 * </p>
	 */
	private static MetaObject valueType(DBType dbType, StorageMapping<?> mapping) {
		MetaObject result = SchemaSetup.toPrimitive(dbType);
		if (isNumber(result) && mapping != null) {
			MOPrimitive mappedType = MOPrimitive.getPrimitive(mapping.getApplicationType());
			if (mappedType != null && isNumber(mappedType)) {
				return mappedType;
			}
		}
		return result;
	}

	private static boolean isNumber(MetaObject type) {
		return type == MOPrimitive.BYTE || type == MOPrimitive.SHORT || type == MOPrimitive.INTEGER
			|| type == MOPrimitive.LONG || type == MOPrimitive.FLOAT || type == MOPrimitive.DOUBLE;
	}

	private static Integer columnSize(TLStructuredTypePart part, TLPrimitive dataType, StorageMapping<?> mapping) {
		Integer dataTypeSize = dataType.getDBSize();
		if (dataType.getDBType() != DBType.STRING || !(mapping instanceof DirectMapping<?>)) {
			// The constraint limits the size of the value, not that of its representation.
			return dataTypeSize;
		}
		TLSize constraint = part.getAnnotation(TLSize.class);
		if (constraint == null || constraint.getUpperBound() == TLSize.NO_UPPER_BOUND) {
			return dataTypeSize;
		}
		return Integer.valueOf((int) Math.max(1, Math.min(constraint.getUpperBound(), Integer.MAX_VALUE)));
	}

	private void deriveColumns(Table table) {
		for (Column column : table._columns.values()) {
			if (!column.isRequested()) {
				continue;
			}
			MOAttribute declared = table._declaration.getAttributeOrNull(column._name);
			if (declared != null) {
				if (baseTable().getAttributeOrNull(column._name) != null) {
					_log.error("The column '" + column._name + "' of the property " + quoted(column.property())
						+ " is a system column of the table '" + table._name + "'. " + suggestName(column.property()));
				}
				continue;
			}

			Column inherited = inherited(table, superTable -> superTable._derived.get(column._name));
			if (inherited != null) {
				inherited._usages.addAll(column._usages);
				checkTypes(table, inherited);
			} else {
				table._derived.put(column._name, column);
				checkTypes(table, column);
			}
		}
	}

	/**
	 * Searches the super tables of the given table.
	 *
	 * @param finder
	 *        Function delivering the result for a table, or <code>null</code>.
	 */
	<T> T inherited(Table table, Function<Table, T> finder) {
		if (!table._declared) {
			return null;
		}
		for (MOClass ancestor = table._declaration.getSuperclass(); ancestor != null; ancestor =
			ancestor.getSuperclass()) {
			Table superTable = _tables.get(ancestor.getName());
			T result = superTable == null ? null : finder.apply(superTable);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private void checkTypes(Table table, Column column) {
		Usage expected = column._usages.get(0);
		for (Usage usage : column._usages) {
			if (!usage.type().matches(expected.type())) {
				_log.error("The properties " + quoted(expected.property()) + " (" + expected.type() + ") and "
					+ quoted(usage.property()) + " (" + usage.type() + ") use the same column '" + column._name
					+ "' of the table '" + table._name + "' with different types. " + suggestName(usage.property()));
				return;
			}
		}
	}

	/**
	 * Checks that the derived names are unique in the database and not too long.
	 */
	private void checkNames(Table table) {
		if (!isContributed(table)) {
			return;
		}
		if (!table._declared) {
			checkTableName(table);
		}

		Map<String, String> owners = new HashMap<>();
		for (DBAttribute declared : table._declaration.getDBMapping().getDBAttributes()) {
			owners.put(key(declared.getDBName()), "the declared column '" + declared.getAttribute().getName() + "'");
		}
		for (MetaObject other : _repository.getMetaObjects()) {
			if (table._declared && other != table._declaration && other instanceof MOClass subTable
				&& subTable.isSubtypeOf(table._declaration)) {
				addSubTable(owners, table, subTable);
			}
		}
		for (DerivedAttribute attribute : derivedAttributes(table)) {
			for (String dbName : attribute.columnNames()) {
				String clash = owners.put(key(dbName), attribute.description());
				if (clash != null) {
					_log.error("The database name '" + dbName + "' of " + attribute.description() + " in the table '"
						+ table._name + "' is also used by " + clash + ". " + suggestName(attribute.part()));
				}
				if (_dialect != null && dbName.length() > _dialect.getMaxNameLength()) {
					_log.error("The database name '" + dbName + "' of " + attribute.description()
						+ " is longer than the " + _dialect.getMaxNameLength() + " characters the database allows. "
						+ suggestName(attribute.part()));
				}
			}
		}
	}

	/**
	 * An attribute that is added to a table.
	 *
	 * @param part
	 *        The part requesting the attribute.
	 */
	private record DerivedAttribute(TLStructuredTypePart part, AttributeConfig definition) {

		String name() {
			return definition().getAttributeName();
		}

		String description() {
			return "the column of the " + kind(part()) + " " + quoted(part());
		}

		/** The names of the database columns. */
		List<String> columnNames() {
			if (!(definition() instanceof ReferenceAttributeConfig reference)) {
				return List.of(((PrimitiveAttributeConfig) definition()).getDBNameEffective());
			}
			String prefix = reference.getDBName() == null ? SQLH.mangleDBName(name()) : reference.getDBName();
			List<ReferencePart> parts = new ArrayList<>(List.of(ReferencePart.name));
			if (!reference.isMonomorphic()) {
				parts.add(ReferencePart.type);
			}
			if (reference.getHistoryType() != HistoryType.CURRENT) {
				parts.add(ReferencePart.revision);
			}
			if (reference.getHistoryType() != HistoryType.CURRENT || reference.isBranchGlobal()) {
				parts.add(ReferencePart.branch);
			}
			return parts.stream().map(part -> part.getReferenceAspectColumnName(prefix)).toList();
		}
	}

	private static List<DerivedAttribute> derivedAttributes(Table table) {
		List<DerivedAttribute> result = new ArrayList<>();
		for (Column column : table._derived.values()) {
			result.add(new DerivedAttribute(column.property(), createColumn(column)));
		}
		for (InlineColumn column : table._inlineColumns.values()) {
			result.add(new DerivedAttribute(column.user(), column.createDefinition()));
		}
		return result;
	}

	/**
	 * Adds the columns that the given sub table has in addition to those of the given table.
	 */
	private void addSubTable(Map<String, String> owners, Table table, MOClass subTable) {
		String location = " of the sub table '" + subTable.getName() + "'";
		List<DerivedAttribute> derived = derivedAttributes(table);
		Set<String> derivedNames = derived.stream().map(DerivedAttribute::name).collect(Collectors.toSet());
		for (DerivedAttribute attribute : derived) {
			if (subTable.getDeclaredAttributeOrNull(attribute.name()) != null) {
				_log.error("The column of the " + kind(attribute.part()) + " " + quoted(attribute.part())
					+ " in the table '" + table._name + "' has the same name as the declared column '"
					+ attribute.name() + "'" + location + ". Either this declaration must be moved to the table '"
					+ table._name + "', or another column name is required. " + suggestName(attribute.part()));
			}
		}
		for (MOAttribute attribute : subTable.getAttributes()) {
			if (table._declaration.getAttributeOrNull(attribute.getName()) != null
				|| derivedNames.contains(attribute.getName())) {
				continue;
			}
			for (DBAttribute declared : attribute.getDbMapping()) {
				owners.putIfAbsent(key(declared.getDBName()),
					"the declared column '" + attribute.getName() + "'" + location);
			}
		}
		Table other = _tables.get(subTable.getName());
		if (other != null) {
			for (DerivedAttribute attribute : derivedAttributes(other)) {
				for (String dbName : attribute.columnNames()) {
					owners.putIfAbsent(key(dbName), attribute.description() + location);
				}
			}
		}
	}

	private void checkTableName(Table table) {
		if (!TABLE_NAME.matcher(table._name).matches()) {
			_log.error("Invalid table name '" + table._name + "' of the type " + quoted(table._types.get(0)) + ".");
			return;
		}
		String dbName = createDefinition(table).getDBNameEffective();
		for (MetaObject other : _repository.getMetaObjects()) {
			if (other instanceof MOClass declared && !declared.isAbstract()
				&& key(dbName).equals(key(declared.getDBMapping().getDBName()))) {
				_log.error("The database name '" + dbName + "' of the table '" + table._name + "' of the type "
					+ quoted(table._types.get(0)) + " is also used by the table '" + declared.getName() + "'.");
			}
		}
		for (Table other : _tables.values()) {
			if (other != table && !other._declared && isContributed(other)
				&& key(dbName).equals(key(createDefinition(other).getDBNameEffective()))
				&& table._name.compareTo(other._name) < 0) {
				_log.error("The tables '" + table._name + "' and '" + other._name + "' have the same database name '"
					+ dbName + "'.");
			}
		}
		if (_dialect != null && dbName.length() > _dialect.getMaxNameLength()) {
			_log.error("The database name '" + dbName + "' of the table '" + table._name + "' is longer than the "
				+ _dialect.getMaxNameLength() + " characters the database allows.");
		}
	}

	private static String key(String dbName) {
		return dbName.toUpperCase(Locale.ROOT);
	}

	/**
	 * Whether the given table is changed or created by this derivation.
	 */
	private boolean isContributed(Table table) {
		return !table._derived.isEmpty() || !_references.references(table._name).isEmpty() || (!table._declared && table._types.stream()
			.anyMatch(type -> Boolean.TRUE.equals(DBColumnRequests.getDefault(type))));
	}

	private MetaObjectConfig createDefinition(Table table) {
		MetaObjectConfig result = TypedConfiguration.newConfigItem(MetaObjectConfig.class);
		set(result, MetaObjectName.OBJECT_NAME_ATTRIBUTE, table._name);
		if (!table._declared) {
			set(result, MetaObjectConfig.SUPERCLASS_PROPERTY, PersistentObject.OBJECT_TYPE);
		}
		for (DerivedAttribute attribute : derivedAttributes(table)) {
			result.getAttributes().add(attribute.definition());
		}
		for (InlineReference reference : _references.references(table._name)) {
			ContributedAttributes.addReference(result, reference);
		}
		return result;
	}

	private static PrimitiveAttributeConfig createColumn(Column column) {
		ColumnType type = column._usages.get(0).type();
		PrimitiveAttributeConfig result = TypedConfiguration.newConfigItem(PrimitiveAttributeConfig.class);
		result.setAttributeName(column._name);
		if (column.hasExplicitName()) {
			set(result, DOXMLConstants.DB_NAME_ATTRIBUTE, column._name);
		}
		result.setValueType(type.valueType());
		result.setDBType(type.dbType());
		result.setDBSize(column.size());
		result.setDBPrecision(type.precision());
		result.setBinary(type.binary());
		result.setContributed(true);
		return result;
	}

	/**
	 * Sets a property without setter.
	 */
	static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	/**
	 * Warns about annotations without effect, because all objects are stored in the generic table.
	 */
	private void warnGenericTable(List<TLStructuredType> types) {
		for (TLStructuredType type : types) {
			if (!(type instanceof TLClass classType)) {
				continue;
			}
			Set<TLModelPart> annotated = new LinkedHashSet<>();
			if (isEnabled(type)) {
				annotated.add(type);
			}
			for (TLStructuredTypePart part : type.getLocalParts()) {
				if (part instanceof TLProperty && isEnabled(part)) {
					annotated.add(part);
				}
			}
			if (!annotated.isEmpty() && isStoredGenericallyOnly(classType)) {
				for (TLModelPart part : annotated) {
					warn("The annotation " + ANNOTATION + " of " + quoted(part)
						+ " has no effect: the objects are stored in the table '" + TLAnnotations.GENERIC_TABLE_NAME
						+ "', which has no columns for properties. The annotation <" + TableName.TAG_NAME
						+ "> of the type selects another table.");
				}
			}
		}
	}

	private static boolean isEnabled(TLModelPart part) {
		WithDBColumns annotation = part.getAnnotationLocal(WithDBColumns.class);
		return annotation != null && annotation.getValue();
	}

	private static boolean isStoredGenericallyOnly(TLClass type) {
		boolean found = false;
		for (TLClass specialization : TLModelUtil.getReflexiveTransitiveSpecializations(List.of(type))) {
			if (specialization.isAbstract()) {
				continue;
			}
			if (!TLAnnotations.GENERIC_TABLE_NAME.equals(TLAnnotations.getTable(specialization))) {
				return false;
			}
			found = true;
		}
		return found;
	}

	void warn(String message) {
		_log.info(message, Log.WARN);
	}

	void error(String message) {
		_log.error(message);
	}

	private static String kind(TLStructuredTypePart part) {
		return part instanceof TLReference ? "reference" : "property";
	}

	static String suggestName(TLStructuredTypePart part) {
		return "Another column name can be given with <" + WithDBColumns.TAG_NAME + " " + WithDBColumns.NAME
			+ "=\"...\"/> at the " + kind(part) + " " + quoted(part) + ".";
	}

	/**
	 * The name of the given part for a message.
	 */
	static String quoted(TLModelPart part) {
		return "'" + TLModelUtil.qualifiedName(part) + "'";
	}

}
