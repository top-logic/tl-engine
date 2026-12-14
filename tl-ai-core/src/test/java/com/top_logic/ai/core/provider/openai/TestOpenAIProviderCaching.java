/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.openai;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import junit.framework.TestCase;

import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.provider.FixedCredentials;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ProviderRequest;

/**
 * Tests that {@link OpenAIResponsesProvider} includes caching directives in request JSON.
 */
public class TestOpenAIProviderCaching extends TestCase {

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	/** */
	public void testRequestIncludesStoreTrue() throws Exception {
		OpenAIResponsesProvider provider = TestResources.closeAfterTest(new OpenAIResponsesProvider(FixedCredentials.NONE));

		UserMessage msg = new UserMessage(
			UUID.randomUUID().toString(),
			Instant.now(),
			List.of(new TextContent("Hello")));

		ProviderRequest request = new ProviderRequest(
			"gpt-4.1-nano",
			"Be brief.",
			List.of(msg),
			List.of(),
			1024,
			Map.of());

		String json = provider.buildRequestJson(request);

		assertTrue("Request JSON must contain \"store\":true, was: " + json,
			json.contains("\"store\":true"));
	}
}
