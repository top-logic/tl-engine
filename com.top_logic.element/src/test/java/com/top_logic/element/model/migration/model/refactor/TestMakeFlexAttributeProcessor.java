/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import static com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil.*;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.element.model.migration.AbstractLinkTableMigrationTest;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.service.db2.FlexTextTables;

import com.top_logic.basic.LongID;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.processors.WidenFlexVarcharDataProcessor;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of {@link MakeFlexAttributeProcessor} for texts of different length.
 */
@SuppressWarnings("javadoc")
public class TestMakeFlexAttributeProcessor extends AbstractLinkTableMigrationTest {

	private static final Class<TestMakeFlexAttributeProcessor> THIS_CLASS = TestMakeFlexAttributeProcessor.class;

	private static final String ITEM = "TestMakeFlexAttributeProcessor:Item";

	/** The table declared in <code>TestMakeFlexAttributeProcessorMeta.xml</code>. */
	private static final String SOURCE = "TestMakeFlexSource";

	/** A regular text column of {@link #SOURCE} that is larger than the one of the flex table. */
	private static final String TEXT = "text";

	/** A column of {@link #SOURCE} for long texts. */
	private static final String LONG_TEXT = "longText";

	private static final String FLEX_TABLE = AbstractFlexDataManager.FLEX_DATA_DB_NAME;

	private static final int OLD_SIZE = 254;

	private static final int LIMIT = AbstractFlexDataManager.VARCHAR_DATA_ATTR_LEN;

	private static final long AT_LIMIT = FIRST_ID + 1;

	private static final long ABOVE_LIMIT = FIRST_ID + 2;

	private static final long SUPPLEMENTARY = FIRST_ID + 3;

	private static final long EMPTY = FIRST_ID + 4;

	private static final long NO_TEXT = FIRST_ID + 5;

	@Override
	protected void tearDown() throws Exception {
		// Restore the layout of the table for other tests.
		widen();
		super.tearDown();
	}

	/** Texts are classified by the size of a text column that is not yet widened. */
	public void testBeforeWidening() throws Exception {
		FlexTextTables.narrow(pool(), FLEX_TABLE, OLD_SIZE);
		doTestMove(OLD_SIZE);
	}

	/** Texts are classified by the limit of the application in a table with the current layout. */
	public void testAfterWidening() throws Exception {
		doTestMove(LIMIT);
	}

	private void doTestMove(int size) throws Exception {
		assertEquals(size, FlexTextTables.textColumnSize(pool(), FLEX_TABLE));
		String atLimit = "€".repeat(size);
		String aboveLimit = "x".repeat(size + 1);
		// Less characters than the limit, when counting code points.
		String supplementary = "😀".repeat(size / 2 + 1);

		insertSource(AT_LIMIT, atLimit);
		insertSource(ABOVE_LIMIT, aboveLimit);
		insertSource(SUPPLEMENTARY, supplementary);
		insertSource(EMPTY, "");
		insertSource(NO_TEXT, null);
		// Registers the table, whose rows of the test are removed after the test.
		assertTrue(rows(AbstractFlexDataManager.FLEX_DATA).isEmpty());

		makeFlex(TEXT);
		makeFlex(LONG_TEXT);

		for (String attribute : new String[] { TEXT, LONG_TEXT }) {
			assertText(atLimit, false, AT_LIMIT, attribute);
			assertText(aboveLimit, true, ABOVE_LIMIT, attribute);
			assertText(supplementary, true, SUPPLEMENTARY, attribute);
		}
		for (String attribute : new String[] { TEXT, LONG_TEXT }) {
			// Stored as by AbstractFlexDataManager.setData(), since Oracle reads an empty text as null.
			FlexTextTables.assertText(pool(), FLEX_TABLE, LongID.valueOf(EMPTY), attribute,
				AbstractFlexDataManager.EMPTY_STRING_TYPE, null, null);
			assertText(null, false, NO_TEXT, attribute);
		}

		widen();
		assertText(atLimit, false, AT_LIMIT, TEXT);
		assertText(aboveLimit, size == LIMIT, ABOVE_LIMIT, TEXT);
	}

	private void insertSource(long id, String text) throws SQLException {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, 1L);
		values.put(BasicTypes.REV_MAX_DB_NAME, MAX);
		values.put(BasicTypes.REV_CREATE_DB_NAME, 1L);
		values.put(BasicTypes.BRANCH_DB_NAME, 1L);
		putReference(values, (MOReference) table(SOURCE).getAttribute(PersistentObject.TYPE_REF),
			META_ELEMENT_OBJECT_TYPE,
			((LongID) TLModelUtil.findType(ITEM).tId().getObjectName()).longValue(), 0);
		values.put(column(TEXT), text);
		values.put(column(LONG_TEXT), text);
		insertRow(SOURCE, values);
	}

	private static String column(String attribute) {
		return table(SOURCE).getAttribute(attribute).getDbMapping()[0].getDBName();
	}

	private void makeFlex(String column) throws Exception {
		migrate(processors(migration(
			"<make-flex-attribute table='" + SOURCE + "' column='" + column + "' types='" + ITEM + "'/>")), null);
	}

	private void widen() throws Exception {
		migrate(processors(migration("<" + WidenFlexVarcharDataProcessor.Config.TAG_NAME + "/>")), null);
	}

	private static void assertText(String expected, boolean isLong, long id, String attribute) throws SQLException {
		FlexTextTables.assertText(pool(), FLEX_TABLE, LongID.valueOf(id), attribute,
			isLong ? AbstractFlexDataManager.CLOB_TYPE : AbstractFlexDataManager.STRING_TYPE,
			isLong ? null : expected, isLong ? expected : null);
	}

	public static Test suite() {
		Test kbSetup = KBSetup.getSingleKBTest(THIS_CLASS);
		String configFileName = THIS_CLASS.getSimpleName() + FileUtilities.XML_FILE_ENDING;
		String createFilePath = CustomPropertiesDecorator.createFileName(THIS_CLASS, configFileName);
		Test customConfigSetup = TestUtils.doNotMerge(new CustomPropertiesSetup(kbSetup, createFilePath, true));
		return TLTestSetup.createTLTestSetup(customConfigSetup);
	}

}
