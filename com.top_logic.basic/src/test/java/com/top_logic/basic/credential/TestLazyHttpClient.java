/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLContext;

import junit.framework.TestCase;

/**
 * Tests {@link LazyHttpClient}: the client is created with the first use only and ends with its
 * owner.
 */
public class TestLazyHttpClient extends TestCase {

	private static final Duration PATIENCE = Duration.ofSeconds(20);

	private final AtomicInteger _created = new AtomicInteger();

	private HttpClient create() {
		_created.incrementAndGet();
		return HttpClient.newHttpClient();
	}

	/**
	 * The client is created once, with the first use, and ended by the close.
	 */
	public void testCreatedOnceAndEnded() throws Exception {
		LazyHttpClient lazy = new LazyHttpClient(this::create);
		assertEquals("No client before the first use.", 0, _created.get());

		HttpClient client = lazy.get();
		try {
			assertSame(client, lazy.get());
			assertEquals(1, _created.get());
			assertFalse(client.isTerminated());

			lazy.close();

			assertTrue(client.awaitTermination(PATIENCE));
		} finally {
			HttpClients.close(client);
		}
	}

	/**
	 * An owner that never sent a request creates no client, also not when it is closed (negative
	 * case).
	 */
	public void testNoClientWithoutUse() {
		LazyHttpClient lazy = new LazyHttpClient(this::create);

		lazy.close();
		lazy.close();

		assertEquals(0, _created.get());
	}

	/**
	 * A closed owner creates no client that nobody would end.
	 */
	public void testNoClientAfterClose() {
		LazyHttpClient lazy = new LazyHttpClient(this::create);
		lazy.close();

		try {
			lazy.get();
			fail("A closed owner has no client.");
		} catch (IOException ex) {
			// A request of a closed owner fails like one sent with a closed client.
			assertEquals(0, _created.get());
		}
	}

	/**
	 * A pinned builder builds a client with the TLS settings of its creation: those of the given
	 * client TLS, or the default settings of the JVM without one. A plain builder without client TLS
	 * has no settings before the client is built (negative case).
	 */
	public void testPinnedBuilderKeepsTheTlsSettingsOfItsCreation() throws Exception {
		SSLContext own = SSLContext.getInstance("TLS");
		own.init(null, null, null);
		ClientTLS tls = () -> own;

		HttpClient withTls = HttpClients.newPinnedBuilder(tls).build();
		HttpClient withDefault = HttpClients.newPinnedBuilder(null).build();
		try {
			assertSame(own, withTls.sslContext());
			assertSame(SSLContext.getDefault(), withDefault.sslContext());
		} finally {
			HttpClients.close(withTls);
			HttpClients.close(withDefault);
		}
	}

}
