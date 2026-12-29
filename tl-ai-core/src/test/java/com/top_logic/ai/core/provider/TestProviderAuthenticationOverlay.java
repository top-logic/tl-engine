/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.agent.ServiceConfigFixture;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.Authentication;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.NamedSecretSource;

/**
 * Tests how the <code>authentication</code> an application gives a shipped provider in its own
 * configuration of {@link LLMProviderService} combines with the shipped one: its entries are added
 * to the shipped API key, and with <code>config:override="true"</code> they replace it.
 */
public class TestProviderAuthenticationOverlay extends TestCase {

	/** Reading a configuration resolves classes through the {@code TypeIndex}. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestProviderAuthenticationOverlay.class));
	}

	/** The provider <code>openai</code> in the form <code>tl-ai-core</code> ships it. */
	private static final String SHIPPED = ServiceConfigFixture.file(LLMProviderService.class.getName(), """
					<instance class="com.top_logic.ai.core.provider.LLMProviderService">
						<providers>
							<provider class="com.top_logic.ai.core.provider.openai.ResponsesProviderConfig"
								base-url="https://api.openai.com/v1"
								name="openai"
							>
								<authentication>
									<api-key>
										<secret name="tl_openai_api_key"/>
									</api-key>
								</authentication>
							</provider>
						</providers>
					</instance>""");

	/**
	 * An application file giving the shipped provider a gateway token, with the given attributes of
	 * its <code>authentication</code> element.
	 */
	private static String application(String authenticationAttributes) {
		return ServiceConfigFixture.file(LLMProviderService.class.getName(), """
					<instance class="com.top_logic.ai.core.provider.LLMProviderService">
						<providers>
							<provider name="openai">
								<authentication %s>
									<header-credentials header="X-Gateway">
										<secret name="tl_gateway_token"/>
									</header-credentials>
								</authentication>
							</provider>
						</providers>
					</instance>""".formatted(authenticationAttributes));
	}

	/** The entries of an application are added to the shipped API key. */
	public void testEntriesAreAdded() throws ConfigurationException {
		List<PolymorphicConfiguration<? extends Authentication>> authentication =
			authentication(SHIPPED, application(""));

		assertEquals(authentication.toString(), 2, authentication.size());
		assertApiKey(authentication.get(0));
		assertGatewayToken(authentication.get(1));
	}

	/** With <code>config:override="true"</code>, the entries of an application replace the shipped ones. */
	public void testOverrideReplaces() throws ConfigurationException {
		List<PolymorphicConfiguration<? extends Authentication>> authentication =
			authentication(SHIPPED, application("config:override=\"true\""));

		assertEquals(authentication.toString(), 1, authentication.size());
		assertGatewayToken(authentication.get(0));
	}

	private static List<PolymorphicConfiguration<? extends Authentication>> authentication(String... layers)
			throws ConfigurationException {
		LLMProviderService.Config<?> config = ServiceConfigFixture.read(LLMProviderService.class, layers);
		return config.getProviders().get("openai").getAuthentication();
	}

	private static void assertApiKey(PolymorphicConfiguration<? extends Authentication> entry) {
		assertTrue(entry.toString(), entry instanceof ApiKey.Config);
		assertEquals("tl_openai_api_key", ((NamedSecretSource.Config) ((ApiKey.Config) entry).getSecret()).getName());
	}

	private static void assertGatewayToken(PolymorphicConfiguration<? extends Authentication> entry) {
		assertTrue(entry.toString(), entry instanceof HeaderCredentials.Config);
		HeaderCredentials.Config header = (HeaderCredentials.Config) entry;
		assertEquals("X-Gateway", header.getHeader());
		assertEquals("tl_gateway_token", ((NamedSecretSource.Config) header.getSecret()).getName());
	}

}
