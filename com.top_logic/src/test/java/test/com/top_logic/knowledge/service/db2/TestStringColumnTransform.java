/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.SQLException;

import junit.framework.Test;

import com.top_logic.basic.db.schema.setup.config.TypeProvider;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.migration.processor.StringColumnTransformProcessor;
import com.top_logic.knowledge.service.db2.migration.processor.StringReplacement;
import com.top_logic.knowledge.service.db2.migration.processor.StringReplacementProcessor;
import com.top_logic.knowledge.service.migration.processors.WidenFlexVarcharDataProcessor;

/**
 * Test of {@link StringColumnTransformProcessor} for the texts of a dynamic attribute.
 *
 * <p>
 * A transformed text must be stored in the column matching its length, also if the text column of
 * the table is smaller than that of a newly created one.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestStringColumnTransform extends AbstractBinaryMigrationTest {

	private static final int OLD_SIZE = 254;

	private static final int LIMIT = AbstractFlexDataManager.VARCHAR_DATA_ATTR_LEN;

	private static final String ATTR = "dynText";

	private static final String FLEX_TABLE = AbstractFlexDataManager.FLEX_DATA_DB_NAME;

	private static final TypeProvider NO_TYPES = (log, typeFactory, typeRepository) -> {
		// No additional types.
	};

	@Override
	protected TypeProvider sourceTypes() {
		return NO_TYPES;
	}

	@Override
	protected TypeProvider targetTypes() {
		return NO_TYPES;
	}

	@Override
	protected void tearDown() throws Exception {
		// Restore the layout of the table for other tests.
		widen();
		super.tearDown();
	}

	/** Texts are classified by the size of a text column that is not yet widened. */
	public void testBeforeWidening() throws Exception {
		doTestTransform(OLD_SIZE);
	}

	/** Texts are classified by the limit of the application in a table with the current layout. */
	public void testAfterWidening() throws Exception {
		doTestTransform(LIMIT);
	}

	private void doTestTransform(int size) throws Exception {
		String fill = "x".repeat(size - 10);

		Transaction tx = begin();
		// The replacement doubles the marker, a text transformed twice would contain it four times.
		KnowledgeObject growsToLimit = item(fill + "12345678a");
		KnowledgeObject growsAboveLimit = item(fill + "123456789a");
		KnowledgeObject growsSupplementary = item("\uD83D\uDE00".repeat(size / 2) + "a".repeat(size % 2) + "a");
		KnowledgeObject staysShort = item("a");
		KnowledgeObject staysLong = item("a" + "y".repeat(2 * LIMIT));
		KnowledgeObject withoutMarker = item("y".repeat(size));
		KnowledgeObject empty = item("");
		commit(tx);
		prepare(size);

		transform("a", "aa");

		assertText(fill + "12345678aa", false, growsToLimit);
		assertText(fill + "123456789aa", true, growsAboveLimit);
		assertText("\uD83D\uDE00".repeat(size / 2) + "aa".repeat(size % 2) + "aa", true, growsSupplementary);
		assertText("aa", false, staysShort);
		assertText("aa" + "y".repeat(2 * LIMIT), true, staysLong);
		// The layout created by the test moves a text with the size of the column.
		assertText("y".repeat(size), size == OLD_SIZE, withoutMarker);
		assertRow(AbstractFlexDataManager.EMPTY_STRING_TYPE, null, null, empty);

		transform("aa", "");

		assertText(fill + "12345678", false, growsToLimit);
		assertText(fill + "123456789", false, growsAboveLimit);
		assertText("y".repeat(2 * LIMIT), true, staysLong);
		// A text that becomes empty is stored as empty text, which Oracle distinguishes from null.
		assertRow(AbstractFlexDataManager.EMPTY_STRING_TYPE, null, null, staysShort);

		widen();

		assertEquals(LIMIT, FlexTextTables.textColumnSize(kb().getConnectionPool(), FLEX_TABLE));
		assertText(fill + "123456789", false, growsAboveLimit);
		assertText("y".repeat(size), false, withoutMarker);
		assertText("y".repeat(2 * LIMIT), true, staysLong);
		refetchNode2();
		assertEquals(fill + "123456789", node2Item(growsAboveLimit).getAttributeValue(ATTR));
		assertEquals("y".repeat(2 * LIMIT), node2Item(staysLong).getAttributeValue(ATTR));
		assertEquals("", node2Item(staysShort).getAttributeValue(ATTR));
	}

	private void widen() throws Exception {
		migrate("<processor class='" + WidenFlexVarcharDataProcessor.class.getName() + "'/>", null);
	}

	private KnowledgeObject item(String text) throws Exception {
		KnowledgeObject result = newE("e1");
		result.setAttributeValue(ATTR, text);
		return result;
	}

	private void prepare(int size) throws SQLException {
		if (size != LIMIT) {
			FlexTextTables.narrow(kb().getConnectionPool(), FLEX_TABLE, size);
		}
		assertEquals(size, FlexTextTables.textColumnSize(kb().getConnectionPool(), FLEX_TABLE));
	}

	private void transform(String target, String replacement) throws Exception {
		migrate("<processor class='" + StringReplacementProcessor.class.getName() + "'"
			+ " table='" + E_NAME + "' column='" + ATTR + "'>"
			+ "<" + StringReplacementProcessor.Config.REPLACEMENTS + ">"
			+ "<replacement class='" + StringReplacement.class.getName() + "'"
			+ " " + StringReplacement.Config.TARGET + "='" + target + "'"
			+ " " + StringReplacement.Config.REPLACEMENT + "='" + replacement + "'/>"
			+ "</" + StringReplacementProcessor.Config.REPLACEMENTS + ">"
			+ "</processor>", null);
	}

	private void assertText(String expected, boolean isLong, KnowledgeObject item) throws SQLException {
		assertRow(isLong ? AbstractFlexDataManager.CLOB_TYPE : AbstractFlexDataManager.STRING_TYPE,
			isLong ? null : expected, isLong ? expected : null, item);
	}

	private void assertRow(byte dataType, String varcharData, String clobData, KnowledgeObject item)
			throws SQLException {
		FlexTextTables.assertText(kb().getConnectionPool(), FLEX_TABLE, item.getObjectName(), ATTR, dataType,
			varcharData, clobData);
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return binaryMigrationSuite(TestStringColumnTransform.class);
	}

}
