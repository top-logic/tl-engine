/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.azure;

import java.util.Collection;
import java.util.Collections;
import java.util.concurrent.Callable;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.credential.azure.AbstractAzureMockTest;
import test.com.top_logic.credential.azure.TestingCredentials;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.module.ModuleSystem;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.util.ResourcesModule;

/**
 * Tests that the {@link AzureRuntime} of an application runs when a service that depends on the
 * {@link SecretStoreService} only reads a secret from Azure in its own start.
 */
@SuppressWarnings("javadoc")
public class TestAzureRuntimeStartOrder extends AbstractAzureMockTest {

	private static final String SECRET = "db-password";

	private static final String SECRET_PATH = "/secrets/" + SECRET;

	private static final String SECRET_VALUE = "value";

	/**
	 * Service of the test reading a secret in its start.
	 */
	public static final class SecretReader extends ManagedClass {

		/** What the service reads in its start, set by the running test. */
		static volatile Callable<String> _secret;

		/** What the service has read in its start. */
		static volatile String _read;

		@Override
		protected void startUp() {
			super.startUp();
			try {
				_read = _secret.call();
			} catch (RuntimeException ex) {
				throw ex;
			} catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		}

		/**
		 * Module for {@link SecretReader}, depending on the {@link SecretStoreService} only.
		 */
		public static final class Module extends BasicRuntimeModule<SecretReader> {

			/** Singleton. */
			public static final Module INSTANCE = new Module();

			private Module() {
				// Singleton.
			}

			@Override
			public Collection<? extends Class<? extends BasicRuntimeModule<?>>> getDependencies() {
				return Collections.singletonList(SecretStoreService.Module.class);
			}

			@Override
			public Class<SecretReader> getImplementation() {
				return SecretReader.class;
			}

			@Override
			protected SecretReader newImplementationInstance() throws ModuleException {
				return new SecretReader();
			}
		}
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		respond(SECRET_PATH, (count, request) -> new Object[] { 200, "{\"value\":\"" + SECRET_VALUE + "\"}" });
		SecretStore store = store("<store class='" + KeyVaultSecretStore.class.getName() + "' vault-url='"
			+ url("/") + "'><credentials class='" + TestingCredentials.class.getName() + "'/></store>");
		SecretReader._read = null;
		SecretReader._secret = () -> store.getSecret(SECRET, SecretPhase.RUNTIME);
	}

	@Override
	protected void tearDown() throws Exception {
		ModuleUtil.INSTANCE.shutDown(SecretReader.Module.INSTANCE);
		ModuleUtil.INSTANCE.shutDown(AzureRuntime.Module.INSTANCE);
		ModuleUtil.INSTANCE.shutDown(SecretStoreService.Module.INSTANCE);
		SecretReader._secret = null;
		super.tearDown();
	}

	/**
	 * The configuration of the module activates the service for an application.
	 */
	public void testServiceIsConfigured() throws Exception {
		boolean enabled = false;
		ModuleSystem.Config config =
			(ModuleSystem.Config) ApplicationConfig.getInstance().getServiceConfiguration(ModuleSystem.class);
		for (ModuleSystem.ModuleConfiguration module : config.getModules()) {
			if (module.getModule() == AzureRuntime.Module.class) {
				enabled = module.isEnabled();
			}
		}
		assertTrue(enabled);
		assertSame(SecretStoreService.Module.class, AzureRuntime.Module.INSTANCE.getExtendedService());
	}

	/**
	 * Starting a service that depends on the secret storage only starts the {@link AzureRuntime}
	 * before it: the request in its start succeeds.
	 */
	public void testRunsBeforeDependentOfSecretStorage() throws Exception {
		assertFalse(SecretStoreService.Module.INSTANCE.isActive());
		assertFalse(AzureRuntime.Module.INSTANCE.isActive());

		ModuleUtil.INSTANCE.startUp(SecretReader.Module.INSTANCE);

		assertTrue(AzureRuntime.Module.INSTANCE.isActive());
		assertEquals(SECRET_VALUE, SecretReader._read);
		assertEquals(1, requests(SECRET_PATH).size());
	}

	/**
	 * Without the {@link AzureRuntime}, the request in the start of the service fails with the
	 * error of the module.
	 */
	public void testRequestInStartFailsWithoutService() throws Exception {
		ModuleUtil.INSTANCE.startUp(SecretStoreService.Module.INSTANCE);
		ModuleUtil.INSTANCE.shutDown(AzureRuntime.Module.INSTANCE);
		assertTrue(SecretStoreService.Module.INSTANCE.isActive());

		try {
			ModuleUtil.INSTANCE.startUp(SecretReader.Module.INSTANCE);
			fail("Request without the running service not refused.");
		} catch (ModuleException ex) {
			Throwable cause = ex.getCause();
			assertTrue(String.valueOf(cause), cause instanceof I18NRuntimeException);
			assertEquals(I18NConstants.ERROR_AZURE_RUNTIME_NOT_RUNNING, ((I18NRuntimeException) cause).getErrorKey());
		}
		assertFalse(SecretReader.Module.INSTANCE.isActive());
		assertEquals(0, requests(SECRET_PATH).size());
	}

	/**
	 * The suite runs with the module system of an application, which knows the configured
	 * services, but starts neither the secret storage nor the {@link AzureRuntime}.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(testConfiguration(),
			TestAzureRuntimeStartOrder.class, ResourcesModule.Module.INSTANCE, ModuleSystem.Module.INSTANCE));
	}

}
