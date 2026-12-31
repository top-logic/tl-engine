/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;
import test.com.top_logic.basic.credential.FixedSecretSource;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.ChainSecretStore;
import com.top_logic.basic.credential.DirectorySecretStore;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.EnvironmentSecretStore;
import com.top_logic.basic.credential.NeededFor;
import com.top_logic.basic.credential.OptionalSecretConfig;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.credential.SecretReferences;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.secret.DatabaseSecretStore;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ActionValues;

/**
 * Test of the reasons {@link SecretFunctions#storeProblem(SecretReference)} and
 * {@link SecretFunctions#removeProblem(SecretReference)} why a secret cannot be written or
 * removed, and of the random values {@link SecretsPage#generate(ActionValues)} offers as secret,
 * each with the {@link SecretStoreService} started with an own configuration.
 */
@SuppressWarnings("javadoc")
public class TestSecretFunctions extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "config";

	private static final String OPTIONAL_TAG = "optional-config";

	private static final String STORES_TAG = "secret-stores";

	/** The implementation class of a {@link #STORES_TAG} configuration. */
	private static final String SERVICE_CLASS = " class='" + SecretStoreService.class.getName() + "'";

	private static final String SECRET = "test_secret_functions_secret";

	/** The values of a command without inputs. */
	private static final ActionValues NO_VALUES = ActionValues.of(null, ActionArguments.of("input", null), List.of());

	public interface Config extends ConfigurationItem {

		String API_KEY = "api-key";

		@Name(API_KEY)
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getApiKey();

		String DB_PASSWORD = "db-password";

		@Name(DB_PASSWORD)
		@Format(SecretSourceFormat.class)
		@NeededFor(SecretPhase.STARTUP)
		PolymorphicConfiguration<? extends SecretSource> getDbPassword();

	}

	/** A {@link Config} whose secrets may be declared {@link OptionalSecretConfig#isOptional() optional}. */
	public interface OptionalConfig extends Config, OptionalSecretConfig {
		// Pure sum interface.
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

	public void testNoReference() {
		assertProblems(I18NConstants.ERROR_SECRET_NOT_NAMED, I18NConstants.ERROR_SECRET_NOT_NAMED, null);
	}

	public void testNotNamed() throws Exception {
		install(directoryStore());
		SecretReference reference = reference("<api-key class='" + EnvironmentSecretSource.class.getName()
			+ "' name='" + SECRET + "'/>");
		assertNull(reference.getSecretName());

		assertProblems(I18NConstants.ERROR_SECRET_NOT_NAMED, I18NConstants.ERROR_SECRET_NOT_NAMED, reference);
	}

	/**
	 * An absent secret is either missing or optional, one that is set is only available. An optional
	 * secret can be written like any other.
	 */
	public void testOptional() throws Exception {
		install(directoryStore());
		assertStatus(false, true, false, named());
		assertStatus(false, false, true, namedOptional());
		assertStatus(false, false, false, null);
		assertProblems(null, I18NConstants.ERROR_SECRET_NOT_IN_WRITABLE_STORE, namedOptional());

		SecretFunctions.store(namedOptional(), "value");
		assertStatus(true, false, false, namedOptional());
	}

	private static void assertStatus(boolean available, boolean missing, boolean optional, SecretReference reference) {
		assertEquals(available, SecretFunctions.available(reference));
		assertEquals(missing, SecretFunctions.missing(reference));
		assertEquals(optional, SecretFunctions.optional(reference));
	}

	public void testOverridden() throws Exception {
		install(directoryStore()
			+ "<overrides><override name='" + SECRET + "'>" + FixedSecretSource.element("source", "from-override")
			+ "</override></overrides>");

		ResKey expected = com.top_logic.basic.credential.I18NConstants.ERROR_SECRET_OVERRIDDEN__NAME.fill(SECRET);
		assertProblems(expected, expected, named());
	}

	public void testNoWritableStore() throws Exception {
		install("<store class='" + EnvironmentSecretStore.class.getName() + "'/>");

		ResKey expected =
			com.top_logic.basic.credential.I18NConstants.ERROR_NO_WRITABLE_SECRET_STORE__NAME.fill(SECRET);
		assertProblems(expected, expected, named());
	}

	public void testShadowedByStoreInFront() throws Exception {
		System.setProperty(SECRET, "from-env");
		install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME + "/>"
			+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/>"
			+ "</stores></store>");

		ResKey expected =
			com.top_logic.basic.credential.I18NConstants.ERROR_SECRET_HELD_BY_PRECEDING_STORE__NAME.fill(SECRET);
		assertProblems(expected, expected, named());
	}

	public void testStorable() throws Exception {
		install(directoryStore());
		SecretReference reference = named();

		assertProblems(null, I18NConstants.ERROR_SECRET_NOT_IN_WRITABLE_STORE, reference);

		Files.write(_dir.resolve(SECRET), "stored".getBytes(StandardCharsets.UTF_8));
		assertProblems(null, null, reference);
	}

	/**
	 * A secret needed to start the application can neither be written to the database nor removed
	 * from it.
	 */
	public void testStartupSecretInDatabase() throws Exception {
		install("<store class='" + DatabaseSecretStore.class.getName() + "'/>");

		SecretReference startup = startup();
		ResKey expected = com.top_logic.knowledge.secret.I18NConstants.ERROR_DATABASE_SECRET_FOR_STARTUP__NAME.fill(SECRET);
		assertProblems(expected, expected, startup);
		assertRefused(expected, () -> SecretFunctions.store(startup, "value"));
		assertRefused(expected, () -> SecretFunctions.remove(startup));

		assertProblems(null, I18NConstants.ERROR_SECRET_NOT_IN_WRITABLE_STORE, named());
	}

	/**
	 * A secret needed to start the application can be written to and removed from a writable
	 * directory.
	 */
	public void testStartupSecretInDirectory() throws Exception {
		install(directoryStore());
		SecretReference startup = startup();
		assertProblems(null, I18NConstants.ERROR_SECRET_NOT_IN_WRITABLE_STORE, startup);

		SecretFunctions.store(startup, "value");
		assertProblems(null, null, startup);
		assertTrue(SecretFunctions.available(startup()));

		assertTrue(SecretFunctions.remove(startup));
		assertTrue(SecretFunctions.missing(startup()));
	}

	/**
	 * A generated value has 256 random bits, written as 64 hexadecimal digits in groups of eight,
	 * and each call yields another one.
	 */
	public void testGenerate() {
		String first = SecretsPage.generate(NO_VALUES);
		String second = SecretsPage.generate(NO_VALUES);

		assertTrue("Unexpected format.", first.matches("[0-9a-f]{8}(-[0-9a-f]{8}){7}"));
		assertFalse("Generated twice.", first.equals(second));
	}

	/** Generating a value neither stores it nor touches a stored secret. */
	public void testGenerateStoresNothing() throws Exception {
		install(directoryStore());

		SecretsPage.generate(NO_VALUES);
		assertTrue(SecretFunctions.missing(named()));

		SecretFunctions.store(named(), "stored");
		SecretsPage.generate(NO_VALUES);
		assertEquals("stored", Files.readString(_dir.resolve(SECRET)));
		assertEquals(List.of(SECRET), List.of(_dir.toFile().list()));
	}

	public void testServiceNotStarted() throws Exception {
		SecretReference reference = named();
		ModuleUtil.INSTANCE.shutDown(SecretStoreService.Module.INSTANCE);
		try {
			ResKey expected = com.top_logic.basic.credential.I18NConstants.ERROR_WRITABLE_SECRET_STORE_NOT_STARTED;
			assertProblems(expected, expected, reference);
		} finally {
			ModuleUtil.INSTANCE.startUp(SecretStoreService.Module.INSTANCE);
		}
	}

	private static void assertProblems(ResKey storeProblem, ResKey removeProblem, SecretReference reference) {
		assertEquals(storeProblem, SecretFunctions.storeProblem(reference));
		assertEquals(removeProblem, SecretFunctions.removeProblem(reference));
		assertEquals(storeProblem == null, SecretFunctions.storable(reference));
		assertEquals(removeProblem == null, SecretFunctions.removable(reference));
	}

	private static void assertRefused(ResKey expected, Runnable operation) {
		try {
			operation.run();
		} catch (I18NRuntimeException ex) {
			assertEquals(expected, ex.getErrorKey());
			return;
		}
		fail("Operation must be refused.");
	}

	private SecretReference startup() throws ConfigurationException {
		SecretReference reference =
			reference("<" + Config.DB_PASSWORD + " name='" + SECRET + "'/>");
		assertEquals(SECRET, reference.getSecretName());
		assertEquals(SecretPhase.STARTUP, reference.getPhase());
		return reference;
	}

	private SecretReference named() throws ConfigurationException {
		SecretReference reference = reference("<api-key name='" + SECRET + "'/>");
		assertEquals(SECRET, reference.getSecretName());
		return reference;
	}

	private SecretReference namedOptional() throws ConfigurationException {
		return onlyReference("<" + OPTIONAL_TAG + " " + OptionalSecretConfig.OPTIONAL + "='true'><" + Config.API_KEY
			+ " name='" + SECRET + "'/></" + OPTIONAL_TAG + ">");
	}

	private SecretReference reference(String apiKey) throws ConfigurationException {
		return onlyReference("<" + ROOT_TAG + ">" + apiKey + "</" + ROOT_TAG + ">");
	}

	private SecretReference onlyReference(String xml) throws ConfigurationException {
		Config config = read(xml);
		List<SecretReference> references = SecretReferences.of(null, config);
		assertEquals(1, references.size());
		return references.get(0);
	}

	private String directoryStore() {
		return "<store class='" + DirectorySecretStore.class.getName() + "' directory='" + _dir + "'/>";
	}

	/**
	 * Installs the given content of a {@link SecretStoreService.Config} as configuration of the
	 * running service.
	 */
	private void install(String content) throws ConfigurationException {
		SecretStoreService.Config config = read("<" + STORES_TAG + SERVICE_CLASS + ">" + content + "</" + STORES_TAG + ">");
		SecretStoreService.Config global = global();
		global.setStore(TypedConfiguration.copy(config.getStore()));
		global.getOverrides().clear();
		for (SecretStoreService.SecretOverride override : config.getOverrides().values()) {
			SecretStoreService.SecretOverride copy = TypedConfiguration.copy(override);
			global.getOverrides().put(copy.getName(), copy);
		}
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

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		Map<String, ConfigurationDescriptor> result = new HashMap<>();
		result.put(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(Config.class));
		result.put(OPTIONAL_TAG, TypedConfiguration.getConfigurationDescriptor(OptionalConfig.class));
		result.put(STORES_TAG, TypedConfiguration.getConfigurationDescriptor(SecretStoreService.Config.class));
		return result;
	}

	public static Test suite() {
		return suite(TestSecretFunctions.class, SecretStoreService.Module.INSTANCE,
			SecureRandomService.Module.INSTANCE);
	}

}
