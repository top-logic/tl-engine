/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.ChainSecretStore;
import com.top_logic.basic.credential.DirectorySecretStore;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.EnvironmentSecretStore;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.credential.SecretReferences;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.basic.util.ResourcesModule;

/**
 * Test of the reason {@link SecretFunctions} gives for a secret that cannot be written or removed
 * from the application.
 */
@SuppressWarnings("javadoc")
public class TestSecretFunctions extends TestCase {

	private static final String SECRET = "test_secret_functions_secret";

	/**
	 * A configuration holding one secret.
	 */
	public interface Config extends ConfigurationItem {

		@Name("api-key")
		PolymorphicConfiguration<? extends SecretSource> getApiKey();

		void setApiKey(PolymorphicConfiguration<? extends SecretSource> value);

	}

	private Path _dir;

	private PolymorphicConfiguration<? extends SecretStore> _savedStore;

	private Map<String, SecretStoreService.SecretOverride> _savedOverrides;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = Files.createTempDirectory("TestSecretFunctions");
		SecretStoreService.Config global = global();
		_savedStore = global.getStore();
		_savedOverrides = new LinkedHashMap<>(global.getOverrides());
		global.getOverrides().clear();
	}

	@Override
	protected void tearDown() throws Exception {
		SecretStoreService.Config global = global();
		global.setStore(_savedStore);
		global.getOverrides().clear();
		global.getOverrides().putAll(_savedOverrides);
		restartService();
		System.clearProperty(SECRET);
		try (Stream<Path> files = Files.walk(_dir)) {
			files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
		}
		super.tearDown();
	}

	/**
	 * Without a reference, and for a secret that is not given by its name, the store of the
	 * installation is not asked.
	 */
	public void testSecretWithoutName() throws Exception {
		install(directoryStore(_dir));
		EnvironmentSecretSource.Config variable =
			(EnvironmentSecretSource.Config) TypedConfiguration
				.createConfigItemForImplementationClass(EnvironmentSecretSource.class);
		variable.setName(SECRET);
		SecretReference reference = reference(variable);

		assertEquals(I18NConstants.ERROR_SECRET_NOT_NAMED, SecretFunctions.storeProblem(reference));
		assertEquals(I18NConstants.ERROR_SECRET_NOT_NAMED, SecretFunctions.removeProblem(reference));
		assertEquals(I18NConstants.ERROR_SECRET_NOT_NAMED, SecretFunctions.storeProblem(null));
		assertEquals(I18NConstants.ERROR_SECRET_NOT_NAMED, SecretFunctions.removeProblem(null));
		assertFalse(SecretFunctions.storable(null));
		assertFalse(SecretFunctions.removable(null));
	}

	/**
	 * An override of the name is the reason, also where the store could take the secret.
	 */
	public void testOverriddenSecret() throws Exception {
		SecretStoreService.SecretOverride override =
			TypedConfiguration.newConfigItem(SecretStoreService.SecretOverride.class);
		override.setName(SECRET);
		EnvironmentSecretSource.Config variable =
			(EnvironmentSecretSource.Config) TypedConfiguration
				.createConfigItemForImplementationClass(EnvironmentSecretSource.class);
		variable.setName(SECRET);
		override.setSource(variable);
		global().getOverrides().put(SECRET, override);
		install(directoryStore(_dir));

		assertEquals(com.top_logic.basic.credential.I18NConstants.ERROR_SECRET_OVERRIDDEN__NAME.fill(SECRET),
			SecretFunctions.storeProblem(named()));
		assertEquals(com.top_logic.basic.credential.I18NConstants.ERROR_SECRET_OVERRIDDEN__NAME.fill(SECRET),
			SecretFunctions.removeProblem(named()));
	}

	/**
	 * A store that never takes written secrets is reported as such.
	 */
	public void testNoWritableStore() throws Exception {
		install(TypedConfiguration.createConfigItemForImplementationClass(EnvironmentSecretStore.class));

		assertEquals(
			com.top_logic.basic.credential.I18NConstants.ERROR_NO_WRITABLE_SECRET_STORE__NAME.fill(SECRET),
			SecretFunctions.storeProblem(named()));
		assertFalse(SecretFunctions.storable(named()));
	}

	/**
	 * The store of a development deployment (the variables of the environment, then a directory of
	 * the developer) names its directory while that directory does not exist. Once it exists, the
	 * secret can be written, and it can be removed after it was written.
	 */
	public void testMissingDirectory() throws Exception {
		Path missing = _dir.resolve("missing");
		install(chain(TypedConfiguration.createConfigItemForImplementationClass(EnvironmentSecretStore.class),
			directoryStore(missing)));
		SecretReference reference = named();

		assertEquals(
			com.top_logic.basic.credential.I18NConstants.ERROR_SECRET_DIRECTORY_MISSING__PATH.fill(missing.toString()),
			SecretFunctions.storeProblem(reference));
		assertEquals(
			com.top_logic.basic.credential.I18NConstants.ERROR_SECRET_DIRECTORY_MISSING__PATH.fill(missing.toString()),
			SecretFunctions.removeProblem(reference));

		Files.createDirectory(missing);
		assertNull(SecretFunctions.storeProblem(reference));
		assertTrue(SecretFunctions.storable(reference));
		assertEquals(I18NConstants.ERROR_SECRET_NOT_STORED, SecretFunctions.removeProblem(reference));
		assertFalse(SecretFunctions.removable(reference));

		SecretFunctions.store(reference, "written");
		assertNull(SecretFunctions.removeProblem(reference));
		assertTrue(SecretFunctions.removable(reference));
	}

	/**
	 * A variable of the environment in front of the writable directory holding the name is the
	 * reason, with the store that holds it.
	 */
	public void testSecretHeldByPrecedingStore() throws Exception {
		System.setProperty(SECRET, "from-env");
		install(chain(TypedConfiguration.createConfigItemForImplementationClass(EnvironmentSecretStore.class),
			directoryStore(_dir)));

		assertEquals(
			com.top_logic.basic.credential.I18NConstants.ERROR_SECRET_HELD_BY_PRECEDING_STORE__NAME_STORE
				.fill(SECRET, SecretReferences.kindLabel(EnvironmentSecretStore.class)),
			SecretFunctions.storeProblem(named()));
	}

	private static SecretReference named() throws ConfigurationException {
		NamedSecretSource.Config source = (NamedSecretSource.Config) TypedConfiguration
			.createConfigItemForImplementationClass(NamedSecretSource.class);
		source.setName(SECRET);
		return reference(source);
	}

	private static SecretReference reference(PolymorphicConfiguration<? extends SecretSource> source) {
		Config config = TypedConfiguration.newConfigItem(Config.class);
		config.setApiKey(source);
		return SecretReferences.of(null, config).get(0);
	}

	private static PolymorphicConfiguration<? extends SecretStore> directoryStore(Path directory)
			throws ConfigurationException {
		DirectorySecretStore.Config store = (DirectorySecretStore.Config) TypedConfiguration
			.createConfigItemForImplementationClass(DirectorySecretStore.class);
		store.setDirectory(directory.toString());
		return store;
	}

	@SafeVarargs
	private static PolymorphicConfiguration<? extends SecretStore> chain(
			PolymorphicConfiguration<? extends SecretStore>... stores) throws ConfigurationException {
		ChainSecretStore.Config chain = (ChainSecretStore.Config) TypedConfiguration
			.createConfigItemForImplementationClass(ChainSecretStore.class);
		for (PolymorphicConfiguration<? extends SecretStore> store : stores) {
			chain.getStores().add(store);
		}
		return chain;
	}

	private static void install(PolymorphicConfiguration<? extends SecretStore> store) {
		global().setStore(store);
		restartService();
	}

	private static void restartService() {
		try {
			ModuleUtil.INSTANCE.restart(SecretStoreService.Module.INSTANCE);
		} catch (RestartException ex) {
			throw new AssertionError("Restart of the secret store service failed.", ex);
		}
	}

	private static SecretStoreService.Config global() {
		try {
			return (SecretStoreService.Config) ApplicationConfig.getInstance()
				.getServiceConfiguration(SecretStoreService.class);
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(null, TestSecretFunctions.class,
			ResourcesModule.Module.INSTANCE, SecretStoreService.Module.INSTANCE));
	}

}
