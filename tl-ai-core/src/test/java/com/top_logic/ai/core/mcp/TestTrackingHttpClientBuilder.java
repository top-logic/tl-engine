/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;

import junit.framework.TestCase;

import com.top_logic.basic.credential.HttpClients;

/**
 * Tests that a {@link TrackingHttpClientBuilder} ends the clients it has built, also one that is
 * built after it was closed.
 */
public class TestTrackingHttpClientBuilder extends TestCase {

	private static final Duration PATIENCE = Duration.ofSeconds(20);

	/**
	 * The builder passes the settings on and ends its clients with its close, not before.
	 */
	public void testCloseEndsBuiltClients() throws Exception {
		TrackingHttpClientBuilder builder = new TrackingHttpClientBuilder();
		HttpClient first = builder.connectTimeout(Duration.ofSeconds(7)).version(HttpClient.Version.HTTP_1_1).build();
		HttpClient second = builder.build();
		try {
			assertNotSame(first, second);
			assertEquals(Optional.of(Duration.ofSeconds(7)), first.connectTimeout());
			assertEquals(HttpClient.Version.HTTP_1_1, first.version());
			assertFalse(first.isTerminated());

			builder.close();

			assertTrue(first.awaitTermination(PATIENCE));
			assertTrue(second.awaitTermination(PATIENCE));
		} finally {
			HttpClients.close(first);
			HttpClients.close(second);
		}
	}

	/**
	 * A client built after the close is ended at once: nobody else would end it.
	 */
	public void testBuildAfterClose() throws Exception {
		TrackingHttpClientBuilder builder = new TrackingHttpClientBuilder();
		builder.close();

		HttpClient late = builder.build();
		try {
			assertTrue(late.awaitTermination(PATIENCE));
		} finally {
			HttpClients.close(late);
		}
	}

}
