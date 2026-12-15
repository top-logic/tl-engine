/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.lang.ref.WeakReference;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import junit.framework.TestCase;

import org.junit.Assume;

/**
 * Tests {@link HttpClientRegistry}: an owner ends the clients registered with it, also one that is
 * registered after the owner stopped, and a registry that does not keep its clients alive lets the
 * JDK release them.
 */
public class TestHttpClientRegistry extends TestCase {

	private static final Duration PATIENCE = Duration.ofSeconds(20);

	/**
	 * Closing the registry ends each registered client, not before.
	 */
	public void testCloseEndsRegisteredClients() throws Exception {
		for (HttpClientRegistry registry : new HttpClientRegistry[] { HttpClientRegistry.weak(),
			HttpClientRegistry.strong() }) {
			HttpClient first = HttpClient.newHttpClient();
			HttpClient second = HttpClient.newHttpClient();
			HttpClient other = HttpClient.newHttpClient();
			try {
				assertSame(first, registry.register(first));
				assertSame(second, registry.register(second));
				assertFalse(registry.isClosed());
				assertFalse("A registered client lives while its owner runs.", first.isTerminated());

				registry.close();

				assertTrue(registry.isClosed());
				assertTrue(first.awaitTermination(PATIENCE));
				assertTrue(second.awaitTermination(PATIENCE));
				assertFalse("A client of another owner is left alone (negative case).", other.isTerminated());

				// Closing again is harmless.
				registry.close();
			} finally {
				HttpClients.close(first);
				HttpClients.close(second);
				HttpClients.close(other);
			}
		}
	}

	/**
	 * A client registered after the owner stopped is ended at once.
	 */
	public void testRegisterAfterClose() throws Exception {
		HttpClientRegistry registry = HttpClientRegistry.weak();
		registry.close();

		HttpClient late = HttpClient.newHttpClient();
		try {
			assertSame(late, registry.register(late));

			assertTrue("The owner has stopped, nobody else ends the client.", late.awaitTermination(PATIENCE));
		} finally {
			HttpClients.close(late);
		}
	}

	/**
	 * A client that fails to end does not keep the clients after it from ending, and the failure is
	 * reported.
	 */
	public void testFailingClientDoesNotKeepTheOthers() throws Exception {
		HttpClientRegistry registry = HttpClientRegistry.strong();
		UnclosableHttpClient firstFailing = new UnclosableHttpClient();
		UnclosableHttpClient secondFailing = new UnclosableHttpClient();
		HttpClient client = HttpClient.newHttpClient();
		try {
			registry.register(firstFailing);
			registry.register(client);
			registry.register(secondFailing);

			try {
				registry.close();
				fail("The failure is reported.");
			} catch (IllegalStateException ex) {
				assertEquals(UnclosableHttpClient.MESSAGE, ex.getMessage());
				assertEquals("The second failure is not lost.", 1, ex.getSuppressed().length);
			}

			assertEquals(1, firstFailing.attempts());
			assertEquals(1, secondFailing.attempts());
			assertTrue(client.awaitTermination(PATIENCE));
		} finally {
			HttpClients.close(client);
		}
	}

	/**
	 * A registry that does not keep its clients alive holds no client that nobody else uses, so the
	 * JDK releases the client as without the registry.
	 */
	public void testWeakRegistryReleasesUnusedClient() throws Exception {
		HttpClientRegistry registry = HttpClientRegistry.weak();
		WeakReference<HttpClient> released = new WeakReference<>(registry.register(HttpClient.newHttpClient()));
		HttpClient used = registry.register(HttpClient.newHttpClient());
		try {
			long end = System.nanoTime() + PATIENCE.toNanos();
			while (released.get() != null && System.nanoTime() < end) {
				System.gc();
				TimeUnit.MILLISECONDS.sleep(20);
			}

			// Whether the JVM collects the client in time is not in the hands of the test.
			Assume.assumeTrue("The JVM did not collect the unused client within the deadline.",
				released.get() == null);
			assertFalse("A client in use lives on (negative case).", used.isTerminated());
		} finally {
			registry.close();
		}
		assertTrue(used.awaitTermination(PATIENCE));
	}

	/**
	 * A registry that keeps its clients ends a client that only the registry references.
	 */
	public void testStrongRegistryKeepsClient() {
		HttpClientRegistry registry = HttpClientRegistry.strong();
		int[] attempts = new int[1];
		registry.register(new UnclosableHttpClient() {
			@Override
			public void shutdownNow() {
				attempts[0]++;
				super.shutdownNow();
			}
		});

		try {
			registry.close();
			fail("The kept client is asked to end.");
		} catch (IllegalStateException ex) {
			assertEquals(1, attempts[0]);
		}
	}

}
