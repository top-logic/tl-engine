/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import junit.framework.TestCase;

import com.top_logic.basic.ConfigurationEncryption;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.io.binary.BinaryDataFactory;

/**
 * Test for entries of {@link XMLProperties} marked with {@link XMLProperties#ENCRYPT_ATTR}.
 */
public class TestXMLPropertiesEncryption extends TestCase {

	private static final String SECTION = "TestXMLPropertiesEncryption";

	private static final String KEY = "password";

	/**
	 * An encrypted entry is rejected with an error naming the key but not the value.
	 */
	public void testEncryptedEntryRejected() throws IOException {
		assertRejected(ConfigurationEncryption.encrypt("Some secret text"));
	}

	/**
	 * A plain value marked as encrypted is rejected without reporting the value.
	 */
	public void testPlainValueRejected() throws IOException {
		assertRejected("ThisIsAPlainTextPassword2026");
	}

	/**
	 * An entry explicitly marked as not encrypted is read as is.
	 */
	public void testNotEncrypted() throws IOException {
		XMLProperties properties = load("plain-value", Boolean.FALSE.toString());
		assertEquals("plain-value", properties.getProperties(SECTION).getProperty(KEY));
	}

	private static void assertRejected(String value) throws IOException {
		try {
			load(value, Boolean.TRUE.toString());
			fail("An encrypted entry must be rejected.");
		} catch (ConfigurationError ex) {
			StringBuilder report = new StringBuilder();
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				report.append(cause.getClass().getName()).append(": ").append(cause.getMessage()).append('\n');
			}
			String reported = report.toString();
			assertTrue("Key not reported: " + reported, reported.contains(KEY));
			assertTrue("Attribute not reported: " + reported, reported.contains(XMLProperties.ENCRYPT_ATTR));
			assertFalse("Value reported: " + reported, reported.contains(value));
		}
	}

	private static XMLProperties load(String value, String encrypt) throws IOException {
		String xml = "<" + XMLProperties.ROOT_ELEMENT + ">"
			+ "<" + XMLProperties.PROP_NODE + ">"
			+ "<" + XMLProperties.SECTION_NODE + " " + XMLProperties.KEY_ATTR + "='" + SECTION + "'>"
			+ "<" + XMLProperties.ENTRY_NODE
			+ " " + XMLProperties.KEY_ATTR + "='" + KEY + "'"
			+ " " + XMLProperties.VALUE_ATTR + "='" + value + "'"
			+ " " + XMLProperties.ENCRYPT_ATTR + "='" + encrypt + "'"
			+ "/>"
			+ "</" + XMLProperties.SECTION_NODE + ">"
			+ "</" + XMLProperties.PROP_NODE + ">"
			+ "</" + XMLProperties.ROOT_ELEMENT + ">";
		return new XMLProperties(BinaryDataFactory.createBinaryData(xml.getBytes(StandardCharsets.UTF_8)));
	}

}
