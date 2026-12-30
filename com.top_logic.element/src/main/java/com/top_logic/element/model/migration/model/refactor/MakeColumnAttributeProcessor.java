/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.io.IOException;
import java.io.InputStream;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.attr.AbstractBinaryAttribute;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.attr.storage.BinaryColumnsStorage;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.element.model.migration.model.refactor.MakeFlexAttributeProcessor.TypesConfig;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.processors.BinaryContentMigration;
import com.top_logic.knowledge.service.migration.processors.BinaryPlacement;
import com.top_logic.model.migration.data.MigrationException;

/**
 * {@link MigrationProcessor} moving attribute values from the flex data table to a column in the
 * object table.
 *
 * <p>
 * Each revision of an object reads the same value as before: if a value starts or ends within the
 * revisions of a row, the row is split. The values are moved in chunks.
 * </p>
 * 
 * <p>
 * If the database does not have the table, there are no objects whose values could be moved. This is
 * the case for the table of a module the application did not contain so far: it is created after the
 * migrations, with all its columns.
 * </p>
 * 
 * @see MakeFlexAttributeProcessor
 */
public class MakeColumnAttributeProcessor extends AbstractConfiguredInstance<MakeColumnAttributeProcessor.Config<?>>
		implements MigrationProcessor {

	/**
	 * Configuration options for {@link MakeColumnAttributeProcessor}.
	 */
	@TagName("make-column-attribute")
	public interface Config<I extends MakeColumnAttributeProcessor> extends PolymorphicConfiguration<I>, TypesConfig {
		/**
		 * Name of the table to store column values to.
		 */
		@Name("table")
		@Mandatory
		String getTable();

		/**
		 * Name of the column to store attribute values to.
		 * 
		 * <p>
		 * If not given, the same name as the {@link #getAttribute()} is used.
		 * </p>
		 */
		@Name("column")
		@Nullable
		String getColumn();

		/**
		 * Name of the flex attribute to take values from.
		 */
		@Name("attribute")
		@Mandatory
		String getAttribute();

		/**
		 * Whether data in flex table must not be deleted.
		 */
		boolean isDoNotDeleteDataFromFlexTable();

		/**
		 * Converter to convert values before they are stored to the column.
		 */
		PolymorphicConfiguration<? extends ValueConverter> getValueConverter();

	}

	/**
	 * Converter that converts the given value to store to given column.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface ValueConverter {

		/**
		 * Converts the given value.
		 * 
		 * @param log
		 *        Log to write messages to.
		 * @param sqlDialect
		 *        SQL dialect of the database.
		 * @param column
		 *        the column to which the object will be stored.
		 * @param value
		 *        The value to store.
		 * @return Converted value.
		 */
		Object convert(Log log, DBHelper sqlDialect, DBAttribute column, Object value) throws SQLException;
	}

	private ValueConverter _valueConverter;

	/**
	 * Creates a {@link MakeColumnAttributeProcessor} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public MakeColumnAttributeProcessor(InstantiationContext context, Config<?> config) {
		super(context, config);
		_valueConverter = context.getInstance(config.getValueConverter());
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		Config<?> config = getConfig();
		String tableName = config.getTable();

		String typeNames =
			config.getTypes().stream().map(t -> "'" + t.getName() + "'").collect(Collectors.joining(", "));
		String columnName = config.getColumn();
		String attributeName = config.getAttribute();
		if (columnName == null) {
			columnName = attributeName;
		}

		log.info("Moving values of type " + typeNames + " from flex attribute '" + attributeName + "' to column '"
				+ columnName + "' in table '" + tableName + "'.");

		MORepository repository = context.getPersistentRepository();
		MOStructure table = (MOStructure) repository.getTypeOrNull(tableName);
		if (table == null) {
			log.info("Table '" + tableName + "' does not exist, no values to move for attribute '" + attributeName
				+ "'.", Log.WARN);
			return;
		}
		MOStructure flexTable = (MOStructure) repository.getMetaObject(AbstractFlexDataManager.FLEX_DATA);

		MOAttribute column = table.getAttribute(columnName);
		if (column == null) {
			log.info("Column '" + columnName + "' of table '" + tableName + "' does not exist, ignoring.", Log.WARN);
			return;
		}
		if (column instanceof AbstractBinaryAttribute binaryColumn) {
			moveBinaryValues(context, log, connection, repository, table, binaryColumn, attributeName);
			return;
		}
		if (column.getMetaObject() == MOPrimitive.BLOB) {
			log.error("Trying to move flex values to the plain BLOB column '" + columnName + "' of table '"
				+ tableName + "', migrate the column to a binary attribute kind first.");
			return;
		}
		if (column.getDbMapping().length != 1) {
			log.error("Trying to move flex values to column '" + columnName + "' of table '" + tableName
					+ "' with non-trivial DB mapping of size " + column.getDbMapping().length + ".");
			return;
		}

		DBAttribute dbColumn = column.getDbMapping()[0];
		try {
			DBHelper sqlDialect = connection.getSQLDialect();
			move(context, log, connection, table, flexTable, FlexToColumnMove.flexDataReader(sqlDialect),
				new ValuesToColumnsMove.Target() {
					private final DBAttribute[] _columns = { dbColumn };

					@Override
					public DBAttribute[] getColumns() {
						return _columns;
					}

					@Override
					public Object[] getColumnValues(Object value) throws SQLException {
						return new Object[] { _valueConverter == null ? value
							: _valueConverter.convert(log, sqlDialect, dbColumn, value) };
					}
				});
		} catch (SQLException | IOException | MigrationException ex) {
			log.error(
				"Failed to move values for attribute '" + attributeName + "' from flex data to column '" + columnName
						+ "' in '" + tableName + "': " + ex.getMessage(),
				ex);
		}
	}

	private void move(MigrationContext context, Log log, PooledConnection connection, MOStructure table,
			MOStructure sourceTable, FlexToColumnMove.ValueReader reader, ValuesToColumnsMove.Target target)
			throws SQLException, IOException, MigrationException {
		Set<TLID> changedTypes = MakeFlexAttributeProcessor.resolveObjectTypeIds(context, connection, getConfig());
		log.info("Moving values of objects with concrete type IDs: " + changedTypes);

		FlexToColumnMove move =
			new FlexToColumnMove(context, log, connection, table, sourceTable.getDBMapping().getDBName(), reader,
				Collections.singleton(getConfig().getAttribute()), (type, attribute) -> target);
		move.setTypes(changedTypes);
		move.setKeepSource(getConfig().isDoNotDeleteDataFromFlexTable());
		move.move();
	}

	/**
	 * Moves the values of a dynamic binary attribute from the table of dynamic binary values to the
	 * columns of a binary attribute of the object table.
	 *
	 * <p>
	 * Content is stored as the target attribute requires: content in a blob store is referenced,
	 * if the target stores content in the same store, and uploaded otherwise; inline content is
	 * read from the table of dynamic binary values when it is written.
	 * </p>
	 */
	private void moveBinaryValues(MigrationContext context, Log log, PooledConnection connection,
			MORepository repository, MOStructure table, AbstractBinaryAttribute target, String attributeName) {
		try {
			MOStructure binaryTable =
				(MOStructure) repository.getTypeOrNull(AbstractFlexDataManager.FLEX_BINARY_DATA);
			if (binaryTable == null
				|| !DBSchemaUtils.exists(connection, binaryTable.getDBMapping().getDBName())) {
				log.info("No table of dynamic binary values, nothing to move for attribute '" + attributeName + "'.");
				return;
			}
			BinaryPlacement placement = BinaryPlacement.of(target);
			move(context, log, connection, table, binaryTable,
				new BinaryReader(connection, table, binaryTable, context.hasBranchSupport()),
				new ValuesToColumnsMove.Target() {
					@Override
					public DBAttribute[] getColumns() {
						return target.getDbMapping();
					}

					@Override
					public Object[] getColumnValues(Object value) throws SQLException, IOException {
						return BinaryColumnsStorage.columnValues(target,
							BinaryContentMigration.place((BinaryData) value, placement));
					}
				});
		} catch (SQLException | IOException | MigrationException ex) {
			log.error(
				"Failed to move binary values for attribute '" + attributeName + "' to column '" + target.getName()
					+ "' in '" + table.getName() + "': " + ex.getMessage(),
				ex);
		}
	}

	/**
	 * Access to the table of dynamic binary values.
	 */
	private static final class BinaryReader implements FlexToColumnMove.ValueReader {

		private final PooledConnection _connection;

		private final MOStructure _table;

		private final MOStructure _binaryTable;

		private final boolean _hasBranch;

		private final AbstractBinaryAttribute _content;

		private final List<DBAttribute> _columns = new ArrayList<>();

		BinaryReader(PooledConnection connection, MOStructure table, MOStructure binaryTable, boolean hasBranch) {
			_connection = connection;
			_table = table;
			_binaryTable = binaryTable;
			_hasBranch = hasBranch;
			_content = (AbstractBinaryAttribute) binaryTable.getAttribute(AbstractFlexDataManager.CONTENT);
			for (DBAttribute column : _content.getDbMapping()) {
				if (column != _content.getDataColumn()) {
					_columns.add(column);
				}
			}
		}

		@Override
		public List<String> getColumns() {
			return _columns.stream().map(DBAttribute::getDBName).collect(Collectors.toList());
		}

		@Override
		public Object read(ResultSet result, int index, ValuesToColumnsMove.SourceValue source) throws SQLException {
			long size = result.getLong(index + _columns.indexOf(_content.getSizeColumn()));
			if (result.wasNull()) {
				return null;
			}
			BinaryData reference =
				BinaryColumnsStorage.fetchReference(result, _content, column -> index + _columns.indexOf(column));
			if (reference != null) {
				return reference;
			}
			return new FlexContent(_connection, _binaryTable, _content.getDataColumn(), _hasBranch,
				source.getBranch(), _table.getName(), source.getId(), source.getRevMax(), source.getAttribute(), size,
				result.getString(index + _columns.indexOf(_content.getContentTypeColumn())),
				result.getString(index + _columns.indexOf(_content.getNameColumn())));
		}

	}

	/**
	 * Inline content of a row of the table of dynamic binary values, read when it is accessed.
	 */
	private static final class FlexContent extends AbstractBinaryData {

		private final PooledConnection _connection;

		private final MOStructure _binaryTable;

		private final DBAttribute _dataColumn;

		private final boolean _hasBranch;

		private final long _branch;

		private final String _objectType;

		private final TLID _objectId;

		private final long _revMax;

		private final String _attribute;

		private final long _size;

		private final String _contentType;

		private final String _name;

		FlexContent(PooledConnection connection, MOStructure binaryTable, DBAttribute dataColumn, boolean hasBranch,
				long branch, String objectType, TLID objectId, long revMax, String attribute, long size,
				String contentType, String name) {
			_connection = connection;
			_binaryTable = binaryTable;
			_dataColumn = dataColumn;
			_hasBranch = hasBranch;
			_branch = branch;
			_objectType = objectType;
			_objectId = objectId;
			_revMax = revMax;
			_attribute = attribute;
			_size = size;
			_contentType = contentType;
			_name = name;
		}

		@Override
		public long getSize() {
			return _size;
		}

		@Override
		public String getContentType() {
			return _contentType;
		}

		@Override
		public String getName() {
			return _name;
		}

		@Override
		public InputStream getStream() throws IOException {
			try {
				DBHelper sqlDialect = _connection.getSQLDialect();
				SQLExpression condition = and(
					eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME), literalString(_objectType)),
					eqSQL(column(AbstractFlexDataManager.IDENTIFIER_DBNAME), literal(DBType.ID, _objectId)),
					eqSQL(column(BasicTypes.REV_MAX_DB_NAME), literal(DBType.LONG, Long.valueOf(_revMax))),
					eqSQL(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), literalString(_attribute)));
				if (_hasBranch) {
					condition = and(
						eqSQL(column(AbstractFlexDataManager.BRANCH_DBNAME), literal(DBType.LONG, Long.valueOf(_branch))),
						condition);
				}
				CompiledStatement select = query(
					select(columns(columnDef(_dataColumn.getDBName())),
						table(_binaryTable.getDBMapping().getDBName()), condition)).toSql(sqlDialect);
				try (ResultSet result = select.executeQuery(_connection)) {
					if (!result.next()) {
						throw new IOException("Binary value of attribute '" + _attribute + "' of object '"
							+ _objectId + "' not found.");
					}
					try (InputStream content = sqlDialect.getBinaryStream(result, 1)) {
						return BinaryDataFactory.createBinaryData(content, _size, _contentType, _name).getStream();
					}
				}
			} catch (SQLException ex) {
				throw new IOException("Reading binary value of attribute '" + _attribute + "' of object '"
					+ _objectId + "' failed.", ex);
			}
		}

	}

}
