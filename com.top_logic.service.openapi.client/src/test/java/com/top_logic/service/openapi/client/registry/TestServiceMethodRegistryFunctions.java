/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry;

import java.util.Set;

import junit.framework.Test;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.service.openapi.client.registry.impl.I18NConstants;
import com.top_logic.util.Resources;

/**
 * Tests the start of a {@link ServiceMethodRegistry} whose methods are configured with functions:
 * the functions are instantiated when the service starts, so an invalid script is reported at
 * startup instead of at the first call.
 */
public class TestServiceMethodRegistryFunctions extends AbstractClientFunctionTest {

	private static final String VALID = "<method-definition name='valid' base-url='http://localhost/api'>"
		+ "<parameters><parameter name='a'/><parameter name='b'/></parameters>"
		+ "<call-builders>"
		+ "<json-body json='{\"x\": $a, \"y\": $b}'/>"
		+ "<query-argument name='q'><value class='com.top_logic.service.openapi.client.registry.impl.value.ComputedValue'"
		+ " function='x -> $x'><arguments><parameter-value parameter='a'/></arguments></value></query-argument>"
		+ "</call-builders>"
		+ "<response-handler format='TEXT' post-processing='r -> $r'/>"
		+ "</method-definition>";

	private static final String BROKEN = "<method-definition name='broken' base-url='http://localhost/api'>"
		+ "<parameters><parameter name='a'/><parameter name='b'/></parameters>"
		+ "<call-builders><json-body json='$undefined'/></call-builders>"
		+ "</method-definition>";

	/** A registry with valid functions starts and offers its methods. */
	public void testStartUp() throws Exception {
		ServiceMethodRegistry registry = registry(VALID);
		registry.startUp();
		try {
			assertEquals(Set.of("valid"), Set.copyOf(registry.getMethodNames()));
			assertNotNull(registry.getMethodBuilder("valid"));
		} finally {
			registry.shutDown();
		}
	}

	/**
	 * A method with an invalid script fails the start of the service. The error names the method,
	 * the property of the script, the undefined variable and the parameters of the method.
	 */
	public void testInvalidScriptFailsStartUp() throws Exception {
		ServiceMethodRegistry registry = registry(VALID + BROKEN);
		try {
			registry.startUp();
			fail("A method with an invalid script must not start.");
		} catch (RuntimeException ex) {
			String message = messages(ex);
			assertTextContains(message, "broken");
			assertTextContains(message, "json");
			assertTextContains(message, "$undefined");
			assertTextContains(message, "$a, $b");
			assertTextContains(message, Resources.getInstance().getString(I18NConstants.HINT_DECLARE_PARAMETER));
		}
	}

	private static ServiceMethodRegistry registry(String methods) throws ConfigurationException {
		String xml = "<instance class='" + ServiceMethodRegistry.class.getName() + "'><method-definitions>" + methods
			+ "</method-definitions></instance>";
		ServiceMethodRegistry.Config<?> config = (ServiceMethodRegistry.Config<?>) TypedConfiguration
			.parse("instance", ServiceMethodRegistry.Config.class, CharacterContents.newContent(xml));
		return new ServiceMethodRegistry(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return suite(TestServiceMethodRegistryFunctions.class);
	}

}
