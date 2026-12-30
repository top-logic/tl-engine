/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import junit.framework.TestCase;

/**
 * Test of {@link AuthorizationUtil}: which authorization headers are read, and that an unreadable
 * one is reported without disclosing its content.
 */
@SuppressWarnings("javadoc")
public class TestAuthorizationUtil extends TestCase {

	public void testCreatedHeader() throws Exception {
		assertEquals("user|pässword",
			read(AuthorizationUtil.createBasicAuthAuthorizationHeader("user", "pässword")));
	}

	/** Only the first colon separates the user name from the password. */
	public void testColonInPassword() throws Exception {
		assertEquals("user|a:b:", read(AuthorizationUtil.createBasicAuthAuthorizationHeader("user", "a:b:")));
	}

	public void testEmptyUserAndPassword() throws Exception {
		assertEquals("|", read(AuthorizationUtil.createBasicAuthAuthorizationHeader("", "")));
	}

	public void testMissingPadding() throws Exception {
		assertEquals("u:pw", decoded("dTpwdw=="));
		assertEquals("u|pw", read("Basic dTpwdw"));
	}

	public void testSurroundingBlanks() throws Exception {
		assertEquals("u|pw", read("Basic   dTpwdw== \t"));
	}

	/** The URL-safe alphabet with '-' and '_' is read like the standard one with '+' and '/'. */
	public void testUrlSafeAlphabet() throws Exception {
		String standard = "dTo+Pj4/Pz8=";
		assertEquals("u:>>>???", decoded(standard));
		assertEquals("u|>>>???", read("Basic " + standard));
		assertEquals("u|>>>???", read("Basic dTo-Pj4_Pz8="));
	}

	/** The name of the scheme is case-insensitive (RFC 7235, section 2.1). */
	public void testSchemeName() {
		assertTrue(AuthorizationUtil.isBasicAuthentiation("Basic dTpwdw=="));
		assertTrue(AuthorizationUtil.isBasicAuthentiation("basic dTpwdw=="));
		assertTrue(AuthorizationUtil.isBasicAuthentiation("BASIC dTpwdw=="));
		assertFalse(AuthorizationUtil.isBasicAuthentiation("Basic"));
		assertFalse(AuthorizationUtil.isBasicAuthentiation("Bearer dTpwdw=="));
	}

	public void testBearerToken() {
		assertEquals("token", AuthorizationUtil.getBearerToken(AuthorizationUtil.toBearerAuthenticationHeader("token")));
		assertEquals("Token", AuthorizationUtil.getBearerToken("bearer  Token "));
		assertEquals("", AuthorizationUtil.getBearerToken("BEARER "));
		assertNull(AuthorizationUtil.getBearerToken("Bearer"));
		assertNull(AuthorizationUtil.getBearerToken("Basic dTpwdw=="));
		assertNull(AuthorizationUtil.getBearerToken(null));
	}

	public void testMissingSeparator() {
		assertUnreadable("Basic eA==");
		assertUnreadable("Basic " + encoded("s3cret-without-separator"));
	}

	public void testEmptyValue() {
		assertUnreadable("Basic ");
		assertUnreadable("Basic    ");
	}

	/** Without a strict check, the illegal characters are skipped and the rest is read. */
	public void testInvalidBase64() {
		assertUnreadable("Basic dTp*wdw==");
		assertUnreadable("Basic dTpw dw==");
		assertUnreadable("Basic dTpwdw=");
		assertUnreadable("Basic dTpwdw==dTpwdw==");
		assertUnreadable("Basic dTpwd");
		assertUnreadable("Basic user:s3cret");
	}

	private static void assertUnreadable(String header) {
		try {
			read(header);
		} catch (UnreadableCredentialsException ex) {
			assertNull("The cause may quote the header.", ex.getCause());
			String value = header.substring(AuthorizationUtil.BASIC_AUTH_HEADER_PREFIX.length()).strip();
			assertTrue(ex.getMessage(), value.isEmpty() || !ex.getMessage().contains(value));
			assertFalse(ex.getMessage(), ex.getMessage().contains("s3cret"));
			return;
		}
		fail("Must not be readable: " + header);
	}

	private static String read(String header) throws UnreadableCredentialsException {
		return AuthorizationUtil.retrieveBasicAuthCredentials(header,
			(user, password) -> user + "|" + new String(password));
	}

	private static String encoded(String value) {
		return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
	}

	private static String decoded(String value) {
		return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
	}

}
