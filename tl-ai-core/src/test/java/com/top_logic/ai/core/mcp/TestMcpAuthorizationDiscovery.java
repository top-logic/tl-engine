/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.URI;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

/**
 * Tests how {@link McpAuthorizationDiscovery} reads the challenge of an MCP server and where it
 * looks for the metadata of the server.
 */
public class TestMcpAuthorizationDiscovery extends TestCase {

	/** The parameters of the bearer challenge, quoted or not, with escapes in quoted values. */
	public void testBearerChallenge() {
		Map<String, String> challenge = McpAuthorizationDiscovery.bearerChallenge(List.of(
			"Basic realm=\"other\"",
			"Bearer error=\"invalid_token\", resource_metadata=\"https://mcp.example.com/.well-known/x\","
				+ " scope=\"read \\\"all\\\"\", Realm=plain"));

		assertEquals("https://mcp.example.com/.well-known/x", challenge.get("resource_metadata"));
		assertEquals("read \"all\"", challenge.get("scope"));
		assertEquals("plain", challenge.get("realm"));
		assertNull("Basic carries no parameters of the bearer challenge.", challenge.get("other"));
	}

	/** A server that sends no bearer challenge says nothing. */
	public void testNoBearerChallenge() {
		assertEquals(Map.of(), McpAuthorizationDiscovery.bearerChallenge(List.of("Basic realm=\"x\"")));
		assertEquals(Map.of(), McpAuthorizationDiscovery.bearerChallenge(List.of()));
	}

	/**
	 * The metadata are looked for with the path of the resource behind the well-known path first,
	 * then at the well-known path alone (RFC 9728, section 3.1); the query does not count.
	 */
	public void testWellKnownUrls() {
		assertEquals(List.of(
			URI.create("https://mcp.example.com:8443/.well-known/oauth-protected-resource/app/mcp"),
			URI.create("https://mcp.example.com:8443/.well-known/oauth-protected-resource")),
			McpAuthorizationDiscovery.wellKnownUrls(URI.create("https://mcp.example.com:8443/app/mcp?x=1")));
		assertEquals(List.of(URI.create("https://mcp.example.com/.well-known/oauth-protected-resource")),
			McpAuthorizationDiscovery.wellKnownUrls(URI.create("https://mcp.example.com/")));
	}

}
