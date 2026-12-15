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
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.config.TypeProvider;
import com.top_logic.basic.db.sql.SQLStatement;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.ex.DuplicateTypeException;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.processors.WidenFlexVarcharDataProcessor;

/**
 * Test of {@link WidenFlexVarcharDataProcessor}.
 *
 * <p>
 * The values are stored by the knowledge base. Afterwards, the table of dynamic attribute values is
 * brought to the layout with a small text column, in which all longer texts are stored in the column
 * for long texts. The migration must restore exactly the rows written by the knowledge base.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestWidenFlexVarcharData extends AbstractBinaryMigrationTest {

	private static final int OLD_SIZE = 254;

	private static final int LIMIT = AbstractFlexDataManager.VARCHAR_DATA_ATTR_LEN;

	private static final String ATTR = "dynText";

	private static final String FLEX_TABLE = AbstractFlexDataManager.FLEX_DATA_DB_NAME;

	/** Name of the type of a second table of dynamic attribute values. */
	private static final String VALUE_TYPE = "TestWidenValue";

	private static final TypeProvider VALUE_TYPES = (log, typeFactory, typeRepository) -> {
		try {
			typeRepository.addMetaObject(AbstractFlexDataManager.createFlexDataType(VALUE_TYPE, null,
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

	/** Texts up to the limit are moved with their revision ranges, longer ones are kept. */
	public void testMoveTexts() throws Exception {
		String historicText = "h".repeat(300);
		String currentText = "c".repeat(2000);

		Transaction tx1 = begin();
		KnowledgeObject item = newE("e1");
		item.setAttributeValue(ATTR, historicText);
		item.setAttributeValue("short", "abc");
		item.setAttributeValue("empty", "");
		item.setAttributeValue("number", Integer.valueOf(42));
		item.setAttributeValue("atOldSize", "o".repeat(OLD_SIZE));
		item.setAttributeValue("atLimit", "€".repeat(LIMIT - 1) + " ");
		item.setAttributeValue("aboveLimit", "Ä".repeat(LIMIT + 1));
		commit(tx1);
		Revision r1 = tx1.getCommitRevision();

		Transaction tx2 = begin();
		item.setAttributeValue(ATTR, currentText);
		commit(tx2);

		List<List<Object>> expected = rows(FLEX_TABLE);
		narrow(FLEX_TABLE);
		assertFalse(expected.equals(rows(FLEX_TABLE)));
		assertEquals(OLD_SIZE, textColumnSize(FLEX_TABLE));

		migrate(processor(""), null);

		assertEquals(LIMIT, textColumnSize(FLEX_TABLE));
		assertEquals(expected, rows(FLEX_TABLE));

		refetchNode2();
		KnowledgeItem node2Item = node2Item(item);
		assertEquals(currentText, node2Item.getAttributeValue(ATTR));
		assertEquals("", node2Item.getAttributeValue("empty"));
		assertEquals(item.getAttributeValue("atLimit"), node2Item.getAttributeValue("atLimit"));
		assertEquals(item.getAttributeValue("aboveLimit"), node2Item.getAttributeValue("aboveLimit"));
		KnowledgeItem historic = HistoryUtils.getKnowledgeItem(
			HistoryUtils.getHistoryManager(kbNode2()).getRevision(r1.getCommitNumber()), node2Item);
		assertEquals(historicText, historic.getAttributeValue(ATTR));

		BufferingProtocol secondRun = migrate(processor(""), null);
		assertEquals(expected, rows(FLEX_TABLE));
		assertTrue(secondRun.getInfos().toString(),
			secondRun.getInfos().stream().anyMatch(info -> info.startsWith("Moved 0 texts ")));
		assertFalse(secondRun.getInfos().toString(),
			secondRun.getInfos().stream().anyMatch(info -> info.startsWith("Widened ")));
	}

	/** A character outside the basic multilingual plane counts as two, as when storing a value. */
	public void testSupplementaryCharacters() throws Exception {
		String supplementary = "😀";
		Transaction tx = begin();
		KnowledgeObject item = newE("e1");
		// As many characters as allowed, when counting Java characters.
		item.setAttributeValue("fits", supplementary.repeat(LIMIT / 2) + "x");
		// Less than the limit, when counting code points.
		item.setAttributeValue("tooLong", supplementary.repeat(LIMIT / 2 + 1));
		commit(tx);

		List<List<Object>> expected = rows(FLEX_TABLE);
		narrow(FLEX_TABLE);

		migrate(processor(""), null);

		assertEquals(expected, rows(FLEX_TABLE));
	}

	/** An empty text in the column for long texts keeps its representation. */
	public void testEmptyLongText() throws Exception {
		Transaction tx = begin();
		KnowledgeObject item = newE("e1");
		item.setAttributeValue(ATTR, "x".repeat(LIMIT + 1));
		commit(tx);
		execute(update(table(FLEX_TABLE),
			eqSQL(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), literalString(ATTR)),
			columnNames(AbstractFlexDataManager.CLOB_DATA_DBNAME),
			expressions(literalString(""))));
		narrow(FLEX_TABLE);
		List<List<Object>> before = rows(FLEX_TABLE);

		migrate(processor(""), null);

		assertEquals(before, rows(FLEX_TABLE));
	}

	/** Only the table of the configured type is changed. */
	public void testConfiguredType() throws Exception {
		Transaction tx = begin();
		KnowledgeObject item = newE("e1");
		item.setAttributeValue(ATTR, "x".repeat(300));
		commit(tx);
		narrow(FLEX_TABLE);
		List<List<Object>> before = rows(FLEX_TABLE);

		String valueTable =
			((MOStructure) kb().getMORepository().getTypeOrNull(VALUE_TYPE)).getDBMapping().getDBName();
		narrow(valueTable);

		migrate(processor(WidenFlexVarcharDataProcessor.Config.TYPE + "='" + VALUE_TYPE + "'"), null);

		assertEquals(LIMIT, textColumnSize(valueTable));
		assertEquals(OLD_SIZE, textColumnSize(FLEX_TABLE));
		assertEquals(before, rows(FLEX_TABLE));

		migrate(processor(""), null);
		assertEquals(LIMIT, textColumnSize(FLEX_TABLE));
	}

	/** The migration script succeeds for a knowledge base without journal. */
	public void testScriptWithoutJournal() throws Exception {
		assertNull(kb().getMORepository().getTypeOrNull("JournalPreValue"));

		Transaction tx = begin();
		KnowledgeObject item = newE("e1");
		item.setAttributeValue(ATTR, "x".repeat(300));
		commit(tx);
		List<List<Object>> expected = rows(FLEX_TABLE);
		narrow(FLEX_TABLE);

		MigrationConfig script = MigrationUtil.readMigrationConfig(new AssertProtocol(),
			MigrationUtil.newVersion("tl", "Ticket_29721_widen_flex_varchar"));
		List<String> infos = new ArrayList<>();
		for (PolymorphicConfiguration<? extends MigrationProcessor> config : script.getProcessors()) {
			String type = ((WidenFlexVarcharDataProcessor.Config<?>) config).getType();
			infos.addAll(
				migrate(processor(WidenFlexVarcharDataProcessor.Config.TYPE + "='" + type + "'"), null).getInfos());
		}

		assertEquals(expected, rows(FLEX_TABLE));
		assertTrue(infos.toString(),
			infos.stream().anyMatch(info -> info.contains("No type 'JournalPreValue' in the schema")));
		assertTrue(infos.toString(),
			infos.stream().anyMatch(info -> info.contains("No type 'JournalPostValue' in the schema")));
	}

	private static String processor(String settings) {
		return "<processor class='" + WidenFlexVarcharDataProcessor.class.getName() + "' " + settings + "/>";
	}

	/**
	 * Brings the table to the layout with a small text column: texts from the size of the column on
	 * are stored in the column for long texts.
	 */
	private void narrow(String tableName) throws SQLException {
		execute(update(table(tableName),
			and(
				eqSQL(column(AbstractFlexDataManager.DATA_TYPE_DBNAME),
					literal(DBType.INT, AbstractFlexDataManager.STRING_TYPE)),
				ge(stringLength(column(AbstractFlexDataManager.VARCHAR_DATA_DBNAME)), literalInteger(OLD_SIZE))),
			columnNames(AbstractFlexDataManager.CLOB_DATA_DBNAME, AbstractFlexDataManager.VARCHAR_DATA_DBNAME,
				AbstractFlexDataManager.DATA_TYPE_DBNAME),
			expressions(column(AbstractFlexDataManager.VARCHAR_DATA_DBNAME), literalNull(DBType.STRING),
				literal(DBType.INT, AbstractFlexDataManager.CLOB_TYPE))));
		execute(modifyColumnType(table(tableName), AbstractFlexDataManager.VARCHAR_DATA_DBNAME, DBType.STRING, false,
			false, OLD_SIZE, 0));
	}

	private void execute(SQLStatement statement) throws SQLException {
		PooledConnection connection = kb().getConnectionPool().borrowWriteConnection();
		try {
			query(statement).toSql(connection.getSQLDialect()).executeUpdate(connection);
			connection.commit();
		} finally {
			kb().getConnectionPool().releaseWriteConnection(connection);
		}
	}

	private long textColumnSize(String tableName) throws SQLException {
		for (DBColumn column : DBSchemaUtils
			.extractTable(kb().getConnectionPool(), DBSchemaFactory.createDBSchema(), tableName).getColumns()) {
			if (AbstractFlexDataManager.VARCHAR_DATA_DBNAME.equalsIgnoreCase(column.getDBName())) {
				return column.getSize();
			}
		}
		throw new AssertionError("No text column in table '" + tableName + "'.");
	}

	/**
	 * All values of all rows of the given table in the order of the primary key.
	 */
	private List<List<Object>> rows(String tableName) throws SQLException {
		PooledConnection connection = kb().getConnectionPool().borrowReadConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			List<DBColumn> columns = DBSchemaUtils
				.extractTable(connection, DBSchemaFactory.createDBSchema(), tableName).getColumns();
			String query = "SELECT * FROM " + sql.tableRef(tableName) + " ORDER BY "
				+ sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + ", "
				+ sql.columnRef(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + ", "
				+ sql.columnRef(BasicTypes.REV_MAX_DB_NAME);
			List<List<Object>> result = new ArrayList<>();
			try (PreparedStatement statement = connection.prepareStatement(query);
					ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					List<Object> row = new ArrayList<>();
					for (int n = 0; n < columns.size(); n++) {
						row.add(sql.mapToJava(rows, n + 1, columns.get(n).getType()));
					}
					result.add(row);
				}
			}
			return result;
		} finally {
			kb().getConnectionPool().releaseReadConnection(connection);
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return binaryMigrationSuite(TestWidenFlexVarcharData.class);
	}

}
