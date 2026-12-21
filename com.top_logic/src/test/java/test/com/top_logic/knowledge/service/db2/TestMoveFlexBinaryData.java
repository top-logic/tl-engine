/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import junit.framework.Test;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.schema.setup.config.TypeProvider;
import com.top_logic.basic.db.sql.SQLAddColumn;
import com.top_logic.basic.db.sql.SQLFactory;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.blob.BlobBinaryData;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.attr.AbstractBinaryAttribute;
import com.top_logic.dob.ex.DuplicateTypeException;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.migration.processors.MoveFlexBinaryDataProcessor;
import com.top_logic.util.TLContext;

/**
 * Test of {@link MoveFlexBinaryDataProcessor}.
 *
 * <p>
 * Binary values are inserted with plain SQL into the generic table of dynamic attribute values,
 * extended by the BLOB column it had before binary values were stored in a table of their own.
 * </p>
 *
 * <p>
 * A second pair of tables of the same layout, as the journal of changes uses them, tests the
 * configuration of the source and target type.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestMoveFlexBinaryData extends AbstractBinaryMigrationTest {

	private static final String ATTR = "dynBinary";

	/** Name of the type of a second table of dynamic attribute values. */
	private static final String VALUE_TYPE = "TestMoveValue";

	/** Name of the type of a second table of dynamic binary values. */
	private static final String BINARY_VALUE_TYPE = "TestMoveBinaryValue";

	/**
	 * A second pair of a table of dynamic attribute values and a table of dynamic binary values, as
	 * the journal of changes creates them.
	 */
	private static final TypeProvider VALUE_TYPES = (log, typeFactory, typeRepository) -> {
		try {
			typeRepository.addMetaObject(
				AbstractFlexDataManager.createFlexDataType(VALUE_TYPE, null, typeRepository.multipleBranches(),
					typeRepository.branchLast()));
			typeRepository.addMetaObject(AbstractFlexDataManager.createFlexBinaryDataType(BINARY_VALUE_TYPE, null,
				typeRepository.multipleBranches(), typeRepository.branchLast()));
		} catch (DuplicateTypeException ex) {
			throw new AssertionError(ex);
		}
	};

	@Override
	protected TypeProvider sourceTypes() {
		return VALUE_TYPES;
	}

	@Override
	protected TypeProvider targetTypes() {
		return VALUE_TYPES;
	}

	/** Binary rows are moved with their revision ranges and the generic table loses its BLOB column. */
	public void testMove() throws Exception {
		byte[] v1 = randomContent(3000);
		byte[] v2 = randomContent(80 * 1024);

		Transaction tx1 = begin();
		KnowledgeObject item = newE("e1");
		commit(tx1);
		Revision r1 = tx1.getCommitRevision();

		Transaction tx2 = begin();
		item.setAttributeValue(A1_NAME, "changed");
		commit(tx2);
		Revision r2 = tx2.getCommitRevision();

		addBlobColumn();
		insertBinaryRow(item.tId(), r1.getCommitNumber(), r2.getCommitNumber() - 1, v1, Long.valueOf(v1.length),
			"text/plain", "v1.txt");
		// Without size and content type.
		insertBinaryRow(item.tId(), r2.getCommitNumber(), Revision.CURRENT_REV, v2, null, null, null);

		// The table of binary values is created by the migration.
		dropBinaryTable();

		migrate(processor(""), emptySchema());

		assertFalse(hasBlobColumn());
		assertEquals(0, countBinaryFlexRows());

		refetchNode2();
		KnowledgeItem node2Item = node2Item(item);
		BinaryData current = (BinaryData) node2Item.getAttributeValue(ATTR);
		assertFalse("Content is kept inline.", current instanceof BlobBinaryData);
		assertContent(v2, BinaryData.CONTENT_TYPE_OCTET_STREAM, BinaryData.NO_NAME, current);

		KnowledgeItem historic = HistoryUtils.getKnowledgeItem(
			HistoryUtils.getHistoryManager(kbNode2()).getRevision(r1.getCommitNumber()), node2Item);
		assertContent(v1, "text/plain", "v1.txt", (BinaryData) historic.getAttributeValue(ATTR));
	}

	/** Content from the threshold on is uploaded to the configured store. */
	public void testUpload() throws Exception {
		byte[] small = randomContent(500);
		byte[] large = randomContent(5000);

		Transaction tx1 = begin();
		KnowledgeObject smallItem = newE("small");
		KnowledgeObject largeItem = newE("large");
		commit(tx1);
		long rev = tx1.getCommitRevision().getCommitNumber();

		addBlobColumn();
		insertBinaryRow(smallItem.tId(), rev, Revision.CURRENT_REV, small, Long.valueOf(small.length), "a/b",
			"small");
		insertBinaryRow(largeItem.tId(), rev, Revision.CURRENT_REV, large, Long.valueOf(large.length), "a/b",
			"large");

		migrate(processor(MoveFlexBinaryDataProcessor.Config.UPLOAD + "='true' "
			+ MoveFlexBinaryDataProcessor.Config.STORE + "='" + OTHER_STORE + "' "
			+ MoveFlexBinaryDataProcessor.Config.THRESHOLD + "='1KB'"), emptySchema());

		refetchNode2();
		BinaryData smallValue = (BinaryData) node2Item(smallItem).getAttributeValue(ATTR);
		assertFalse(smallValue instanceof BlobBinaryData);
		assertContent(small, "a/b", "small", smallValue);
		BinaryData largeValue = (BinaryData) node2Item(largeItem).getAttributeValue(ATTR);
		assertTrue(largeValue instanceof BlobBinaryData);
		assertEquals(OTHER_STORE, ((BlobBinaryData) largeValue).getStoreName());
		assertContent(large, "a/b", "large", largeValue);
	}

	/** Binary values of a configured pair of tables are moved into the configured binary table. */
	public void testMoveConfiguredTables() throws Exception {
		byte[] v1 = randomContent(2000);

		Transaction tx1 = begin();
		KnowledgeObject item = newE("e1");
		commit(tx1);
		long rev = tx1.getCommitRevision().getCommitNumber();

		String valueTable = dbName(VALUE_TYPE);
		String binaryTable = dbName(BINARY_VALUE_TYPE);
		addBlobColumn(valueTable);
		insertBinaryRow(valueTable, item.tId(), rev, Revision.CURRENT_REV, v1, Long.valueOf(v1.length),
			"text/plain", "v1.txt");
		dropTable(binaryTable);

		migrate(configuredProcessor(VALUE_TYPE, BINARY_VALUE_TYPE), emptySchema());

		assertFalse(hasBlobColumn(valueTable));
		assertEquals(0, countBinaryFlexRows(valueTable));
		assertEquals(v1, readContent(binaryTable, item.tId()));

		// The generic table of dynamic attribute values is not touched.
		assertEquals(0, countBinaryFlexRows(AbstractFlexDataManager.FLEX_DATA_DB_NAME));
	}

	/** Without a source table, the target table is created and nothing is moved. */
	public void testMissingSourceTable() throws Exception {
		String valueTable = dbName(VALUE_TYPE);
		String binaryTable = dbName(BINARY_VALUE_TYPE);
		dropTable(valueTable);
		try {
			dropTable(binaryTable);

			BufferingProtocol log = migrate(configuredProcessor(VALUE_TYPE, BINARY_VALUE_TYPE), emptySchema());

			assertTrue(exists(binaryTable));
			assertFalse(exists(valueTable));
			assertTrue(log.getInfos().toString(), log.getInfos().stream().anyMatch(m -> m.contains(valueTable)));
		} finally {
			createTable(VALUE_TYPE);
		}
	}

	/** Without a target type in the schema, nothing is done. */
	public void testMissingTargetType() throws Exception {
		String valueTable = dbName(VALUE_TYPE);
		addBlobColumn(valueTable);

		migrate(configuredProcessor(VALUE_TYPE, "NoSuchType"), emptySchema());

		assertTrue(hasBlobColumn(valueTable));
	}

	private static String configuredProcessor(String sourceType, String targetType) {
		return processor(MoveFlexBinaryDataProcessor.Config.SOURCE_TYPE + "='" + sourceType + "' "
			+ MoveFlexBinaryDataProcessor.Config.TARGET_TYPE + "='" + targetType + "'");
	}

	private String dbName(String typeName) {
		return ((MOStructure) kb().getMORepository().getTypeOrNull(typeName)).getDBMapping().getDBName();
	}

	private boolean exists(String tableName) throws SQLException {
		PooledConnection connection = kb().getConnectionPool().borrowReadConnection();
		try {
			return DBSchemaUtils.exists(connection, tableName);
		} finally {
			kb().getConnectionPool().releaseReadConnection(connection);
		}
	}

	private void createTable(String typeName) throws SQLException {
		if (exists(dbName(typeName))) {
			return;
		}
		PooledConnection connection = kb().getConnectionPool().borrowWriteConnection();
		try {
			DBSchema schema = DBSchemaFactory.createDBSchema();
			schema.setName(null);
			DBTable table = SchemaSetup.createTable((MOClass) kb().getMORepository().getTypeOrNull(typeName));
			schema.getTables().add(table);
			DBSchemaUtils.create(connection, table);
			connection.commit();
		} finally {
			kb().getConnectionPool().releaseWriteConnection(connection);
		}
	}

	private byte[] readContent(String binaryTable, ObjectKey key) throws SQLException {
		MOStructure binaryType = (MOStructure) kb().getMORepository().getTypeOrNull(BINARY_VALUE_TYPE);
		AbstractBinaryAttribute content =
			(AbstractBinaryAttribute) binaryType.getAttribute(AbstractFlexDataManager.CONTENT);
		PooledConnection connection = kb().getConnectionPool().borrowReadConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement(
				"SELECT " + sql.columnRef(content.getDataColumn().getDBName()) + " FROM "
					+ sql.tableRef(binaryTable) + " WHERE " + sql.columnRef(AbstractFlexDataManager.ATTRIBUTE_DBNAME)
					+ " = ? AND " + sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + " = ?")) {
				statement.setString(1, ATTR);
				IdentifierUtil.setId(statement, 2, key.getObjectName());
				try (ResultSet result = statement.executeQuery()) {
					assertTrue(result.next());
					byte[] data = result.getBytes(1);
					assertFalse(result.next());
					return data;
				}
			}
		} finally {
			kb().getConnectionPool().releaseReadConnection(connection);
		}
	}

	private static String processor(String settings) {
		return "<processor class='" + MoveFlexBinaryDataProcessor.class.getName() + "' " + settings + "/>";
	}

	private static SchemaConfiguration emptySchema() {
		return null;
	}

	private boolean multipleBranches() {
		return kb().getMORepository().multipleBranches();
	}

	private void addBlobColumn() throws SQLException {
		addBlobColumn(AbstractFlexDataManager.FLEX_DATA_DB_NAME);
	}

	private void addBlobColumn(String tableName) throws SQLException {
		if (hasBlobColumn(tableName)) {
			return;
		}
		PooledConnection connection = kb().getConnectionPool().borrowWriteConnection();
		try {
			SQLAddColumn addColumn =
				SQLFactory.addColumn(table(tableName),
					MoveFlexBinaryDataProcessor.BLOB_DATA_DB_NAME, DBType.BLOB);
			addColumn.setMandatory(false);
			query(addColumn).toSql(connection.getSQLDialect()).executeUpdate(connection);
			connection.commit();
		} finally {
			kb().getConnectionPool().releaseWriteConnection(connection);
		}
	}

	private void dropBinaryTable() throws SQLException {
		dropTable(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME);
	}

	private void dropTable(String tableName) throws SQLException {
		PooledConnection connection = kb().getConnectionPool().borrowWriteConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement(
				"DROP TABLE " + sql.tableRef(tableName))) {
				statement.executeUpdate();
			}
			connection.commit();
		} finally {
			kb().getConnectionPool().releaseWriteConnection(connection);
		}
	}

	private boolean hasBlobColumn() throws SQLException {
		return hasBlobColumn(AbstractFlexDataManager.FLEX_DATA_DB_NAME);
	}

	private boolean hasBlobColumn(String tableName) throws SQLException {
		DBTable table = DBSchemaUtils.extractTable(kb().getConnectionPool(), DBSchemaFactory.createDBSchema(),
			tableName);
		for (DBColumn column : table.getColumns()) {
			if (MoveFlexBinaryDataProcessor.BLOB_DATA_DB_NAME.equalsIgnoreCase(column.getDBName())) {
				return true;
			}
		}
		return false;
	}

	private int countBinaryFlexRows() throws SQLException {
		return countBinaryFlexRows(AbstractFlexDataManager.FLEX_DATA_DB_NAME);
	}

	private int countBinaryFlexRows(String tableName) throws SQLException {
		PooledConnection connection = kb().getConnectionPool().borrowReadConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement(
				"SELECT COUNT(*) FROM " + sql.tableRef(tableName)
					+ " WHERE " + sql.columnRef(AbstractFlexDataManager.DATA_TYPE_DBNAME) + " = ?")) {
				statement.setInt(1, MoveFlexBinaryDataProcessor.BLOB_TYPE);
				try (ResultSet result = statement.executeQuery()) {
					assertTrue(result.next());
					return result.getInt(1);
				}
			}
		} finally {
			kb().getConnectionPool().releaseReadConnection(connection);
		}
	}

	private void insertBinaryRow(ObjectKey key, long revMin, long revMax, byte[] content, Long size,
			String contentType, String name) throws SQLException {
		insertBinaryRow(AbstractFlexDataManager.FLEX_DATA_DB_NAME, key, revMin, revMax, content, size, contentType,
			name);
	}

	private void insertBinaryRow(String tableName, ObjectKey key, long revMin, long revMax, byte[] content,
			Long size, String contentType, String name) throws SQLException {
		PooledConnection connection = kb().getConnectionPool().borrowWriteConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			boolean branches = multipleBranches();
			StringBuilder insert = new StringBuilder();
			insert.append("INSERT INTO ").append(sql.tableRef(tableName)).append(" (");
			if (branches) {
				insert.append(sql.columnRef(AbstractFlexDataManager.BRANCH_DBNAME)).append(", ");
			}
			insert.append(sql.columnRef(AbstractFlexDataManager.TYPE_DBNAME)).append(", ")
				.append(sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME)).append(", ")
				.append(sql.columnRef(BasicTypes.REV_MAX_DB_NAME)).append(", ")
				.append(sql.columnRef(AbstractFlexDataManager.ATTRIBUTE_DBNAME)).append(", ")
				.append(sql.columnRef(BasicTypes.REV_MIN_DB_NAME)).append(", ")
				.append(sql.columnRef(AbstractFlexDataManager.DATA_TYPE_DBNAME)).append(", ")
				.append(sql.columnRef(AbstractFlexDataManager.LONG_DATA_DBNAME)).append(", ")
				.append(sql.columnRef(AbstractFlexDataManager.VARCHAR_DATA_DBNAME)).append(", ")
				.append(sql.columnRef(AbstractFlexDataManager.CLOB_DATA_DBNAME)).append(", ")
				.append(sql.columnRef(MoveFlexBinaryDataProcessor.BLOB_DATA_DB_NAME))
				.append(") VALUES (");
			int params = branches ? 11 : 10;
			for (int n = 0; n < params; n++) {
				if (n > 0) {
					insert.append(", ");
				}
				insert.append('?');
			}
			insert.append(')');

			try (PreparedStatement statement = connection.prepareStatement(insert.toString())) {
				int index = 1;
				if (branches) {
					statement.setLong(index++, TLContext.TRUNK_ID);
				}
				statement.setString(index++, key.getObjectType().getName());
				IdentifierUtil.setId(statement, index++, key.getObjectName());
				statement.setLong(index++, revMax);
				statement.setString(index++, ATTR);
				statement.setLong(index++, revMin);
				statement.setInt(index++, MoveFlexBinaryDataProcessor.BLOB_TYPE);
				sql.setFromJava(statement, size, index++, DBType.LONG);
				sql.setFromJava(statement, contentType, index++, DBType.STRING);
				sql.setFromJava(statement, name, index++, DBType.CLOB);
				statement.setBytes(index++, content);
				statement.executeUpdate();
			}
			connection.commit();
		} finally {
			kb().getConnectionPool().releaseWriteConnection(connection);
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return binaryMigrationSuite(TestMoveFlexBinaryData.class);
	}

}
