/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.api;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;
import com.top_logic.service.openapi.common.authentication.AuthenticationConfig;

/**
 * Test of the {@link CustomAuthentication.Config#getLookupUser() user look-up} of a
 * {@link CustomAuthentication}: reading scripts in the form of the demo configuration, running
 * them, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestCustomAuthenticationFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "authentication";

	/**
	 * The script of the OpenAPI configuration of the demo.
	 */
	private static final String DEMO_CONFIG_SCRIPT = """
		secret -> all(`test.dynamic_api_key:ApiKey`)
		.filter(key -> $key.get(`test.dynamic_api_key:ApiKey#secret`) == $secret)
		.map(key -> $key.get(`test.dynamic_api_key:ApiKey#owner`))""";

	/**
	 * A script of the form of {@link #DEMO_CONFIG_SCRIPT} on a type of the test application: a
	 * chain of calls on all objects of a type, whose result is a list.
	 */
	private static final String DEMO_SCRIPT = """
		secret -> all(`tl.accounts:Person`)
		.filter(p -> $p.get(`tl.accounts:Person#name`) == $secret)
		.map(p -> $p)""";

	/**
	 * {@link CustomAuthentication.Config.UserLookup} configured by its class name.
	 */
	public static class RootLookup implements CustomAuthentication.Config.UserLookup {
		@Override
		public Person lookupUser(String secret) {
			return "secret".equals(secret) ? root() : null;
		}
	}

	/**
	 * Class that does not implement {@link CustomAuthentication.Config.UserLookup}.
	 */
	public static class NoLookup {
		// Not a look-up.
	}

	public void testDemoScript() throws ConfigurationException {
		CustomAuthentication.Config<?> config = readAuthentication("", element(DEMO_SCRIPT));
		CustomAuthentication.Config.UserLookup lookup = instance(config.getLookupUser());
		assertEquals(root(), lookup.lookupUser(root().getName()));
		assertNull("Empty result is no account.", lookup.lookupUser("no such account"));
	}

	public void testAttributeForm() throws ConfigurationException {
		CustomAuthentication.Config<?> config = readAuthentication(
			attribute(CustomAuthentication.Config.LOOKUP_USER, "secret -> if($secret == null, null, null)"), "");
		assertNull(instance(config.getLookupUser()).lookupUser("x"));
	}

	public void testRoundTrip() throws Exception {
		CustomAuthentication.Config<?> config = readAuthentication("", element(DEMO_CONFIG_SCRIPT));
		String xml = toXML(TAG, CustomAuthentication.Config.class, config);
		assertContainsScript(xml, DEMO_CONFIG_SCRIPT);
		assertEquals(config, read(TAG, CustomAuthentication.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		CustomAuthentication.Config<?> config =
			readAuthentication(attribute(CustomAuthentication.Config.LOOKUP_USER, RootLookup.class.getName()), "");
		assertEquals(root(), instance(config.getLookupUser()).lookupUser("secret"));

		CustomAuthentication.Config<?> copy =
			read(TAG, CustomAuthentication.Config.class, toXML(TAG, CustomAuthentication.Config.class, config));
		assertTrue(instance(copy.getLookupUser()) instanceof RootLookup);
	}

	public void testNonImplementingClass() {
		String className = NoLookup.class.getName();
		try {
			readAuthentication(attribute(CustomAuthentication.Config.LOOKUP_USER, className), "");
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readAuthentication(attribute(CustomAuthentication.Config.LOOKUP_USER, "secret -> -> 1"), "");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static CustomAuthentication.Config<?> readAuthentication(String attributes, String content)
			throws ConfigurationException {
		return read(TAG, CustomAuthentication.Config.class, "<" + TAG
			+ attribute(AuthenticationConfig.DOMAIN, "API-Key DB")
			+ attribute(CustomAuthentication.Config.HEADER, "api-key")
			+ attributes + ">" + content + "</" + TAG + ">");
	}

	private static String element(String script) {
		return "<" + CustomAuthentication.Config.LOOKUP_USER + "><![CDATA[" + script + "]]></"
			+ CustomAuthentication.Config.LOOKUP_USER + ">";
	}

	/**
	 * The {@link Test} suite of this test case.
	 *
	 * <p>
	 * The functions do not depend on the database, so the default one is enough; the inherited
	 * suite would repeat the test for every configured database.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestCustomAuthenticationFunctions.class, getModules()));
	}

}
