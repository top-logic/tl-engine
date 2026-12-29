/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.access.I18NConstants;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * The authentications {@link A2AService} accepts for its endpoint.
 */
public class TestA2AAuthentication extends TestCase {

	/**
	 * An {@link A2AService} configured with HTTP basic does not start, and says why.
	 */
	public void testBasicAuthenticationPreventsTheStart() throws Exception {
		A2AService.Config<?> config = (A2AService.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(
			"<service xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + A2AService.Config.class.getName() + "'"
				+ " class='" + A2AService.class.getName() + "' app='alpha-app'>"
				+ "<authentications>"
				+ "<personal-access-token-authentication domain='tokens' scope-prefix='agent-endpoints:'/>"
				+ "<basic-authentication domain='login' in-user-context='true'/>"
				+ "</authentications>"
				+ "</service>"));
		A2AService service = new A2AService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		try {
			service.startUp();
			fail("A2A must not start with HTTP basic authentication.");
		} catch (ConfigurationError ex) {
			assertEquals(I18NConstants.ERROR_BASIC_AUTHENTICATION_REFUSED__ENDPOINT_NAME
				.fill(A2AServlet.ENDPOINT + "/*", "login"), ex.getErrorKey());
		}
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestA2AAuthentication.class)));
	}

}
