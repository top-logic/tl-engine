/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic;

import junit.framework.TestCase;

import com.top_logic.basic.ConfigurationEncryption;
import com.top_logic.basic.InvalidEncryptedValueException;

/**
 * Test for {@link ConfigurationEncryption}.
 */
@SuppressWarnings("javadoc")
public class TestConfigurationEncryption extends TestCase {

	/**
	 * A value in the unauthenticated format without prefix, as created by
	 * {@link com.top_logic.basic.Base64Encoder#newBase64AESEncoder(String)} with the passphrase of
	 * {@link ConfigurationEncryption}. Such a value is not decrypted.
	 */
	public static final String UNAUTHENTICATED_VALUE = "dntKC27wX4k4edJb6D7q-Lew0FNrViSNINU4Eq00M2ADFTfD_g";

	public void testRoundTrip() {
		assertRoundTrip("Some secret text");
		assertRoundTrip("Pässwört € 中文 🔑");
	}

	private static void assertRoundTrip(String plaintext) {
		String encrypted = ConfigurationEncryption.encrypt(plaintext);
		assertTrue(encrypted.startsWith(ConfigurationEncryption.AUTHENTICATED_PREFIX));
		assertTrue(ConfigurationEncryption.isAuthenticated(encrypted));
		assertEquals(plaintext, ConfigurationEncryption.decrypt(encrypted));
	}

	public void testEncryptionRandomized() {
		assertFalse(ConfigurationEncryption.encrypt("secret").equals(ConfigurationEncryption.encrypt("secret")));
	}

	public void testRejectUnauthenticatedFormat() {
		assertFalse(ConfigurationEncryption.isAuthenticated(UNAUTHENTICATED_VALUE));
		assertRejected(UNAUTHENTICATED_VALUE);
	}

	public void testRejectLongPlaintextPassword() {
		assertRejected("ThisIsAPlainTextPassword2026");
		assertRejected("PlainTextPassword12345");
		assertRejected("PlainSecret");
	}

	public void testRejectModifiedAuthenticatedValue() {
		String encrypted = ConfigurationEncryption.encrypt("Some secret text");
		int index = ConfigurationEncryption.AUTHENTICATED_PREFIX.length() + 10;
		char flipped = encrypted.charAt(index) == 'A' ? 'B' : 'A';
		assertRejected(encrypted.substring(0, index) + flipped + encrypted.substring(index + 1));
	}

	public void testRejectTruncatedAuthenticatedValue() {
		String encrypted = ConfigurationEncryption.encrypt("Some secret text");
		for (int cut = 1; cut <= 5; cut++) {
			assertRejected(encrypted.substring(0, encrypted.length() - cut));
		}
		assertRejected(ConfigurationEncryption.AUTHENTICATED_PREFIX);
	}

	public void testRejectPrefixedPlaintext() {
		assertRejected(ConfigurationEncryption.AUTHENTICATED_PREFIX + "PlainSecret");
		assertRejected(ConfigurationEncryption.AUTHENTICATED_PREFIX + "A plain secret!");
	}

	private static void assertRejected(String value) {
		try {
			ConfigurationEncryption.decrypt(value);
			fail("Invalid encrypted value must be rejected.");
		} catch (InvalidEncryptedValueException ex) {
			assertNotReported(value, ex);
		}
	}

	private static void assertNotReported(String value, Throwable ex) {
		String report = report(ex);
		String body = value.startsWith(ConfigurationEncryption.AUTHENTICATED_PREFIX)
			? value.substring(ConfigurationEncryption.AUTHENTICATED_PREFIX.length())
			: value;
		if (body.isEmpty()) {
			return;
		}
		assertFalse("Value reported: " + report, report.contains(body));
	}

	private static String report(Throwable ex) {
		StringBuilder report = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			report.append(cause.getClass().getName()).append(": ").append(cause.getMessage()).append('\n');
		}
		return report.toString();
	}

}
