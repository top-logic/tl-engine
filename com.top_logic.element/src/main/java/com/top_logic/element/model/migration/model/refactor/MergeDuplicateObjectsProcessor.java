/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import java.io.IOException;
import java.io.InputStream;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.LongID;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.AbstractBinaryAttribute;
import com.top_logic.dob.attr.storage.BinaryColumnsStorage;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.DeletionPolicy;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.db2.SerializingTransformer;
import com.top_logic.knowledge.service.encryption.data.EncryptedValuesCodec;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.processors.MoveFlexBinaryDataProcessor;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.QualifiedTypeName;
import com.top_logic.model.migration.data.Type;
import com.top_logic.util.TLContext;

/**
 * {@link MigrationProcessor} merging the objects of a type that have the same values in their key
 * attributes into the oldest of them.
 *
 * <p>
 * For each of the {@link Config#getTypes() types}, the objects living in the current revision are
 * grouped by the current values of the {@link Config#getKeyAttributes() key attributes}. Of the
 * objects with the same key, the one created first survives (among objects created in the same
 * revision the one with the lowest identifier); the others are duplicates:
 * </p>
 *
 * <ul>
 * <li>Every reference to a duplicate (the links of link tables and the foreign key columns of other
 * tables) is redirected to the survivor, in all revisions. An object that referenced the survivor
 * and a duplicate in the same reference, references the survivor once.</li>
 * <li>A value of a duplicate (a primitive or binary attribute stored in one of the
 * {@link Util#getFlexTables(PooledConnection) generic attribute tables}, the rows of a table storing
 * attribute values such as multilingual texts, the links of a reference) is taken over by the
 * survivor, if the survivor has no value in that attribute. The survivor has the value from the
 * revision on in which the duplicate got it, at the earliest after the last revision in which the
 * survivor had a value of its own. All other values of the survivor stay. The same holds for each of
 * the values an application with encrypted attribute values stores together in one binary value.</li>
 * <li>The duplicate is deleted with all its revisions, its values and its links.</li>
 * </ul>
 *
 * <p>
 * An object lacking the value of a key attribute is not merged. Objects of different branches are
 * never merged. Each merge is logged. A database without duplicates is not changed.
 * </p>
 *
 * <p>
 * Encrypted attribute values are read and written with the key of the application. If they are
 * needed for a merge or for a key and cannot be decrypted, this is reported as error and no objects
 * are merged.
 * </p>
 *
 * <p>
 * The processor prepares a unique index over the key attributes: After it, no two living objects
 * of one of the types share a key, so that
 * {@link com.top_logic.knowledge.service.migration.processors.AlignIndexesProcessor} can create the
 * index declared for the table:
 * </p>
 *
 * <pre>
 * <code>&lt;merge-duplicate-objects
 * 	table="MyTable"
 * 	types="my.module:MyType, my.module:MyOtherType"
 * 	key-attributes="name, version"
 * /&gt;
 * &lt;align-indexes tables="MyTable"/&gt;</code>
 * </pre>
 *
 * @see EncryptedValuesCodec Access to encrypted attribute values.
 * @see RemoveDuplicatesProcessor Removing duplicate links of a link table.
 * @see DeleteObjectsProcessor Deleting the rows of objects.
 */
public class MergeDuplicateObjectsProcessor
		extends AbstractConfiguredInstance<MergeDuplicateObjectsProcessor.Config<?>> implements MigrationProcessor {

	/**
	 * Configuration options for {@link MergeDuplicateObjectsProcessor}.
	 */
	@TagName("merge-duplicate-objects")
	public interface Config<I extends MergeDuplicateObjectsProcessor> extends PolymorphicConfiguration<I> {

		/** Configuration name of {@link #getTable()}. */
		String TABLE = "table";

		/** Configuration name of {@link #getTypes()}. */
		String TYPES = "types";

		/** Configuration name of {@link #getKeyAttributes()}. */
		String KEY_ATTRIBUTES = "key-attributes";

		/** Configuration name of {@link #getIncludeSubtypes()}. */
		String INCLUDE_SUBTYPES = "include-subtypes";

		/**
		 * Name of the table the objects are stored in.
		 */
		@Name(TABLE)
		@Mandatory
		String getTable();

		/**
		 * The types whose objects are merged.
		 *
		 * @see #getIncludeSubtypes()
		 */
		@Name(TYPES)
		@Mandatory
		@Format(QualifiedTypeName.ListFormat.class)
		List<QualifiedTypeName> getTypes();

		/**
		 * Names of the attributes whose values together identify an object among the objects of its
		 * type. At least one attribute must be given.
		 *
		 * <p>
		 * The value of each attribute is read from the column of that name of the
		 * {@link #getTable() table}, or from the generic attribute table, if the table has no such
		 * column. The value of an application with encrypted attribute values is decrypted. The
		 * values are compared as they are stored in the column or in a typed data column of the
		 * generic attribute table: Two objects have the same key, if they have the
		 * same value of the same type in each of the attributes. An object without value in one of
		 * the attributes is not merged.
		 * </p>
		 *
		 * <p>
		 * An attribute stored as large text or as binary value is no key: It is reported as error
		 * with its table and type, and no objects are merged.
		 * </p>
		 */
		@Name(KEY_ATTRIBUTES)
		@Mandatory
		@Format(CommaSeparatedStrings.class)
		List<String> getKeyAttributes();

		/**
		 * Whether a type and all its subtypes share their keys.
		 *
		 * <p>
		 * By default, each of the {@link #getTypes() types} has its own keys, and objects of its
		 * subtypes are not touched. If set, the objects of a type and of all its transitive
		 * subtypes stored in the {@link #getTable() table} are grouped together, so that an object
		 * of a subtype is merged with an object of the type that has the same key.
		 * </p>
		 */
		@Name(INCLUDE_SUBTYPES)
		boolean getIncludeSubtypes();

	}

	/**
	 * Creates a {@link MergeDuplicateObjectsProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public MergeDuplicateObjectsProcessor(InstantiationContext context, Config<?> config) {
		super(context, config);
		if (config.getKeyAttributes().isEmpty()) {
			context.error("No key attributes given in property '" + Config.KEY_ATTRIBUTES + "' of '"
				+ config.location() + "'.");
		}
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		String tableName = getConfig().getTable();
		// All type comparisons use the types of this one repository.
		MORepository repository = context.getPersistentRepository();
		MetaObject tableType = repository.getTypeOrNull(tableName);
		if (!(tableType instanceof MOClass)) {
			log.error("Table '" + tableName + "' does not exist, no objects merged.");
			return;
		}
		try {
			Merge merge =
				new Merge(context, log, connection, repository, (MOClass) tableType, getConfig().getKeyAttributes());
			Util util = context.getSQLUtils();
			List<TypeGroups> plan = new ArrayList<>();
			boolean valid = true;
			for (QualifiedTypeName typeName : getConfig().getTypes()) {
				Type type = util.getTLTypeOrWarn(log, connection, typeName,
					"Merging duplicate objects in table '" + tableName + "'");
				if (type == null) {
					continue;
				}
				Set<TLID> types = getConfig().getIncludeSubtypes()
					? util.getTransitiveSpecializations(connection, type)
					: Set.of(type.getID());
				TypeGroups groups = merge.groups(typeName.getName(), types);
				if (groups == null || !merge.checkEncryptedValues(groups)) {
					valid = false;
				} else {
					plan.add(groups);
				}
			}
			if (!valid) {
				// The reason has been reported, nothing has been changed.
				return;
			}
			for (TypeGroups groups : plan) {
				merge.mergeObjects(groups);
			}
		} catch (SQLException | MigrationException | UnreadableValuesException ex) {
			log.error("Failed to merge duplicate objects in table '" + tableName + "': " + ex.getMessage(), ex);
		}
	}

	/**
	 * The given objects ordered by their age: The object created first is the first, objects
	 * created in the same revision are ordered by their identifier.
	 */
	static List<StoredObject> byAge(List<StoredObject> objects) {
		List<StoredObject> result = new ArrayList<>(objects);
		result.sort(Comparator.comparingLong(StoredObject::revCreate).thenComparingLong(StoredObject::id));
		return result;
	}

	/**
	 * An object of the table whose objects are merged.
	 *
	 * @param branch
	 *        The branch of the object.
	 * @param id
	 *        The identifier of the object.
	 * @param revCreate
	 *        The revision in which the object was created.
	 */
	record StoredObject(long branch, long id, long revCreate) {
		// Pure value.
	}

	/**
	 * The living objects of a configured type by their key.
	 *
	 * @param typeName
	 *        The name of the configured type, for the log.
	 * @param objects
	 *        The objects by their key: the branch followed by the value of each key attribute.
	 */
	private record TypeGroups(String typeName, Map<List<Object>, List<StoredObject>> objects) {
		// Pure value.
	}

	/**
	 * Failure to decrypt the encrypted attribute values of an object.
	 */
	private static final class UnreadableValuesException extends Exception {

		UnreadableValuesException(long id, String reason, Throwable cause) {
			super("The encrypted attribute values of object " + id + " in table '"
				+ AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME + "' cannot be read: " + reason, cause);
		}

	}

	/**
	 * Role of a reference column that may point to one of the merged objects.
	 */
	private enum Role {
		/** The row is a value of the referenced object in an attribute. */
		OWNER,

		/** The row is a link holding the referenced object as value. */
		LINK_VALUE,

		/** The row references the object in a foreign key column. */
		FOREIGN_KEY;
	}

	/**
	 * Rows referencing an object in a column.
	 *
	 * @param table
	 *        The database name of the table.
	 * @param idColumn
	 *        The column holding the identifier of the referenced object.
	 * @param typeColumn
	 *        The column holding the table of the referenced object, <code>null</code> if the
	 *        column references only one table.
	 * @param attributeColumn
	 *        The column naming the attribute of the referenced object the row belongs to,
	 *        <code>null</code> if the table has none.
	 */
	private record Referrer(String table, String idColumn, String typeColumn, String attributeColumn) {
		// Pure value.
	}

	/**
	 * A reference column of a table of the application that may point to a merged object.
	 */
	private record Reference(MOClass owner, MOReference reference, Role role, Referrer referrer) {
		// Pure value.
	}

	/**
	 * An SQL statement with its arguments.
	 */
	private static final class Statement {

		private final StringBuilder _sql = new StringBuilder();

		private final List<Object> _args = new ArrayList<>();

		Statement add(String sql, Object... args) {
			return add(sql, Arrays.asList(args));
		}

		Statement add(String sql, List<?> args) {
			_sql.append(sql);
			_args.addAll(args);
			return this;
		}

		/**
		 * Appends the given part with its arguments.
		 */
		Statement add(Statement part) {
			return add(part._sql.toString(), part._args);
		}

		PreparedStatement prepare(PooledConnection connection) throws SQLException {
			PreparedStatement result = connection.prepareStatement(_sql.toString());
			for (int n = 0; n < _args.size(); n++) {
				result.setObject(n + 1, _args.get(n));
			}
			return result;
		}

		int update(PooledConnection connection) throws SQLException {
			try (PreparedStatement statement = prepare(connection)) {
				return statement.executeUpdate();
			}
		}

	}

	/**
	 * The merge of the objects of one table.
	 */
	private static final class Merge {

		private static final Long CURRENT = Long.valueOf(Revision.CURRENT_REV);

		private final MigrationContext _context;

		private final Log _log;

		private final PooledConnection _connection;

		private final DBHelper _sql;

		private final MOClass _table;

		private final List<String> _keyAttributes;

		/** The branch column of all tables, <code>null</code> without branch support. */
		private final String _branchColumn;

		private final String _typeColumn;

		private final List<Referrer> _flexTables;

		private final List<Reference> _references;

		private final Set<Long> _bags;

		/** The table of binary values, <code>null</code> if the schema does not know it. */
		private final MOStructure _binaryType;

		/** Whether objects of the table have encrypted attribute values. */
		private final boolean _hasEncryptedValues;

		/** Access to the encrypted values, created when it is needed first. */
		private EncryptedValuesCodec _codec;

		/** The key attributes with encrypted values. Their values are not logged. */
		private final Set<String> _encryptedKeys = new HashSet<>();

		/** The objects already merged into another one. */
		private final Set<StoredObject> _merged = new HashSet<>();

		Merge(MigrationContext context, Log log, PooledConnection connection, MORepository repository,
				MOClass table, List<String> keyAttributes) throws SQLException {
			_context = context;
			_log = log;
			_connection = connection;
			_sql = connection.getSQLDialect();
			_table = table;
			_keyAttributes = keyAttributes;
			_branchColumn = context.getSQLUtils().branchColumnOrNull();
			_typeColumn = ((MOReference) table.getAttribute(PersistentObject.TYPE_REF))
				.getColumn(ReferencePart.name).getDBName();
			_flexTables = Util.getFlexTables(connection).stream()
				.map(flexTable -> new Referrer(flexTable,
					AbstractFlexDataManager.IDENTIFIER_DBNAME, AbstractFlexDataManager.TYPE_DBNAME,
					AbstractFlexDataManager.ATTRIBUTE_DBNAME))
				.toList();
			_references = references(repository);
			_bags = new HashSet<>();
			for (TLID bag : context.getSQLUtils().getTLReferenceDefinitionsByBag(connection, true).keySet()) {
				_bags.add(id(bag));
			}
			_binaryType = (MOStructure) repository.getTypeOrNull(AbstractFlexDataManager.FLEX_BINARY_DATA);
			_hasEncryptedValues = hasEncryptedValues();
		}

		private boolean hasEncryptedValues() throws SQLException {
			for (Referrer flexTable : _flexTables) {
				if (isBinaryTable(flexTable)) {
					return exists(new Statement()
						.add("SELECT COUNT(*) FROM " + _sql.tableRef(flexTable.table()) + " WHERE "
							+ _sql.columnRef(flexTable.typeColumn()) + " = ? AND "
							+ _sql.columnRef(flexTable.attributeColumn()) + " = ?",
							_table.getName(), SerializingTransformer.ENCODED_ATTRIBUTE));
				}
			}
			return false;
		}

		private static boolean isBinaryTable(Referrer flexTable) {
			return AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME.equals(flexTable.table());
		}

		/**
		 * Whether the given statement counts at least one row.
		 */
		private boolean exists(Statement count) throws SQLException {
			try (PreparedStatement statement = count.prepare(_connection); ResultSet rows = statement.executeQuery()) {
				return rows.next() && rows.getLong(1) > 0;
			}
		}

		/**
		 * The reference columns of all tables that may point to an object of the table.
		 */
		private List<Reference> references(MORepository repository) {
			List<Reference> result = new ArrayList<>();
			for (MetaObject type : repository.getMetaObjects()) {
				if (!(type instanceof MOClass) || ((MOClass) type).isAbstract()) {
					continue;
				}
				MOClass owner = (MOClass) type;
				boolean link = reference(owner, DBKnowledgeAssociation.REFERENCE_SOURCE_NAME) != null
					&& reference(owner, DBKnowledgeAssociation.REFERENCE_DEST_NAME) != null;
				MOReference attribute = reference(owner, ApplicationObjectUtil.META_ATTRIBUTE_ATTR);
				String attributeColumn =
					attribute == null ? null : attribute.getColumn(ReferencePart.name).getDBName();
				for (MOAttribute candidate : owner.getAttributes()) {
					if (!(candidate instanceof MOReference)) {
						continue;
					}
					MOReference reference = (MOReference) candidate;
					if (!_table.isSubtypeOf(reference.getMetaObject())) {
						continue;
					}
					DBAttribute typeColumn = reference.getColumn(ReferencePart.type);
					Referrer referrer = new Referrer(owner.getDBMapping().getDBName(),
						reference.getColumn(ReferencePart.name).getDBName(),
						typeColumn == null ? null : typeColumn.getDBName(), attributeColumn);
					result.add(new Reference(owner, reference, role(reference, link, attribute != null), referrer));
				}
			}
			return result;
		}

		private static Role role(MOReference reference, boolean link, boolean attributeValues) {
			String name = reference.getName();
			if (link) {
				if (DBKnowledgeAssociation.REFERENCE_DEST_NAME.equals(name)) {
					return Role.LINK_VALUE;
				}
				if (attributeValues && DBKnowledgeAssociation.REFERENCE_SOURCE_NAME.equals(name)) {
					return Role.OWNER;
				}
				return Role.FOREIGN_KEY;
			}
			if (attributeValues && reference.getDeletionPolicy() == DeletionPolicy.DELETE_REFERER) {
				return Role.OWNER;
			}
			return Role.FOREIGN_KEY;
		}

		private static MOReference reference(MOClass type, String name) {
			MOAttribute attribute = type.getAttributeOrNull(name);
			return attribute instanceof MOReference ? (MOReference) attribute : null;
		}

		/**
		 * Checks that the encrypted values needed for merging the given objects can be read.
		 *
		 * @return Whether the objects can be merged. The first pair of objects that cannot be merged
		 *         is reported as error.
		 */
		boolean checkEncryptedValues(TypeGroups groups) throws SQLException {
			if (!_hasEncryptedValues) {
				return true;
			}
			for (List<StoredObject> group : groups.objects().values()) {
				List<StoredObject> objects = byAge(group);
				StoredObject survivor = objects.get(0);
				for (StoredObject duplicate : objects.subList(1, objects.size())) {
					if (!hasGenericValues(duplicate)) {
						continue;
					}
					try {
						encryptedValues(survivor);
						encryptedValues(duplicate);
					} catch (UnreadableValuesException ex) {
						_log.error("Object " + duplicate.id() + " of type '" + groups.typeName() + "' in table '"
							+ _table.getName() + "' cannot be merged into object " + survivor.id() + ": "
							+ ex.getMessage() + " No objects merged.", ex);
						return false;
					}
				}
			}
			return true;
		}

		/**
		 * Merges the objects that share a key.
		 */
		void mergeObjects(TypeGroups groups) throws SQLException, UnreadableValuesException {
			String typeName = groups.typeName();
			int merged = 0;
			for (Map.Entry<List<Object>, List<StoredObject>> group : groups.objects().entrySet()) {
				List<StoredObject> objects = byAge(group.getValue());
				// An object may belong to several of the configured types.
				objects.removeAll(_merged);
				if (objects.size() < 2) {
					continue;
				}
				StoredObject survivor = objects.get(0);
				List<StoredObject> duplicates = objects.subList(1, objects.size());
				for (StoredObject duplicate : duplicates) {
					_log.info("Merging object " + duplicate.id() + " of type '" + typeName + "' with "
						+ keyLabel(group.getKey()) + " into object " + survivor.id() + ".");
				}
				merge(survivor, duplicates);
				_merged.addAll(duplicates);
				merged += duplicates.size();
			}
			_log.info("Merged " + merged + " duplicate objects of type '" + typeName + "' in table '"
				+ _table.getName() + "'.");
		}

		/**
		 * Description of the given key for the log.
		 *
		 * @param key
		 *        The branch followed by the value of each key attribute.
		 */
		private String keyLabel(List<Object> key) {
			StringBuilder result = new StringBuilder();
			for (int n = 0; n < _keyAttributes.size(); n++) {
				if (n > 0) {
					result.append(", ");
				}
				String keyAttribute = _keyAttributes.get(n);
				result.append(keyAttribute);
				if (_encryptedKeys.contains(keyAttribute)) {
					result.append(" (encrypted)");
				} else {
					result.append(" '").append(valueLabel(key.get(n + 1))).append("'");
				}
			}
			return result.toString();
		}

		private static Object valueLabel(Object value) {
			if (value instanceof List<?> generic) {
				// The first element is the type of the generic value.
				for (int n = generic.size() - 1; n > 0; n--) {
					if (generic.get(n) != null) {
						return generic.get(n);
					}
				}
				Object dataType = generic.get(0);
				if (Byte.valueOf(AbstractFlexDataManager.BOOLEAN_TRUE).equals(dataType)) {
					return Boolean.TRUE;
				}
				if (Byte.valueOf(AbstractFlexDataManager.BOOLEAN_FALSE).equals(dataType)) {
					return Boolean.FALSE;
				}
				return "";
			}
			return value;
		}

		/**
		 * The living objects of the given types by their key: the branch followed by the value of
		 * each key attribute. Objects lacking the value of a key attribute are not part of the
		 * result.
		 *
		 * @param typeName
		 *        The name of the configured type, for the log.
		 * @param types
		 *        The identifiers of the types whose objects share their keys.
		 * @return <code>null</code>, if a key attribute cannot be compared. The attribute is reported
		 *         as error.
		 */
		TypeGroups groups(String typeName, Set<TLID> types) throws SQLException {
			String table = _sql.tableRef(_table.getDBMapping().getDBName());
			Statement living = new Statement().add(_sql.columnRef(_typeColumn) + " IN (");
			boolean first = true;
			for (TLID type : types) {
				living.add(first ? "?" : ", ?", id(type));
				first = false;
			}
			living.add(") AND " + _sql.columnRef(BasicTypes.REV_MAX_DB_NAME) + " = ?", CURRENT);

			Map<List<Long>, List<Object>> keys = new HashMap<>();
			List<StoredObject> objects = new ArrayList<>();
			Statement select = new Statement()
				.add("SELECT " + branchSelect() + _sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + ", "
					+ _sql.columnRef(BasicTypes.REV_CREATE_DB_NAME) + " FROM " + table + " WHERE ")
				.add(living);
			try (PreparedStatement statement = select.prepare(_connection); ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					int column = 1;
					long branch = _branchColumn == null ? TLContext.TRUNK_ID : rows.getLong(column++);
					long id = rows.getLong(column++);
					objects.add(new StoredObject(branch, id, rows.getLong(column)));
					List<Object> key = new ArrayList<>();
					key.add(branch);
					keys.put(Arrays.asList(branch, id), key);
				}
			}

			for (String keyAttribute : _keyAttributes) {
				Map<List<Long>, Object> values;
				try {
					values = keyValues(keyAttribute, table, living);
				} catch (UnreadableValuesException ex) {
					_log.error("Key attribute '" + keyAttribute + "' of type '" + typeName + "' in table '"
						+ _table.getName() + "' may be stored encrypted: " + ex.getMessage() + " No objects merged.",
						ex);
					return null;
				}
				if (values == null) {
					_log.error("Key attribute '" + keyAttribute + "' of type '" + typeName + "' in table '"
						+ _table.getName() + "' is stored as large text or binary value, which is no key. "
						+ "No objects merged.");
					return null;
				}
				keys.entrySet().removeIf(entry -> {
					Object value = values.get(entry.getKey());
					if (value == null) {
						return true;
					}
					entry.getValue().add(value);
					return false;
				});
			}

			Map<List<Object>, List<StoredObject>> result = new LinkedHashMap<>();
			for (StoredObject object : objects) {
				List<Object> key = keys.get(Arrays.asList(object.branch(), object.id()));
				if (key != null) {
					result.computeIfAbsent(key, x -> new ArrayList<>()).add(object);
				}
			}
			return new TypeGroups(typeName, result);
		}

		/**
		 * The current values of the given key attribute by branch and identifier of the living
		 * objects that have a value.
		 *
		 * @param living
		 *        The condition selecting the living objects in the table.
		 * @return <code>null</code>, if the attribute is stored as large text or binary value. Such
		 *         values are not compared.
		 */
		private Map<List<Long>, Object> keyValues(String keyAttribute, String table, Statement living)
				throws SQLException, UnreadableValuesException {
			Statement select = new Statement();
			MOAttribute keyColumn = _table.getAttributeOrNull(keyAttribute);
			if (keyColumn instanceof AbstractBinaryAttribute) {
				return null;
			}
			boolean generic = keyColumn == null || keyColumn.getDbMapping().length != 1;
			if (!generic && isLarge(keyColumn.getDbMapping()[0].getSQLType())) {
				return null;
			}
			if (generic) {
				for (Referrer flexTable : _flexTables) {
					if (isBinaryTable(flexTable) && hasValue(flexTable, keyAttribute, table, living)) {
						return null;
					}
				}
				select.add("SELECT " + branchSelect() + _sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + ", "
					+ _sql.columnRef(AbstractFlexDataManager.DATA_TYPE_DBNAME) + ", "
					+ _sql.columnRef(AbstractFlexDataManager.LONG_DATA_DBNAME) + ", "
					+ _sql.columnRef(AbstractFlexDataManager.DOUBLE_DATA_DBNAME) + ", "
					+ _sql.columnRef(AbstractFlexDataManager.VARCHAR_DATA_DBNAME)
					+ " FROM " + _sql.tableRef(AbstractFlexDataManager.FLEX_DATA_DB_NAME) + " WHERE ")
					.add(currentValues(keyAttribute, table, living));
			} else {
				select.add("SELECT " + branchSelect() + _sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + ", "
					+ _sql.columnRef(keyColumn.getDbMapping()[0].getDBName()) + " FROM " + table + " WHERE ")
					.add(living);
			}

			Map<List<Long>, Object> result = new HashMap<>();
			try (PreparedStatement statement = select.prepare(_connection); ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					int column = 1;
					long branch = _branchColumn == null ? TLContext.TRUNK_ID : rows.getLong(column++);
					long id = rows.getLong(column++);
					Object value;
					if (generic) {
						Object dataType = rows.getObject(column++);
						if (isLarge(dataType)) {
							return null;
						}
						List<Object> data = new ArrayList<>();
						data.add(dataType instanceof Number number ? Byte.valueOf(number.byteValue()) : dataType);
						boolean hasValue = isValue(dataType);
						data.add(rows.getObject(column++) instanceof Number number ? Long.valueOf(number.longValue()) : null);
						data.add(
							rows.getObject(column++) instanceof Number number ? Double.valueOf(number.doubleValue()) : null);
						data.add(rows.getString(column++));
						for (Object part : data.subList(1, data.size())) {
							hasValue |= part != null;
						}
						// A row with a type that needs data, but without data, is no value.
						value = hasValue ? data : null;
					} else {
						value = rows.getObject(column);
					}
					if (value != null) {
						result.put(Arrays.asList(branch, id), value);
					}
				}
			}
			if (generic && _hasEncryptedValues && !addEncryptedKeyValues(result, keyAttribute, table, living)) {
				return null;
			}
			return result;
		}

		/**
		 * Adds the encrypted current values of the given key attribute to the given values, in the
		 * representation of the values stored without encryption.
		 *
		 * @return Whether the values can be compared. A large text is no key.
		 */
		private boolean addEncryptedKeyValues(Map<List<Long>, Object> result, String keyAttribute, String table,
				Statement living) throws SQLException, UnreadableValuesException {
			boolean[] comparable = { true };
			readEncryptedValues(currentValues(SerializingTransformer.ENCODED_ATTRIBUTE, table, living),
				(branch, id) -> !result.containsKey(Arrays.asList(branch, id)),
				(branch, id, version) -> {
					Object value = version.values().get(keyAttribute);
					if (value == null) {
						return;
					}
					Object[] data = new Object[5];
					AbstractFlexDataManager.setData(0, data, value, 0, 1, 2, 3, 4);
					comparable[0] &= !isLarge(data[0]);
					result.put(Arrays.asList(branch, id), Arrays.asList(data).subList(0, 4));
					_encryptedKeys.add(keyAttribute);
				});
			return comparable[0];
		}

		/**
		 * The encrypted attribute values of the given object in all revisions.
		 */
		private List<EncryptedValuesMerge.Version> encryptedValues(StoredObject object)
				throws SQLException, UnreadableValuesException {
			List<EncryptedValuesMerge.Version> result = new ArrayList<>();
			readEncryptedValues(encryptedRows(object), (branch, id) -> true, (branch, id, version) -> result.add(version));
			return result;
		}

		/**
		 * The condition selecting the rows with the encrypted values of the given object.
		 */
		private Statement encryptedRows(StoredObject object) {
			return branch(new Statement()
				.add(_sql.columnRef(AbstractFlexDataManager.TYPE_DBNAME) + " = ? AND "
					+ _sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + " = ? AND "
					+ _sql.columnRef(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + " = ?",
					_table.getName(), object.id(), SerializingTransformer.ENCODED_ATTRIBUTE),
				object.branch());
		}

		/** Selection of objects by branch and identifier. */
		private interface ObjectFilter {
			boolean accept(long branch, long id);
		}

		/** Consumer of the encrypted values of an object. */
		private interface EncryptedValuesConsumer {
			void accept(long branch, long id, EncryptedValuesMerge.Version version) throws SQLException;
		}

		/**
		 * Reads the encrypted values in the rows matching the given condition.
		 *
		 * @param filter
		 *        Decides whether the values of an object are decrypted.
		 */
		private void readEncryptedValues(Statement condition, ObjectFilter filter, EncryptedValuesConsumer consumer)
				throws SQLException, UnreadableValuesException {
			AbstractBinaryAttribute content = binaryContent();
			Statement select = new Statement().add("SELECT " + branchSelect()
				+ _sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + ", "
				+ _sql.columnRef(BasicTypes.REV_MIN_DB_NAME) + ", " + _sql.columnRef(BasicTypes.REV_MAX_DB_NAME));
			int offset = _branchColumn == null ? 3 : 4;
			Map<DBAttribute, Integer> index = new HashMap<>();
			for (DBAttribute column : content.getDbMapping()) {
				select.add(", " + _sql.columnRef(column.getDBName()));
				index.put(column, Integer.valueOf(++offset));
			}
			select.add(" FROM " + _sql.tableRef(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME) + " WHERE ")
				.add(condition);
			try (PreparedStatement statement = select.prepare(_connection); ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					int column = 1;
					long branch = _branchColumn == null ? TLContext.TRUNK_ID : rows.getLong(column++);
					long id = rows.getLong(column++);
					if (!filter.accept(branch, id)) {
						continue;
					}
					long revMin = rows.getLong(column++);
					long revMax = rows.getLong(column);
					Map<String, Object> values;
					try {
						if (_codec == null) {
							_codec = new EncryptedValuesCodec();
						}
						values = _codec.decode(readContent(rows, content, index));
					} catch (IllegalStateException | IOException ex) {
						throw new UnreadableValuesException(id, ex.getMessage(), ex);
					}
					consumer.accept(branch, id, new EncryptedValuesMerge.Version(revMin, revMax, values));
				}
			}
		}

		/**
		 * The attribute storing the content in the table of binary values.
		 */
		private AbstractBinaryAttribute binaryContent() throws SQLException {
			if (_binaryType == null) {
				throw new SQLException("The stored schema does not contain the table '"
					+ AbstractFlexDataManager.FLEX_BINARY_DATA + "' with the encrypted attribute values.");
			}
			return (AbstractBinaryAttribute) _binaryType.getAttributeOrNull(AbstractFlexDataManager.CONTENT);
		}

		private BinaryData readContent(ResultSet rows, AbstractBinaryAttribute content, Map<DBAttribute, Integer> index)
				throws SQLException, IOException {
			BinaryData reference = BinaryColumnsStorage.fetchReference(rows, content, index::get);
			if (reference != null) {
				return reference;
			}
			DBAttribute data = content.getDataColumn();
			try (InputStream stream = data == null ? null : _sql.getBinaryStream(rows, index.get(data))) {
				if (stream == null) {
					throw new IOException("The row has no content.");
				}
				return BinaryDataFactory.createBinaryData(StreamUtilities.readStreamContents(stream));
			}
		}

		/**
		 * Whether the given object has a row in one of the generic attribute tables.
		 */
		private boolean hasGenericValues(StoredObject object) throws SQLException {
			for (Referrer flexTable : _flexTables) {
				Statement count =
					new Statement().add("SELECT COUNT(*) FROM " + _sql.tableRef(flexTable.table()) + " WHERE ");
				if (exists(refersTo(count, flexTable, object))) {
					return true;
				}
			}
			return false;
		}

		/**
		 * The condition selecting the current values of the given attribute of the living objects in
		 * a generic attribute table.
		 */
		private Statement currentValues(String attribute, String table, Statement living) {
			return new Statement()
				.add(_sql.columnRef(AbstractFlexDataManager.TYPE_DBNAME) + " = ?"
					+ " AND " + _sql.columnRef(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + " = ?"
					+ " AND " + _sql.columnRef(BasicTypes.REV_MAX_DB_NAME) + " = ?"
					+ " AND " + _sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + " IN (SELECT "
					+ _sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " FROM " + table + " WHERE ",
					_table.getName(), attribute, CURRENT)
				.add(living)
				.add(")");
		}

		/**
		 * Whether one of the living objects has a value of the given attribute in the given generic
		 * attribute table.
		 */
		private boolean hasValue(Referrer flexTable, String attribute, String table, Statement living)
				throws SQLException {
			Statement count = new Statement()
				.add("SELECT COUNT(*) FROM " + _sql.tableRef(flexTable.table()) + " WHERE ")
				.add(currentValues(attribute, table, living));
			return exists(count);
		}

		private static boolean isLarge(DBType columnType) {
			return columnType == DBType.CLOB || columnType == DBType.BLOB;
		}

		/**
		 * Whether the given type of a generic value marks a large text or a binary value.
		 */
		private static boolean isLarge(Object dataType) {
			if (!(dataType instanceof Number)) {
				return false;
			}
			byte type = ((Number) dataType).byteValue();
			return type == AbstractFlexDataManager.CLOB_TYPE || type == MoveFlexBinaryDataProcessor.BLOB_TYPE;
		}

		/**
		 * Whether the given type of a generic value is the value itself: Such a value has no data
		 * besides its type.
		 */
		private static boolean isValue(Object dataType) {
			if (!(dataType instanceof Number)) {
				return false;
			}
			switch (((Number) dataType).byteValue()) {
				case AbstractFlexDataManager.BOOLEAN_TRUE:
				case AbstractFlexDataManager.BOOLEAN_FALSE:
				case AbstractFlexDataManager.EMPTY_STRING_TYPE:
					return true;
				default:
					return false;
			}
		}

		private String branchSelect() {
			return _branchColumn == null ? "" : _sql.columnRef(_branchColumn) + ", ";
		}

		private void merge(StoredObject survivor, List<StoredObject> duplicates)
				throws SQLException, UnreadableValuesException {
			Set<MOClass> changed = new LinkedHashSet<>();
			for (StoredObject duplicate : duplicates) {
				takeOverGenericValues(survivor, duplicate);
				for (Reference reference : _references) {
					if (reference.role() == Role.OWNER) {
						Referrer referrer = reference.referrer();
						if (takeOver(referrer, survivor, duplicate, lastRevisions(referrer, survivor))) {
							changed.add(reference.owner());
						}
					}
				}
			}
			for (Reference reference : _references) {
				boolean updated = false;
				if (reference.role() == Role.LINK_VALUE) {
					updated = redirectLinks(reference, survivor, duplicates);
				} else if (reference.role() == Role.FOREIGN_KEY) {
					for (StoredObject duplicate : duplicates) {
						Statement update = new Statement()
							.add("UPDATE " + _sql.tableRef(reference.referrer().table()) + " SET "
								+ _sql.columnRef(reference.referrer().idColumn()) + " = ? WHERE ", survivor.id());
						int count = refersTo(update, reference.referrer(), duplicate).update(_connection);
						if (count > 0) {
							_log.info("Redirected " + count + " references '" + reference.reference().getName()
								+ "' in table '" + reference.owner().getName() + "'.");
						}
						updated |= count > 0;
					}
				}
				if (updated) {
					changed.add(reference.owner());
				}
			}
			for (StoredObject duplicate : duplicates) {
				Statement delete = new Statement()
					.add("DELETE FROM " + _sql.tableRef(_table.getDBMapping().getDBName()) + " WHERE "
						+ _sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?", duplicate.id());
				branch(delete, duplicate.branch()).update(_connection);
			}
			changed.add(_table);
			for (MOClass table : changed) {
				_context.invalidateXRef(table);
			}
		}

		/**
		 * Moves the values of the duplicate in the generic attribute tables to the survivor.
		 *
		 * <p>
		 * A value of the survivor counts in whichever table and form it is stored: An object may have
		 * plain values besides its encrypted ones.
		 * </p>
		 */
		private void takeOverGenericValues(StoredObject survivor, StoredObject duplicate)
				throws SQLException, UnreadableValuesException {
			if (!hasGenericValues(duplicate)) {
				return;
			}
			Map<Object, Long> lastRevisions = new HashMap<>();
			for (Referrer flexTable : _flexTables) {
				lastRevisions(flexTable, survivor).forEach((attribute, last) -> {
					if (!isEncryptedValues(flexTable, attribute)) {
						lastRevisions.merge(attribute, last, Math::max);
					}
				});
			}
			List<EncryptedValuesMerge.Version> survivorValues = List.of();
			List<EncryptedValuesMerge.Version> duplicateValues = List.of();
			if (_hasEncryptedValues) {
				survivorValues = encryptedValues(survivor);
				duplicateValues = encryptedValues(duplicate);
				for (EncryptedValuesMerge.Version version : survivorValues) {
					for (String attribute : version.values().keySet()) {
						lastRevisions.merge(attribute, Long.valueOf(version.revMax()), Math::max);
					}
				}
			}

			for (Referrer flexTable : _flexTables) {
				takeOver(flexTable, survivor, duplicate, lastRevisions);
			}

			EncryptedValuesMerge plan = EncryptedValuesMerge.plan(survivorValues, duplicateValues, lastRevisions);
			for (EncryptedValuesMerge.Version version : plan.getDeletions()) {
				new Statement()
					.add("DELETE FROM " + _sql.tableRef(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME) + " WHERE ")
					.add(encryptedRows(survivor))
					.add(" AND " + _sql.columnRef(BasicTypes.REV_MAX_DB_NAME) + " = ?", version.revMax())
					.update(_connection);
			}
			for (EncryptedValuesMerge.Version version : plan.getInsertions()) {
				insertEncryptedValues(survivor, version);
			}
			if (!plan.getAttributes().isEmpty()) {
				_log.info("Took over the encrypted values of object " + duplicate.id() + " in the attributes "
					+ plan.getAttributes() + ".");
			}
		}

		/**
		 * Whether the given attribute of the given table holds the encrypted values of an object.
		 */
		private static boolean isEncryptedValues(Referrer referrer, Object attribute) {
			return isBinaryTable(referrer) && SerializingTransformer.ENCODED_ATTRIBUTE.equals(attribute);
		}

		private void insertEncryptedValues(StoredObject object, EncryptedValuesMerge.Version version)
				throws SQLException {
			AbstractBinaryAttribute content = binaryContent();
			DBAttribute[] contentColumns = content.getDbMapping();
			Object[] contentValues = BinaryColumnsStorage.columnValues(content, _codec.encode(version.values()));

			List<Object> keys = new ArrayList<>();
			if (_branchColumn != null) {
				keys.add(object.branch());
			}
			keys.addAll(List.of(object.id(), _table.getName(), SerializingTransformer.ENCODED_ATTRIBUTE,
				version.revMin(), version.revMax()));
			StringBuilder sql = new StringBuilder("INSERT INTO "
				+ _sql.tableRef(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME) + " (" + branchSelect()
				+ _sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + ", "
				+ _sql.columnRef(AbstractFlexDataManager.TYPE_DBNAME) + ", "
				+ _sql.columnRef(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + ", "
				+ _sql.columnRef(BasicTypes.REV_MIN_DB_NAME) + ", " + _sql.columnRef(BasicTypes.REV_MAX_DB_NAME));
			for (DBAttribute column : contentColumns) {
				sql.append(", ").append(_sql.columnRef(column.getDBName()));
			}
			sql.append(") VALUES (?").append(", ?".repeat(keys.size() + contentColumns.length - 1)).append(")");
			try (PreparedStatement statement = _connection.prepareStatement(sql.toString())) {
				int index = 1;
				for (Object key : keys) {
					statement.setObject(index++, key);
				}
				for (int n = 0; n < contentColumns.length; n++) {
					_sql.setFromJava(statement, contentValues[n], index++, contentColumns[n].getSQLType());
				}
				statement.executeUpdate();
			}
		}

		/**
		 * The last revision in which the given object has a value in the given table by attribute.
		 */
		private Map<Object, Long> lastRevisions(Referrer referrer, StoredObject object) throws SQLException {
			String attribute = referrer.attributeColumn() == null ? null : _sql.columnRef(referrer.attributeColumn());
			Map<Object, Long> result = new HashMap<>();
			Statement last = new Statement()
				.add("SELECT " + (attribute == null ? "" : attribute + ", ") + "MAX("
					+ _sql.columnRef(BasicTypes.REV_MAX_DB_NAME) + ") FROM " + _sql.tableRef(referrer.table())
					+ " WHERE ");
			refersTo(last, referrer, object);
			if (attribute != null) {
				last.add(" GROUP BY " + attribute);
			}
			try (PreparedStatement statement = last.prepare(_connection); ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					int column = 1;
					Object key = attribute == null ? "" : rows.getObject(column++);
					long max = rows.getLong(column);
					if (!rows.wasNull()) {
						result.put(key, Long.valueOf(max));
					}
				}
			}
			return result;
		}

		/**
		 * Moves the current values of the duplicate to the survivor for each attribute, in which
		 * the survivor has no current value, and deletes the other values of the duplicate.
		 *
		 * @param survivorValues
		 *        The last revision of the values of the survivor by attribute. The attributes taken
		 *        over are added.
		 * @return Whether rows were changed.
		 */
		private boolean takeOver(Referrer referrer, StoredObject survivor, StoredObject duplicate,
				Map<Object, Long> survivorValues) throws SQLException {
			String table = _sql.tableRef(referrer.table());
			String revMax = _sql.columnRef(BasicTypes.REV_MAX_DB_NAME);
			String revMin = _sql.columnRef(BasicTypes.REV_MIN_DB_NAME);
			String attribute = referrer.attributeColumn() == null ? null : _sql.columnRef(referrer.attributeColumn());

			List<Object> attributes = new ArrayList<>();
			if (attribute == null) {
				attributes.add("");
			} else {
				Statement current = new Statement().add("SELECT DISTINCT " + attribute + " FROM " + table + " WHERE ");
				refersTo(current, referrer, duplicate).add(" AND " + revMax + " = ?", CURRENT);
				try (PreparedStatement statement = current.prepare(_connection);
						ResultSet rows = statement.executeQuery()) {
					while (rows.next()) {
						attributes.add(rows.getObject(1));
					}
				}
			}

			int changed = 0;
			for (Object key : attributes) {
				Long survivorMax = survivorValues.get(key);
				if (CURRENT.equals(survivorMax) || isEncryptedValues(referrer, key)) {
					continue;
				}
				Statement update = new Statement()
					.add("UPDATE " + table + " SET " + _sql.columnRef(referrer.idColumn()) + " = ?", survivor.id());
				if (survivorMax != null) {
					update.add(", " + revMin + " = CASE WHEN " + revMin + " > ? THEN " + revMin + " ELSE ? END",
						survivorMax, Long.valueOf(survivorMax.longValue() + 1));
				}
				update.add(" WHERE ");
				refersTo(update, referrer, duplicate).add(" AND " + revMax + " = ?", CURRENT);
				if (attribute != null) {
					update.add(" AND " + attribute + " = ?", key);
				}
				changed += update.update(_connection);
				survivorValues.put(key, CURRENT);
			}

			Statement delete = new Statement().add("DELETE FROM " + table + " WHERE ");
			int deleted = refersTo(delete, referrer, duplicate).update(_connection);
			if (changed > 0 || deleted > 0) {
				_log.info("Took over " + changed + " and deleted " + deleted + " values of object " + duplicate.id()
					+ " in table '" + referrer.table() + "'.");
			}
			return changed > 0 || deleted > 0;
		}

		/**
		 * Redirects the links pointing to one of the duplicates to the survivor.
		 *
		 * @return Whether rows were changed.
		 */
		private boolean redirectLinks(Reference value, StoredObject survivor, List<StoredObject> duplicates)
				throws SQLException {
			Referrer referrer = value.referrer();
			String table = _sql.tableRef(referrer.table());
			String id = _sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME);
			String revMin = _sql.columnRef(BasicTypes.REV_MIN_DB_NAME);
			String revMax = _sql.columnRef(BasicTypes.REV_MAX_DB_NAME);
			String valueId = _sql.columnRef(referrer.idColumn());
			MOReference ownerEnd = reference(value.owner(), DBKnowledgeAssociation.REFERENCE_SOURCE_NAME);
			DBAttribute valueRevision = value.reference().getColumn(ReferencePart.revision);

			Statement select = new Statement()
				.add("SELECT " + id + ", " + revMin + ", " + revMax + ", "
					+ _sql.columnRef(ownerEnd.getColumn(ReferencePart.name).getDBName()) + ", " + valueId
					+ (referrer.attributeColumn() == null ? "" : ", " + _sql.columnRef(referrer.attributeColumn()))
					+ (valueRevision == null ? "" : ", " + _sql.columnRef(valueRevision.getDBName()))
					+ " FROM " + table + " WHERE " + valueId + " IN (?", survivor.id());
			for (StoredObject duplicate : duplicates) {
				select.add(", ?", duplicate.id());
			}
			select.add(")");
			if (referrer.typeColumn() != null) {
				select.add(" AND " + _sql.columnRef(referrer.typeColumn()) + " = ?", _table.getName());
			}
			branch(select, survivor.branch());

			List<LinkRedirection.Link> links = new ArrayList<>();
			try (PreparedStatement statement = select.prepare(_connection); ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					int column = 6;
					long attribute = referrer.attributeColumn() == null ? 0 : rows.getLong(column++);
					long revision = valueRevision == null ? 0 : rows.getLong(column);
					links.add(new LinkRedirection.Link(survivor.branch(), rows.getLong(1), rows.getLong(2),
						rows.getLong(3), rows.getLong(4), attribute, revision, rows.getLong(5)));
				}
			}

			LinkRedirection plan = LinkRedirection.plan(links, survivor.id(), _bags);
			for (LinkRedirection.Link link : plan.getDeletions()) {
				Statement delete = new Statement().add("DELETE FROM " + table + " WHERE ");
				row(delete, link).update(_connection);
			}
			for (LinkRedirection.Update update : plan.getUpdates()) {
				Statement statement = new Statement()
					.add("UPDATE " + table + " SET " + valueId + " = ?, " + revMin + " = ? WHERE ", survivor.id(),
						update.revMin());
				row(statement, update.link()).update(_connection);
			}
			if (plan.getDeletions().isEmpty() && plan.getUpdates().isEmpty()) {
				return false;
			}
			_log.info("Redirected " + plan.getUpdates().size() + " and deleted " + plan.getDeletions().size()
				+ " of " + links.size() + " links in table '" + value.owner().getName() + "'.");
			return true;
		}

		/**
		 * Adds the condition selecting the given row of a link table.
		 */
		private Statement row(Statement statement, LinkRedirection.Link link) {
			statement.add(_sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ? AND "
				+ _sql.columnRef(BasicTypes.REV_MAX_DB_NAME) + " = ?", link.id(), link.revMax());
			return branch(statement, link.branch());
		}

		/**
		 * Adds the condition selecting the rows of the given referrer that reference the given
		 * object.
		 */
		private Statement refersTo(Statement statement, Referrer referrer, StoredObject object) {
			statement.add(_sql.columnRef(referrer.idColumn()) + " = ?", object.id());
			if (referrer.typeColumn() != null) {
				statement.add(" AND " + _sql.columnRef(referrer.typeColumn()) + " = ?", _table.getName());
			}
			return branch(statement, object.branch());
		}

		private Statement branch(Statement statement, long branch) {
			if (_branchColumn != null) {
				statement.add(" AND " + _sql.columnRef(_branchColumn) + " = ?", branch);
			}
			return statement;
		}

		private static Long id(TLID id) {
			return Long.valueOf(((LongID) id).longValue());
		}

	}

}
