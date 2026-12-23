/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOIndex;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.IndexConfig;
import com.top_logic.dob.schema.config.IndexPartConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.MetaObjectName;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.dob.sql.DBIndex;
import com.top_logic.dob.xml.DOXMLConstants;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.meta.kbbased.storage.StorageAttributeName;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences.InlineReference;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.WithStorageAttribute;
import com.top_logic.model.annotate.util.DBColumnRequests;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.config.annotation.TableName;
import com.top_logic.model.config.annotation.WithDBIndex;
import com.top_logic.model.util.TLModelUtil;

/**
 * Derivation of indexes from the {@link WithDBIndex} annotations of a model.
 *
 * <p>
 * A table gets an index for each column that a property or reference of its objects requests, unless
 * an index of the table starts with this column already. Such an index is e.g. the default index of
 * an {@link MOReference}. The {@link SchemaSetup#getIndexStrategy(MOClass) index strategy} of the
 * table adds the technical columns.
 * </p>
 *
 * <p>
 * An index has the name of its attribute, like the default index of a reference. If this name is
 * already in use, a checksum is appended.
 * </p>
 */
class DBIndexDerivation {

	static final String ANNOTATION = "<" + WithDBIndex.TAG_NAME + ">";

	/**
	 * The effect of an annotation.
	 */
	private static class Request {

		boolean _effective;

		boolean _genericTable;

		/** The reasons, why the annotation has no effect for some objects. */
		final Set<String> _problems = new LinkedHashSet<>();
	}

	/**
	 * A column that is too large for its index.
	 *
	 * @param table
	 *        The name of the table defining the index.
	 * @param size
	 *        The size of the index in bytes, <code>null</code> if the column cannot be indexed at all.
	 * @param maxTextSize
	 *        The number of characters that would fit into the index, <code>0</code> if the column does
	 *        not contain a text with limited size.
	 */
	record OversizedIndex(String table, String attribute, DBAttribute column, Long size, long maxSize,
			long maxTextSize) {

		/**
		 * Description of the problem.
		 *
		 * @param users
		 *        The parts requesting the index.
		 */
		String problem(String users) {
			return "The index requested with " + ANNOTATION + " by " + users + " is not possible: the column '"
				+ column().getDBName() + "' of the table '" + table() + "' " + (size() == null
					? "has no limited size, therefore the database cannot index it."
					: "with " + column().getSQLSize() + " characters requires an index with up to " + size()
						+ " bytes, but the database allows only " + maxSize() + " bytes.");
		}
	}

	private final DBColumnDerivation _derivation;

	private final SchemaConfiguration _schema;

	private final MORepository _types;

	private final DBHelper _dialect;

	private final Map<TLStructuredTypePart, Request> _requests = new LinkedHashMap<>();

	/** The parts requesting an index by table and attribute. */
	private final Map<String, Map<String, Set<TLStructuredTypePart>>> _columns = new TreeMap<>();

	private final Map<String, InlineReference> _references = new HashMap<>();

	/** The table with the columns of a reference. */
	private final Map<String, String> _compositionTables = new HashMap<>();

	/** The database names of all tables and indexes. */
	private final Set<String> _dbNames = new HashSet<>();

	/** The names of the indexes by table. */
	private final Map<String, Set<String>> _indexNames = new HashMap<>();

	/** The names of the attributes with an added index by table. */
	private final Map<String, Set<String>> _added = new HashMap<>();

	private final Collection<DBHelper> _otherDialects;

	/**
	 * Creates a {@link DBIndexDerivation}.
	 *
	 * @param schema
	 *        The definition of the tables including the derived columns. The indexes are added to this
	 *        schema.
	 * @param dialect
	 *        The database to check the limits for, <code>null</code> to skip the check.
	 * @param otherDialects
	 *        The databases to warn about, if one of them cannot create an index that is possible in the
	 *        given database.
	 */
	DBIndexDerivation(DBColumnDerivation derivation, SchemaConfiguration schema, DBHelper dialect,
			Collection<DBHelper> otherDialects) {
		_derivation = derivation;
		_schema = schema;
		_types = DBColumnDerivation.resolve(schema);
		_dialect = dialect;
		_otherDialects = otherDialects;
		for (MetaObjectConfig table : tables(schema)) {
			for (InlineReference reference : ContributedAttributes.references(table)) {
				_references.put(reference.getName(), reference);
				if (InlineReference.isStoredInTarget(reference)) {
					_compositionTables.put(reference.getName(), table.getObjectName());
				}
			}
		}
	}

	private static List<MetaObjectConfig> tables(SchemaConfiguration schema) {
		List<MetaObjectConfig> result = new ArrayList<>();
		for (MetaObjectName type : schema.getMetaObjects().getTypes().values()) {
			if (type instanceof MetaObjectConfig table) {
				result.add(table);
			}
		}
		return result;
	}

	/**
	 * Computes the indexes requested by the given concrete types.
	 *
	 * @return The indexes by the name of the table to add them to.
	 */
	Map<String, List<IndexConfig>> derive(Collection<TLClass> types) {
		for (TLClass type : types) {
			String table = TLAnnotations.getTable(type);
			for (TLStructuredTypePart part : type.getAllParts()) {
				TLStructuredTypePart annotated = DBColumnRequests.getIndexRequest(part);
				if (annotated != null && !part.isAbstract()) {
					addPart(_requests.computeIfAbsent(annotated, key -> new Request()), annotated, part, table);
				}
			}
		}
		_requests.forEach(this::warn);

		Map<String, List<IndexConfig>> result = new TreeMap<>();
		if (_columns.isEmpty()) {
			return result;
		}
		collectNames();
		List<MOClass> tables = _columns.keySet().stream().map(this::table)
			.sorted(Comparator.comparingInt(DBColumnDerivation::depth)).collect(Collectors.toList());
		for (MOClass table : tables) {
			for (String attribute : _columns.get(table.getName()).keySet()) {
				if (!hasIndex(table, table.getAttributeOrNull(attribute))) {
					IndexConfig index = createIndex(table, table.getAttributeOrNull(attribute));
					_added.computeIfAbsent(table.getName(), key -> new HashSet<>()).add(attribute);
					result.computeIfAbsent(table.getName(), key -> new ArrayList<>()).add(index);
					ContributedAttributes.type(_schema, table.getName()).getIndex()
						.add(TypedConfiguration.copy(index));
				}
			}
		}
		if (!result.isEmpty()) {
			MORepository resolved = DBColumnDerivation.resolve(_schema);
			List<OversizedIndex> problems = oversizedIndexes(_schema, resolved, _dialect);
			for (OversizedIndex index : problems) {
				_derivation.error(index.problem(users(index)) + " " + remedy(index, index.maxTextSize()));
			}
			if (problems.isEmpty()) {
				warnOtherDialects(resolved);
			}
		}
		return result;
	}

	/**
	 * Reports each index that is possible in the current database, but not in all other ones.
	 */
	private void warnOtherDialects(MORepository types) {
		Map<String, List<OversizedIndex>> problems = new TreeMap<>();
		Map<OversizedIndex, DBHelper> dialects = new HashMap<>();
		for (DBHelper dialect : _otherDialects) {
			for (OversizedIndex index : oversizedIndexes(_schema, types, dialect)) {
				problems.computeIfAbsent(index.table() + '.' + index.attribute(), key -> new ArrayList<>()).add(index);
				dialects.put(index, dialect);
			}
		}
		for (List<OversizedIndex> problem : problems.values()) {
			OversizedIndex index = problem.get(0);
			String databases = problem.stream().map(other -> dialects.get(other).getDatabaseName() + " ("
				+ (other.size() == null ? "a text of this size cannot be indexed"
					: other.size() + " bytes required, " + other.maxSize() + " bytes allowed")
				+ ")").collect(Collectors.joining(", "));
			long maxTextSize = problem.stream().mapToLong(OversizedIndex::maxTextSize).min().getAsLong();
			_derivation.warn("The index requested with " + ANNOTATION + " by " + users(index)
				+ " is possible in the current database, but not in all supported ones: the column '"
				+ index.column().getDBName() + "' of the table '" + index.table() + "' with "
				+ index.column().getSQLSize() + " characters is too large for an index in " + databases
				+ ". To support all databases: " + remedy(index, maxTextSize));
		}
	}

	private void addPart(Request request, TLStructuredTypePart annotated, TLStructuredTypePart part, String table) {
		boolean composition = part instanceof TLReference reference && reference.isComposite();
		if (TLAnnotations.GENERIC_TABLE_NAME.equals(table) && !composition) {
			request._genericTable = true;
			return;
		}
		MOClass tableType = table(table);
		if (tableType != null && tableType.isAbstract()) {
			return;
		}
		String attribute = part instanceof TLReference reference ? referenceAttribute(request, reference, tableType)
			: propertyAttribute(request, part, table, tableType);
		if (attribute == null) {
			return;
		}
		String owner = composition ? _compositionTables.getOrDefault(storageName(part), table) : table;
		request._effective = true;
		_columns.computeIfAbsent(owner, key -> new TreeMap<>())
			.computeIfAbsent(attribute, key -> new LinkedHashSet<>()).add(annotated);
	}

	private static String storageName(TLStructuredTypePart reference) {
		return TLModelUtil.qualifiedName(InlineReferenceDerivation.storagePart((TLReference) reference));
	}

	/**
	 * The attribute of the table that stores the given property.
	 *
	 * @return <code>null</code>, if there is no such attribute.
	 */
	private static String propertyAttribute(Request request, TLStructuredTypePart part, String table,
			MOClass tableType) {
		String attribute = part instanceof TLProperty
			? columnAttribute(PrimitiveStorage.storageConfig(part), part, tableType) : null;
		if (attribute == null) {
			request._problems.add(DBColumnDerivation.isBinary(part) ? "binary content cannot be indexed."
				: DBColumnDerivation.computeColumnType(part) == null ? "its value is not stored in a column."
					: "the table '" + table + "' has no column for it. The annotation "
						+ DBColumnDerivation.ANNOTATION + " requests a column.");
		}
		return attribute;
	}

	/**
	 * The attribute of a table that stores the given reference.
	 *
	 * @return <code>null</code>, if there is no such attribute.
	 */
	private String referenceAttribute(Request request, TLReference reference, MOClass tableType) {
		TLStorage storage = reference.getAnnotation(TLStorage.class);
		if (storage != null) {
			String attribute = columnAttribute(storage.getImplementation(), reference, tableType);
			if (attribute == null) {
				request._problems.add("its storage does not use a column of the table of the objects.");
			}
			return attribute;
		}
		if (!TLModelUtil.isForwardReference(reference)) {
			request._problems.add("a backward reference has no values of its own.");
			return null;
		}
		InlineReference columns = _references.get(storageName(reference));
		if (columns != null) {
			return columns.getColumn();
		}
		request._problems.add("its values are stored in a link table, which has indexes of its own."
			+ (reference.isMultiple() && !reference.isComposite() ? ""
				: " The annotation " + DBColumnDerivation.ANNOTATION + " requests a column."));
		return null;
	}

	private static String columnAttribute(PolymorphicConfiguration<?> storage, TLStructuredTypePart part,
			MOClass tableType) {
		if (tableType == null || !(storage instanceof WithStorageAttribute columnStorage)
			|| !ColumnStorage.class.isAssignableFrom(storage.getImplementationClass())) {
			return null;
		}
		String result = StorageAttributeName.of(columnStorage, part).inTable(tableType);
		MOAttribute attribute = tableType.getAttributeOrNull(result);
		return attribute == null || attribute.getDbMapping().length == 0 ? null : result;
	}

	private void warn(TLStructuredTypePart part, Request request) {
		if (request._genericTable && !request._effective) {
			request._problems.add("the objects are stored in the table '" + TLAnnotations.GENERIC_TABLE_NAME
				+ "', which has no columns for the values. The annotation <" + TableName.TAG_NAME
				+ "> of the type selects another table.");
		}
		if (!request._problems.isEmpty()) {
			_derivation.warn("The annotation " + ANNOTATION + " of " + DBColumnDerivation.quoted(part)
				+ (request._effective ? " has no effect for some objects: " : " has no effect: ")
				+ String.join(" ", request._problems));
		}
	}

	private MOClass table(String name) {
		return _types.getTypeOrNull(name) instanceof MOClass table ? table : null;
	}

	/**
	 * Whether an index of the given table allows to search for values of the given attribute.
	 */
	private boolean hasIndex(MOClass table, MOAttribute attribute) {
		for (MOClass owner = table; owner != null; owner = owner.getSuperclass()) {
			if (_added.getOrDefault(owner.getName(), Set.of()).contains(attribute.getName())) {
				return true;
			}
		}
		if (attribute instanceof MOReference reference && reference.getIndex() != null) {
			return true;
		}
		DBAttribute column = indexedColumn(attribute);
		if (table.getPrimaryKey() != null && startsWith(table.getPrimaryKey().getKeyAttributes(), column)) {
			return true;
		}
		for (MOIndex index : table.getIndexes()) {
			if (!((DBIndex) index).isInMemory() && startsWith(columns(table, index), column)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the given column is the first one after the branch of the object.
	 */
	private static boolean startsWith(List<DBAttribute> columns, DBAttribute column) {
		for (DBAttribute candidate : columns) {
			if (!BasicTypes.BRANCH_ATTRIBUTE_NAME.equals(candidate.getAttribute().getName())) {
				return candidate.getDBName().equals(column.getDBName());
			}
		}
		return false;
	}

	private static List<DBAttribute> columns(MOClass table, MOIndex index) {
		return SchemaSetup.getIndexStrategy(table).createIndexColumns(table, (DBIndex) index);
	}

	private static DBAttribute indexedColumn(MOAttribute attribute) {
		return attribute instanceof MOReference reference ? reference.getColumn(ReferencePart.name)
			: attribute.getDbMapping()[0];
	}

	private void collectNames() {
		for (MetaObject type : _types.getMetaObjects()) {
			if (!(type instanceof MOClass table)) {
				continue;
			}
			Set<String> names = _indexNames.computeIfAbsent(table.getName(), key -> new HashSet<>());
			if (!table.isAbstract()) {
				_dbNames.add(key(table.getDBMapping().getDBName()));
			}
			for (MOIndex index : table.getIndexes()) {
				names.add(index.getName());
				if (!table.isAbstract()) {
					_dbNames.add(dbName(table, ((DBIndex) index).getDBName()));
				}
			}
		}
	}

	/** The name of an index in the database. */
	private String dbName(MOClass table, String indexName) {
		String tableName = table.getDBMapping().getDBName();
		return key(_dialect == null ? tableName + '_' + indexName : _dialect.qualifiedName(tableName, indexName));
	}

	private static String key(String dbName) {
		return dbName.toUpperCase(Locale.ROOT);
	}

	private IndexConfig createIndex(MOClass table, MOAttribute attribute) {
		List<MOClass> tables = new ArrayList<>();
		for (MetaObject type : _types.getMetaObjects()) {
			if (type instanceof MOClass subTable && subTable.isSubtypeOf(table)) {
				tables.add(subTable);
			}
		}
		String columnName = indexedColumn(attribute).getDBName();
		String name = attribute.getName();
		String dbName = columnName;
		for (int n = 0; !isFree(tables, name, dbName); n++) {
			// Depends on the names of the table and the column only, to be the same in each start.
			String suffix = '_' + DBHelper.checksum(table.getName() + '.' + columnName + (n == 0 ? "" : "." + n));
			name = attribute.getName() + suffix;
			dbName = columnName + key(suffix);
		}
		for (MOClass subTable : tables) {
			_indexNames.get(subTable.getName()).add(name);
			if (!subTable.isAbstract()) {
				_dbNames.add(dbName(subTable, dbName));
			}
		}

		IndexConfig result = TypedConfiguration.newConfigItem(IndexConfig.class);
		result.setName(name);
		DBColumnDerivation.set(result, DOXMLConstants.DB_NAME_ATTRIBUTE,
			dbName.equals(SQLH.mangleDBName(name)) ? null : dbName);
		DBColumnDerivation.set(result, DOXMLConstants.UNIQUE_ATTRIBUTE, Boolean.FALSE);
		result.setContributed(true);
		IndexPartConfig part = TypedConfiguration.newConfigItem(IndexPartConfig.class);
		part.setName(attribute.getName());
		if (attribute instanceof MOReference) {
			DBColumnDerivation.set(part, IndexPartConfig.REFERENCE_PART_ATTRIBUTE, ReferencePart.name);
		}
		result.getIndexParts().add(part);
		return result;
	}

	private boolean isFree(List<MOClass> tables, String name, String dbName) {
		return tables.stream().noneMatch(table -> _indexNames.get(table.getName()).contains(name)
			|| !table.isAbstract() && _dbNames.contains(dbName(table, dbName)));
	}

	private String users(OversizedIndex index) {
		Set<TLStructuredTypePart> result = new LinkedHashSet<>();
		_columns.forEach((name, parts) -> {
			if (table(name).isSubtypeOf(table(index.table()))) {
				result.addAll(parts.getOrDefault(index.attribute(), Set.of()));
			}
		});
		return result.stream().map(DBColumnDerivation::quoted).collect(Collectors.joining(", "));
	}

	private String remedy(OversizedIndex index, long maxTextSize) {
		if (index.column().getSQLType() != DBType.STRING) {
			return "Either the annotation must be removed, or the property needs a single value of a type with"
				+ " limited size.";
		}
		AttributeConfig definition = ContributedAttributes.inheritedAttribute(_schema,
			ContributedAttributes.type(_schema, index.table()), index.attribute());
		String limit = "to at most " + maxTextSize + " characters.";
		if (definition != null && !definition.isContributed()) {
			return "The definition of the table must limit the size of the column " + limit;
		}
		return "The annotation <size-constraint> must limit the size of all properties stored in this column " + limit;
	}

	/**
	 * The contributed indexes that the database cannot create for all values of their columns.
	 *
	 * @param types
	 *        The resolved tables of the given schema.
	 * @param dialect
	 *        The database, <code>null</code> to check only that the columns have a limited size.
	 */
	static List<OversizedIndex> oversizedIndexes(SchemaConfiguration schema, MORepository types, DBHelper dialect) {
		List<OversizedIndex> result = new ArrayList<>();
		for (MetaObjectConfig owner : tables(schema)) {
			for (IndexConfig index : owner.getIndex()) {
				if (index.isContributed()) {
					OversizedIndex problem = oversizedIndex(owner, index, types, dialect);
					if (problem != null) {
						result.add(problem);
					}
				}
			}
		}
		return result;
	}

	private static OversizedIndex oversizedIndex(MetaObjectConfig owner, IndexConfig definition, MORepository types,
			DBHelper dialect) {
		String attribute = definition.getIndexParts().get(0).getName();
		MetaObject ownerType = types.getTypeOrNull(owner.getObjectName());
		for (MetaObject type : types.getMetaObjects()) {
			if (!(type instanceof MOClass table) || table.isAbstract() || !table.isSubtypeOf(ownerType)) {
				continue;
			}
			for (MOIndex index : table.getIndexes()) {
				if (index.getName().equals(definition.getName())) {
					DBAttribute column = indexedColumn(table.getAttributeOrNull(attribute));
					return oversizedIndex(owner.getObjectName(), attribute, column, columns(table, index), dialect);
				}
			}
		}
		return null;
	}

	private static OversizedIndex oversizedIndex(String table, String attribute, DBAttribute column,
			List<DBAttribute> columns, DBHelper dialect) {
		Function<DBAttribute, OptionalLong> indexSize = indexed -> indexSize(indexed, dialect);
		OptionalLong columnSize = indexSize.apply(column);
		if (columnSize.isEmpty()) {
			long limit = dialect == null ? DBHelper.UNLIMITED_INDEX_SIZE : dialect.getMaxIndexSize();
			return new OversizedIndex(table, attribute, column, null, limit, maxTextSize(column, columns, dialect));
		}
		if (dialect == null) {
			return null;
		}
		long size = columns.stream().map(indexSize).mapToLong(OptionalLong::getAsLong).sum();
		long maxSize = dialect.getMaxIndexSize();
		if (size <= maxSize) {
			return null;
		}
		return new OversizedIndex(table, attribute, column, Long.valueOf(size), maxSize,
			maxTextSize(column, columns, dialect));
	}

	/**
	 * The largest size of the given text column that allows an index with the given columns.
	 */
	private static long maxTextSize(DBAttribute column, List<DBAttribute> columns, DBHelper dialect) {
		if (dialect == null || column.getSQLType() != DBType.STRING) {
			return 0;
		}
		long available = dialect.getMaxIndexSize() - columns.stream().filter(other -> other != column)
			.map(other -> indexSize(other, dialect)).mapToLong(OptionalLong::getAsLong).sum();
		long fitting = 0;
		long tooLarge = column.getSQLSize();
		while (tooLarge - fitting > 1) {
			long size = (fitting + tooLarge) / 2;
			OptionalLong required =
				dialect.getIndexSize(DBType.STRING, size, column.getSQLPrecision(), column.isBinary());
			if (required.isPresent() && required.getAsLong() <= available) {
				fitting = size;
			} else {
				tooLarge = size;
			}
		}
		return fitting;
	}

	private static OptionalLong indexSize(DBAttribute column, DBHelper dialect) {
		if (dialect == null) {
			return column.getSQLType() == DBType.CLOB || column.getSQLType() == DBType.BLOB ? OptionalLong.empty()
				: OptionalLong.of(column.getSQLSize());
		}
		return dialect.getIndexSize(column.getSQLType(), column.getSQLSize(), column.getSQLPrecision(),
			column.isBinary());
	}

}
