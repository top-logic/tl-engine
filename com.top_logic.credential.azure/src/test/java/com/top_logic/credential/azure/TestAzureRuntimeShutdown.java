/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.azure;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;

import test.com.top_logic.credential.azure.AbstractAzureMockTest;
import test.com.top_logic.credential.azure.RecordingHttpClientProvider;
import test.com.top_logic.credential.azure.TestingCredentials;

import com.azure.core.util.Configuration;
import com.azure.core.util.SharedExecutorService;

import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.LiveThreads;

import reactor.core.scheduler.Schedulers;

/**
 * Tests that the {@link AzureRuntime} owns what the Azure SDK starts: its shutdown ends the HTTP
 * clients and the thread pools, a request without the running service fails, and a restarted
 * service serves the Azure SDK clients created before.
 */
@SuppressWarnings("javadoc")
public class TestAzureRuntimeShutdown extends AbstractAzureMockTest {

	/** The prefix Reactor gives the names of the threads of its bounded elastic scheduler. */
	private static final String BOUNDED_ELASTIC = "boundedElastic-";

	private static final long PATIENCE_SECONDS = 20;

	private static final String SECRET_VALUE = "value";

	private static final String SECRET_BUNDLE = "{\"value\":\"" + SECRET_VALUE + "\"}";

	private static final String FIRST = "first";

	private static final String SECOND = "second";

	private static final String SLOW = "slow";

	private final CountDownLatch _released = new CountDownLatch(1);

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		respond(path(FIRST), (count, request) -> new Object[] { 200, SECRET_BUNDLE });
		respond(path(SECOND), (count, request) -> new Object[] { 200, SECRET_BUNDLE });
		respond(path(SLOW), (count, request) -> {
			try {
				_released.await(PATIENCE_SECONDS, TimeUnit.SECONDS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			return new Object[] { 200, SECRET_BUNDLE };
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_released.countDown();
		Configuration.getGlobalConfiguration().remove(Configuration.PROPERTY_AZURE_HTTP_CLIENT_IMPLEMENTATION);
		// The setup of the suite expects the service to be running when it stops it.
		if (!AzureRuntime.Module.INSTANCE.isActive()) {
			ModuleUtil.INSTANCE.startUp(AzureRuntime.Module.INSTANCE);
		}
		super.tearDown();
	}

	private static String path(String secret) {
		return "/secrets/" + secret;
	}

	private SecretStore vault(String attributes) throws Exception {
		return store("<store class='" + KeyVaultSecretStore.class.getName() + "' vault-url='" + url("/") + "' "
			+ attributes + "><credentials class='" + TestingCredentials.class.getName() + "'/></store>");
	}

	private CredentialProvider managedIdentity() throws Exception {
		return credentials("<credentials class='" + ManagedIdentityCredentials.class.getName() + "' resource='"
			+ uniqueResource("https://vault.azure.net") + "'/>");
	}

	/**
	 * The HTTP client of a request, a thread of Reactor and the thread pool of the Azure SDK live
	 * while the service runs (negative case) and end with its shutdown. After a restart of the
	 * service, the Azure SDK client created before sends requests again.
	 */
	public void testShutdownEndsClientsAndPools() throws Exception {
		Set<Thread> before = LiveThreads.httpClientSelectors().live();
		SecretStore store = vault("");
		assertEquals(SECRET_VALUE, store.getSecret(FIRST, SecretPhase.RUNTIME));
		Set<Thread> selectors = LiveThreads.httpClientSelectors()
			.assertSomeStartedSince("The request is sent with a client of the service", before);
		Thread worker = runOnBoundedElastic();
		SharedExecutorService shared = SharedExecutorService.getInstance();
		shared.submit(() -> {
			// Makes the Azure SDK create its thread pool.
		}).get(PATIENCE_SECONDS, TimeUnit.SECONDS);
		ScheduledExecutorService pool = shared.getExecutorService();
		assertNotNull("The Azure SDK has a thread pool.", pool);

		for (Thread selector : selectors) {
			assertTrue("The client lives while the service runs.", selector.isAlive());
		}
		assertTrue("The Reactor thread lives while the service runs.", worker.isAlive());
		assertFalse("The thread pool of the Azure SDK runs while the service runs.", pool.isShutdown());

		ModuleUtil.INSTANCE.shutDown(AzureRuntime.Module.INSTANCE);

		LiveThreads.httpClientSelectors().assertNoneStartedSince("The clients end with the service", before);
		worker.join(TimeUnit.SECONDS.toMillis(PATIENCE_SECONDS));
		assertFalse("The Reactor thread ends with the service.", worker.isAlive());
		LiveThreads.withPrefix(BOUNDED_ELASTIC).assertNoneStartedSince("No Reactor thread outlives the service",
			Collections.emptySet());
		assertTrue("The thread pool of the Azure SDK is shut down.", pool.isShutdown());
		assertTrue("The thread pool of the Azure SDK ends.", pool.awaitTermination(PATIENCE_SECONDS, TimeUnit.SECONDS));
		assertNotSame("The Azure SDK has released its thread pool.", pool, shared.getExecutorService());

		ModuleUtil.INSTANCE.startUp(AzureRuntime.Module.INSTANCE);
		assertEquals("The store sends with a client of the restarted service.", SECRET_VALUE,
			store.getSecret(SECOND, SecretPhase.RUNTIME));
		assertTrue("Reactor works after a restart of the service.", runOnBoundedElastic().isAlive());
	}

	/**
	 * Creating Azure SDK clients starts no HTTP client, with and without the running service.
	 */
	public void testConstructionStartsNoClient() throws Exception {
		Set<Thread> before = LiveThreads.httpClientSelectors().live();

		vault("");
		managedIdentity();
		LiveThreads.httpClientSelectors().assertNoneStartedSince("Creation with the service", before);

		ModuleUtil.INSTANCE.shutDown(AzureRuntime.Module.INSTANCE);
		vault("");
		managedIdentity();
		LiveThreads.httpClientSelectors().assertNoneStartedSince("Creation without the service", before);
	}

	/**
	 * A request without the running service fails with the error of the module and is not sent.
	 */
	public void testRequestWithoutServiceFails() throws Exception {
		ModuleUtil.INSTANCE.shutDown(AzureRuntime.Module.INSTANCE);
		Set<Thread> before = LiveThreads.httpClientSelectors().live();
		SecretStore store = vault("");
		CredentialProvider provider = managedIdentity();

		assertNotRunning(() -> store.getSecret(FIRST, SecretPhase.RUNTIME));
		assertNotRunning(() -> store.lookup(FIRST, SecretPhase.RUNTIME));
		assertNotRunning(() -> authenticate(provider));

		assertEquals(0, requests(path(FIRST)).size());
		assertEquals(0, requests(IMDS_PATH).size());
		LiveThreads.httpClientSelectors().assertNoneStartedSince("A refused request starts no client", before);
	}

	/**
	 * A request of an Azure SDK client that has sent requests fails after the shutdown of the
	 * service.
	 */
	public void testRequestAfterShutdownFails() throws Exception {
		SecretStore store = vault("");
		assertEquals(SECRET_VALUE, store.getSecret(FIRST, SecretPhase.RUNTIME));

		ModuleUtil.INSTANCE.shutDown(AzureRuntime.Module.INSTANCE);

		assertNotRunning(() -> store.getSecret(SECOND, SecretPhase.RUNTIME));
		assertEquals(0, requests(path(SECOND)).size());
	}

	/**
	 * The request timeout of the connection options ends a request that gets no response.
	 */
	public void testRequestTimeout() throws Exception {
		SecretStore store = vault("request-timeout='300ms'");
		try {
			store.getSecret(SLOW, SecretPhase.RUNTIME);
			fail("Request without response not ended.");
		} catch (I18NRuntimeException ex) {
			assertEquals(I18NConstants.ERROR_VAULT_UNREACHABLE__URL.fill(url("")), ex.getErrorKey());
		}
		assertEquals(1, requests(path(SLOW)).size());
	}

	/**
	 * A provider selected in the Azure configuration creates the client, and the shutdown of the
	 * service succeeds with such a client.
	 */
	public void testSelectedProviderIsHonored() throws Exception {
		// The Azure SDK reads a system property or environment variable only once, so the selection
		// is set in its configuration.
		Configuration.getGlobalConfiguration().put(Configuration.PROPERTY_AZURE_HTTP_CLIENT_IMPLEMENTATION,
			RecordingHttpClientProvider.class.getName());
		int before = RecordingHttpClientProvider.created();
		SecretStore store = vault("");

		assertEquals("Creation takes no client from the provider.", before, RecordingHttpClientProvider.created());
		assertEquals(SECRET_VALUE, store.getSecret(FIRST, SecretPhase.RUNTIME));
		assertEquals(SECRET_VALUE, store.getSecret(SECOND, SecretPhase.RUNTIME));
		assertEquals("The store has one client of the provider.", before + 1, RecordingHttpClientProvider.created());

		ModuleUtil.INSTANCE.shutDown(AzureRuntime.Module.INSTANCE);
		assertFalse(AzureRuntime.Module.INSTANCE.isActive());
	}

	/**
	 * Without a selected provider, the provider of the class path creates no client.
	 */
	public void testNoProviderWithoutSelection() throws Exception {
		int before = RecordingHttpClientProvider.created();

		assertEquals(SECRET_VALUE, vault("").getSecret(FIRST, SecretPhase.RUNTIME));

		assertEquals(before, RecordingHttpClientProvider.created());
	}

	private static void assertNotRunning(Runnable request) {
		try {
			request.run();
			fail("Request without the running service not refused.");
		} catch (I18NRuntimeException ex) {
			assertEquals(I18NConstants.ERROR_AZURE_RUNTIME_NOT_RUNNING, ex.getErrorKey());
		}
	}

	/**
	 * Runs a task on the bounded elastic scheduler of Reactor.
	 *
	 * @return The thread that ran the task.
	 */
	private static Thread runOnBoundedElastic() throws InterruptedException {
		AtomicReference<Thread> worker = new AtomicReference<>();
		CountDownLatch ran = new CountDownLatch(1);
		Schedulers.boundedElastic().schedule(() -> {
			worker.set(Thread.currentThread());
			ran.countDown();
		});
		assertTrue("The scheduler runs the task.", ran.await(PATIENCE_SECONDS, TimeUnit.SECONDS));
		return worker.get();
	}

	public static Test suite() {
		return suite(TestAzureRuntimeShutdown.class);
	}

}
