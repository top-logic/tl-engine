/*
 * SPDX-FileCopyrightText: 2011 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.encryption.data;

import java.io.InputStream;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.TestFactory;
import test.com.top_logic.basic.db.schema.properties.DBPropertiesTableSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.db2.TestFlexVersionedDataManager;
import test.com.top_logic.knowledge.service.encryption.pbe.PasswordBasedEncryptionSetup;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.encryption.EncryptionService;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.attr.AbstractBinaryAttribute;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.FlexDataManager;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.MOKnowledgeItemImpl;
import com.top_logic.knowledge.service.db2.SerializingTransformer;
import com.top_logic.knowledge.service.db2.SerializingTransformer.Config;
import com.top_logic.knowledge.service.encryption.SecurityService;
import com.top_logic.knowledge.service.encryption.data.EncryptedFlexDataManager;

/**
 * Test case for {@link EncryptedFlexDataManager}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TestEncryptedFlexDataManagerVersioned extends TestFlexVersionedDataManager {

	@Override
	protected FlexDataManager createFlexDataManager() {
		return new EncryptedFlexDataManager(TypedConfiguration.newConfigItem(Config.class),
			super.createFlexDataManager());
	}

	/**
	 * A text of any length is part of the single encrypted binary value, to which the
	 * {@link SerializingTransformer} combines all primitive values of an object. The table
	 * {@link AbstractFlexDataManager#FLEX_DATA} contains no row for it.
	 */
	@Override
	protected void assertTextRow(KnowledgeObject object, Revision revision, String text, byte expectedType)
			throws Exception {
		MOKnowledgeItemImpl binaryType = kb().lookupType(AbstractFlexDataManager.FLEX_BINARY_DATA);
		AbstractBinaryAttribute content =
			(AbstractBinaryAttribute) binaryType.getAttribute(AbstractFlexDataManager.CONTENT);
		byte[] plainText = TestEncryptedFlexBinary.serializeString(TEXT_ATTRIBUTE, text);

		PooledConnection connection = kb().getConnectionPool().borrowReadConnection();
		try {
			assertNoPrimitiveRow(connection, object);

			DBHelper sql = connection.getSQLDialect();
			String query = "SELECT " + sql.columnRef(AbstractFlexDataManager.ATTRIBUTE_DBNAME)
				+ ", " + sql.columnRef(content.getDataColumn().getDBName())
				+ " FROM " + sql.tableRef(binaryType.getDBMapping().getDBName())
				+ " WHERE " + sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + " = ?"
				+ " AND " + sql.columnRef(BasicTypes.REV_MIN_DB_NAME) + " = ?";
			try (PreparedStatement statement = connection.prepareStatement(query)) {
				IdentifierUtil.setId(statement, 1, object.getObjectName());
				statement.setLong(2, revision.getCommitNumber());
				try (ResultSet row = statement.executeQuery()) {
					assertTrue(row.next());
					assertEquals(TestEncryptedFlexBinary.SERIALIZED_ATTRIBUTE, row.getString(1));
					byte[] stored;
					try (InputStream in = sql.getBinaryStream(row, 2)) {
						stored = StreamUtilities.readStreamContents(in);
					}
					int cipherTextStart = stored.length - plainText.length;
					assertTrue("Cipher text is preceded by an initialization vector.", cipherTextStart > 0);
					assertFalse("Text of length " + text.length() + " is stored in plain text.",
						Arrays.equals(plainText, Arrays.copyOfRange(stored, cipherTextStart, stored.length)));
					assertEquals(plainText, EncryptionService.getInstance().getEncryption().decrypt(stored));
					assertFalse(row.next());
				}
			}
		} finally {
			kb().getConnectionPool().releaseReadConnection(connection);
		}
	}

	private static void assertNoPrimitiveRow(PooledConnection connection, KnowledgeObject object)
			throws SQLException {
		DBHelper sql = connection.getSQLDialect();
		String query = "SELECT " + sql.columnRef(AbstractFlexDataManager.ATTRIBUTE_DBNAME)
			+ " FROM " + sql.tableRef(AbstractFlexDataManager.FLEX_DATA_DB_NAME)
			+ " WHERE " + sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + " = ?";
		try (PreparedStatement statement = connection.prepareStatement(query)) {
			IdentifierUtil.setId(statement, 1, object.getObjectName());
			try (ResultSet row = statement.executeQuery()) {
				assertFalse("Primitive value is stored outside the encrypted binary value.", row.next());
			}
		}
	}

	public static Test suite() {
		return TestEncryptedFlexDataManagerVersioned.encryptedSuite(TestEncryptedFlexDataManagerVersioned.class);
	}

	protected static Test encryptedSuite(Class<? extends AbstractDBKnowledgeBaseTest> testClass) {
		return AbstractDBKnowledgeBaseTest.suite(testClass, new TestFactory() {

			@Override
			public Test createSuite(Class<? extends TestCase> testCase, String suiteName) {
				TestSuite suite = new TestSuite(testCase);
				suite.setName(suiteName);
				Test test = suite;
				test = PasswordBasedEncryptionSetup.setup(test);
				test = ServiceTestSetup.createSetup(test, SecurityService.Module.INSTANCE);
				test = DBPropertiesTableSetup.setup(test);
				return test;
			}
		});
	}

}
