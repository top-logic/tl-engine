/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.credential;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.credential.BasicCredentials;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.EnvironmentSecretStore;
import com.top_logic.basic.credential.FileSecretSource;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.basic.credential.I18NConstants;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.NeededFor;
import com.top_logic.basic.credential.OptionalSecretConfig;
import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.credential.SecretReference.Status;
import com.top_logic.basic.credential.SecretReferences;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.basic.sql.AbstractConfiguredConnectionPoolBase.DataSourceConfig;
import com.top_logic.basic.util.ResKey;

/**
 * Test case for {@link SecretReferences}: finding the secrets in a configuration and checking
 * whether they are available.
 */
@SuppressWarnings("javadoc")
public class TestSecretReferences extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "config";

	private static final String SEP = SecretReferences.PATH_SEPARATOR;

	private static final String SECRET = "test_secret_references_secret";

	private static final String OVERRIDDEN = "test_secret_references_overridden";

	private static final String UNDEFINED = "test_secret_references_undefined";

	private static final String ENV_VALUE = "env-value-4711";

	private static final String FILE_VALUE = "file-value-4712";

	private static final String FIXED_VALUE = "fixed-value-4713";

	private static final String[] SECRET_VALUES = { ENV_VALUE, FILE_VALUE, FIXED_VALUE };

	public interface Config extends ConfigurationItem {

		@Name("api-key")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getApiKey();

		@Name("nested")
		Nested getNested();

		@Name("list")
		@EntryTag("nested")
		List<Nested> getList();

		@Name("entries")
		@Key(Entry.NAME_ATTRIBUTE)
		@EntryTag("entry")
		List<Entry> getEntries();

		@Name("by-name")
		@Key(Entry.NAME_ATTRIBUTE)
		@EntryTag("entry")
		Map<String, Entry> getByName();

		@Name("anonymous")
		@Key(OptionalKeyEntry.ID)
		@EntryTag("entry")
		List<OptionalKeyEntry> getAnonymous();

		@Name("credentials")
		PolymorphicConfiguration<? extends CredentialProvider> getCredentials();

		@Name("providers")
		List<PolymorphicConfiguration<? extends CredentialProvider>> getProviders();

	}

	public interface OptionalKeyEntry extends ConfigurationItem {

		String ID = "id";

		@Name(ID)
		@Nullable
		String getId();

		@Name("secret")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getSecret();

	}

	public interface Nested extends ConfigurationItem {

		@Name("password")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getPassword();

	}

	public interface Entry extends NamedConfigMandatory {

		@Name("secret")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getSecret();

	}

	/** Properties declaring the {@link SecretPhase} of their secret. */
	public interface PhaseConfig extends ConfigurationItem {

		@Name("runtime")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getRuntime();

		@Name("startup")
		@Format(SecretSourceFormat.class)
		@NeededFor(SecretPhase.STARTUP)
		PolymorphicConfiguration<? extends SecretSource> getStartup();

		@Name("nested")
		@NeededFor(SecretPhase.STARTUP)
		NestedPhases getNested();

		@Name("nested-list")
		@EntryTag("nested")
		@NeededFor(SecretPhase.STARTUP)
		List<NestedPhases> getNestedList();

		@Name("after")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getAfter();

		@Name("secret-name")
		@NeededFor(SecretPhase.STARTUP)
		String getSecretName();

		@Name("plain-text")
		String getPlainText();

	}

	/** A consumer whose secrets may be declared {@link OptionalSecretConfig#isOptional() optional}. */
	public interface OptionalConfig extends OptionalSecretConfig {

		@Name("secret")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getSecret();

		@Name("secret-name")
		@NeededFor(SecretPhase.RUNTIME)
		String getSecretName();

		@Name("nested")
		Nested getNested();

		@Name("consumers")
		@EntryTag("consumer")
		List<OptionalConfig> getConsumers();

	}

	/** Overrides annotated properties without repeating the annotation. */
	public interface OverridingPhaseConfig extends PhaseConfig {

		@Override
		PolymorphicConfiguration<? extends SecretSource> getStartup();

		@Override
		String getSecretName();

	}

	public interface NestedPhases extends ConfigurationItem {

		@Name("inherited")
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getInherited();

		@Name("own")
		@Format(SecretSourceFormat.class)
		@NeededFor(SecretPhase.RUNTIME)
		PolymorphicConfiguration<? extends SecretSource> getOwn();

	}

	/**
	 * {@link CredentialProvider} that is also a {@link SecretSource}, issuing its secret from a
	 * nested secret like a token provider, and counting the requests for its secret.
	 */
	public static class IssuingProvider extends AbstractConfiguredInstance<IssuingProvider.Config>
			implements CredentialProvider, SecretSource {

		static final AtomicInteger REQUESTS = new AtomicInteger();

		public interface Config extends PolymorphicConfiguration<IssuingProvider> {

			@Name("client-secret")
			@Format(SecretSourceFormat.class)
			PolymorphicConfiguration<? extends SecretSource> getClientSecret();

		}

		public IssuingProvider(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public String getSecret(SecretPhase phase) {
			REQUESTS.incrementAndGet();
			return "issued-token";
		}

		@Override
		public String lookup(SecretPhase phase) {
			REQUESTS.incrementAndGet();
			return null;
		}

		@Override
		public void authenticate(RequestAuthentication request) {
			request.setHeader(AUTHORIZATION, getSecret());
		}

		@Override
		public void invalidate() {
			// No cache.
		}

		@Override
		public boolean isAvailable() {
			return true;
		}

		@Override
		public ResKey reference() {
			return null;
		}

	}

	private Path _dir;

	private PolymorphicConfiguration<? extends SecretStore> _savedStore;

	private Map<String, SecretStoreService.SecretOverride> _savedOverrides;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = Files.createTempDirectory("TestSecretReferences");
		SecretStoreService.Config global = global();
		_savedStore = global.getStore();
		_savedOverrides = new LinkedHashMap<>(global.getOverrides());

		// The test configuration delivers the passwords of the test databases through a chain
		// with defaults; the tests start from the environment store the engine configures.
		global.setStore(TypedConfiguration.createConfigItemForImplementationClass(EnvironmentSecretStore.class));
		global.getOverrides().clear();
		restartService();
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

	public void testReferences() throws Exception {
		System.setProperty(SECRET, ENV_VALUE);
		Path missing = _dir.resolve("missing");
		Path empty = _dir.resolve("empty");
		write(empty, " \n");
		Path present = _dir.resolve("present");
		write(present, FILE_VALUE + "\n");

		Config config = read("<config>" + FixedSecretSource.element("api-key", FIXED_VALUE)
			+ "<nested><password name='" + SECRET + "'/></nested>"
			+ "<list><nested><password name='" + UNDEFINED + "'/></nested></list>"
			+ "<entries>"
			+ "<entry name='env'><secret class='" + EnvironmentSecretSource.class.getName() + "' name='" + UNDEFINED
			+ "'/></entry>"
			+ "<entry name='missing'><secret class='" + FileSecretSource.class.getName() + "' path='" + missing
			+ "'/></entry>"
			+ "</entries>"
			+ "<by-name>"
			+ "<entry name='empty'><secret class='" + FileSecretSource.class.getName() + "' path='" + empty
			+ "'/></entry>"
			+ "<entry name='present'><secret class='" + FileSecretSource.class.getName() + "' path='" + present
			+ "'/></entry>"
			+ "</by-name>"
			+ "</config>");

		List<SecretReference> references = SecretReferences.of(null, config);
		Map<String, SecretReference> byPath = byPath(references);
		assertEquals(byPath.keySet().toString(), 7, references.size());

		SecretReference fixed = byPath.get("api-key");
		assertEquals(FixedSecretSource.class, fixed.getKind());
		assertEquals(Status.AVAILABLE, fixed.getStatus());
		assertNull(fixed.getReference());
		assertNull(fixed.getResolvedBy());
		assertNull(fixed.getSecretName());
		assertNull(fixed.getMessage());

		SecretReference named = byPath.get("nested" + SEP + "password");
		assertEquals(NamedSecretSource.class, named.getKind());
		assertEquals(Status.AVAILABLE, named.getStatus());
		assertEquals(ResKey.text(SECRET), named.getReference());
		assertEquals(SECRET, named.getSecretName());
		assertEquals(SecretReferences.kindLabel(EnvironmentSecretStore.class), named.getResolvedBy());

		SecretReference namedMissing = byPath.get("list[0]" + SEP + "password");
		assertEquals(Status.MISSING, namedMissing.getStatus());
		assertEquals(UNDEFINED, namedMissing.getSecretName());
		assertEquals(I18NConstants.ERROR_SECRET_VARIABLE_UNDEFINED__NAME.fill(UNDEFINED), namedMissing.getMessage());

		SecretReference env = byPath.get("entries[env]" + SEP + "secret");
		assertEquals(EnvironmentSecretSource.class, env.getKind());
		assertEquals(Status.MISSING, env.getStatus());
		assertEquals(ResKey.text(UNDEFINED), env.getReference());
		assertNull(env.getResolvedBy());
		assertNull("A variable is no named secret.", env.getSecretName());

		SecretReference fileMissing = byPath.get("entries[missing]" + SEP + "secret");
		assertEquals(FileSecretSource.class, fileMissing.getKind());
		assertEquals(Status.MISSING, fileMissing.getStatus());
		assertEquals(ResKey.text(missing.toString()), fileMissing.getReference());
		assertEquals(I18NConstants.ERROR_SECRET_FILE_UNREADABLE__PATH.fill(missing.toString()),
			fileMissing.getMessage());

		SecretReference fileEmpty = byPath.get("by-name[empty]" + SEP + "secret");
		assertEquals(Status.ERROR, fileEmpty.getStatus());
		assertEquals(I18NConstants.ERROR_SECRET_FILE_EMPTY__PATH.fill(empty.toString()), fileEmpty.getMessage());

		SecretReference filePresent = byPath.get("by-name[present]" + SEP + "secret");
		assertEquals(Status.AVAILABLE, filePresent.getStatus());

		assertNoSecret(references);
	}

	public void testIssuingProviderNotListed() throws Exception {
		IssuingProvider.REQUESTS.set(0);
		Config config = read("<config>"
			+ "<credentials class='" + IssuingProvider.class.getName() + "'>"
			+ FixedSecretSource.element("client-secret", FIXED_VALUE) + "</credentials>"
			+ "<providers>"
			+ "<provider class='" + BasicCredentials.class.getName() + "' user='x-access-token'>"
			+ "<password class='" + IssuingProvider.class.getName() + "'>"
			+ FixedSecretSource.element("client-secret", FIXED_VALUE) + "</password>"
			+ "</provider>"
			+ "</providers>"
			+ "</config>");

		List<SecretReference> references = SecretReferences.of(null, config);

		Map<String, SecretReference> byPath = byPath(references);
		assertEquals(Set.of("credentials" + SEP + "client-secret",
			"providers[0]" + SEP + "password" + SEP + "client-secret"), byPath.keySet());
		for (SecretReference reference : references) {
			assertEquals(FixedSecretSource.class, reference.getKind());
			assertEquals(Status.AVAILABLE, reference.getStatus());
		}
		assertEquals("The issued secret must not be requested.", 0, IssuingProvider.REQUESTS.get());
		assertNoSecret(references);
	}

	public void testOverride() throws Exception {
		Path file = _dir.resolve("overridden");
		write(file, FILE_VALUE);
		SecretStoreService.Config global = global();
		SecretStoreService.SecretOverride override =
			TypedConfiguration.newConfigItem(SecretStoreService.SecretOverride.class);
		override.setName(OVERRIDDEN);
		FileSecretSource.Config source = TypedConfiguration.newConfigItem(FileSecretSource.Config.class);
		source.setPath(file.toString());
		override.setSource(source);
		global.getOverrides().put(OVERRIDDEN, override);
		restartService();

		Config config = read("<config><api-key name='" + OVERRIDDEN + "'/></config>");
		List<SecretReference> references = SecretReferences.of(null, config);
		assertEquals(1, references.size());
		SecretReference reference = references.get(0);
		assertEquals(Status.AVAILABLE, reference.getStatus());
		assertEquals(I18NConstants.SECRET_RESOLVED_BY_OVERRIDE__SOURCE.fill(
			I18NConstants.SECRET_DESCRIPTION__KIND_DETAIL.fill(SecretReferences.kindLabel(FileSecretSource.class),
				ResKey.text(file.toString()))),
			reference.getResolvedBy());

		Files.delete(file);
		SecretReference missing = SecretReferences.of(null, config).get(0);
		assertEquals("Absent override file is a missing secret.", Status.MISSING, missing.getStatus());

		assertNoSecret(references);
	}

	/**
	 * The description of the store delivering a named secret shows the properties telling where the
	 * secret is, but not the id of the store.
	 */
	public void testResolvedByWithoutId() throws Exception {
		EnvironmentSecretStore.Config store = TypedConfiguration.newConfigItem(EnvironmentSecretStore.Config.class);
		store.setId("env");
		store.setPrefix("pfx_");
		global().setStore(store);
		restartService();

		Config config = read("<config><api-key name='" + SECRET + "'/></config>");
		assertEquals(
			I18NConstants.SECRET_DESCRIPTION__KIND_DETAIL.fill(
				SecretReferences.kindLabel(EnvironmentSecretStore.class), ResKey.text("prefix=pfx_")),
			SecretReferences.of(null, config).get(0).getResolvedBy());
	}

	/**
	 * The phase of a secret is declared by its property or a property around it, the innermost
	 * declaration wins; the store is asked with this phase.
	 */
	public void testPhase() throws Exception {
		global().setStore(TypedConfiguration.newConfigItem(RecordingSecretStore.Config.class));
		restartService();

		PhaseConfig config = read("<phases secret-name='by-name' plain-text='no-secret'>"
			+ "<runtime name='runtime'/>"
			+ "<startup name='startup'/>"
			+ "<nested><inherited name='inherited'/><own name='own'/></nested>"
			+ "<nested-list><nested><inherited name='list-inherited'/></nested></nested-list>"
			+ "<after name='after'/>"
			+ "</phases>");

		RecordingSecretStore.takeRequests();
		Map<String, SecretReference> byPath = byPath(SecretReferences.of(null, config));

		Map<String, SecretPhase> phases = new HashMap<>();
		byPath.forEach((path, reference) -> phases.put(path, reference.getPhase()));
		assertEquals(Map.of(
			"runtime", SecretPhase.RUNTIME,
			"startup", SecretPhase.STARTUP,
			"nested" + SEP + "inherited", SecretPhase.STARTUP,
			"nested" + SEP + "own", SecretPhase.RUNTIME,
			"nested-list[0]" + SEP + "inherited", SecretPhase.STARTUP,
			"after", SecretPhase.RUNTIME,
			"secret-name", SecretPhase.STARTUP), phases);

		Set<RecordingSecretStore.Request> expected = new HashSet<>();
		for (SecretReference reference : byPath.values()) {
			expected.add(new RecordingSecretStore.Request(reference.getSecretName(), reference.getPhase()));
		}
		assertEquals(expected, new HashSet<>(RecordingSecretStore.takeRequests()));
	}

	/**
	 * An overriding property inherits the phase.
	 */
	public void testPhaseInherited() throws Exception {
		OverridingPhaseConfig config = read("<overriding-phases secret-name='" + UNDEFINED + "'>"
			+ "<startup name='" + UNDEFINED + "'/></overriding-phases>");

		Map<String, SecretReference> byPath = byPath(SecretReferences.of(null, config));
		assertEquals(Set.of("startup", "secret-name"), byPath.keySet());
		for (SecretReference reference : byPath.values()) {
			assertEquals(SecretPhase.STARTUP, reference.getPhase());
		}
	}

	/**
	 * An annotated text property is listed like a secret given by its name; an empty name is not.
	 */
	public void testSecretNameProperty() throws Exception {
		PhaseConfig config = read("<phases secret-name='" + SECRET + "'/>");

		SecretReference missing = SecretReferences.of(null, config).get(0);
		assertEquals("secret-name", missing.getPath());
		assertEquals(NamedSecretSource.class, missing.getKind());
		assertEquals(SECRET, missing.getSecretName());
		assertEquals(ResKey.text(SECRET), missing.getReference());
		assertEquals(SecretReferences.kindLabel(EnvironmentSecretStore.class), missing.getResolvedBy());
		assertEquals(Status.MISSING, missing.getStatus());
		assertEquals(I18NConstants.ERROR_SECRET_VARIABLE_UNDEFINED__NAME.fill(SECRET), missing.getMessage());

		System.setProperty(SECRET, ENV_VALUE);
		List<SecretReference> references = SecretReferences.of(null, config);
		assertEquals(1, references.size());
		assertEquals(Status.AVAILABLE, references.get(0).getStatus());
		assertNull(references.get(0).getMessage());
		assertNoSecret(references);

		assertEquals(List.of(), SecretReferences.of(null, read("<phases secret-name=''/>")));
		assertEquals(List.of(), SecretReferences.of(null, read("<phases/>")));
	}

	/**
	 * The absent secret of a driver option marked as optional is {@link Status#OPTIONAL}, that of
	 * the same option without the mark is {@link Status#MISSING}; a secret that is set is
	 * {@link Status#AVAILABLE}, one that cannot be read is an {@link Status#ERROR} in both cases.
	 */
	public void testOptionalDriverOption() throws Exception {
		System.setProperty(SECRET, ENV_VALUE);
		Path empty = _dir.resolve("empty");
		write(empty, " \n");
		String unreadable = "<value class='" + FileSecretSource.class.getName() + "' path='" + empty + "'/>";

		DataSourceConfig config = read("<data-source><options>"
			+ driverOption("absent-optional", true, "<value name='" + UNDEFINED + "'/>")
			+ driverOption("absent", false, "<value name='" + UNDEFINED + "'/>")
			+ driverOption("set-optional", true, "<value name='" + SECRET + "'/>")
			+ driverOption("unreadable-optional", true, unreadable)
			+ driverOption("unreadable", false, unreadable)
			+ "</options></data-source>");

		Map<String, SecretReference> byPath = byPath(SecretReferences.of(null, config));
		Map<String, Status> statuses = new HashMap<>();
		byPath.forEach((path, reference) -> statuses.put(path, reference.getStatus()));
		assertEquals(Map.of(
			"options[absent-optional]" + SEP + "value", Status.OPTIONAL,
			"options[absent]" + SEP + "value", Status.MISSING,
			"options[set-optional]" + SEP + "value", Status.AVAILABLE,
			"options[unreadable-optional]" + SEP + "value", Status.ERROR,
			"options[unreadable]" + SEP + "value", Status.ERROR), statuses);

		SecretReference optional = byPath.get("options[absent-optional]" + SEP + "value");
		assertEquals(UNDEFINED, optional.getSecretName());
		assertEquals(I18NConstants.ERROR_SECRET_VARIABLE_UNDEFINED__NAME.fill(UNDEFINED), optional.getMessage());
	}

	private static String driverOption(String name, boolean optional, String value) {
		return "<encrypted-option name='" + name + "'"
			+ (optional ? " " + OptionalSecretConfig.OPTIONAL + "='true'" : "") + ">" + value + "</encrypted-option>";
	}

	/**
	 * The mark applies to all secrets below the marked configuration, but not to those beside it.
	 */
	public void testOptionalScope() throws Exception {
		String secrets = "<secret name='" + UNDEFINED + "'/><nested><password name='" + UNDEFINED + "'/></nested>";
		OptionalConfig config = read("<optional secret-name='" + UNDEFINED + "'>"
			+ "<consumers>"
			+ "<consumer optional='true' secret-name='" + UNDEFINED + "'>" + secrets + "</consumer>"
			+ "<consumer secret-name='" + UNDEFINED + "'>" + secrets + "</consumer>"
			+ "</consumers></optional>");

		Map<String, Status> statuses = new HashMap<>();
		SecretReferences.of(null, config)
			.forEach(reference -> statuses.put(reference.getPath(), reference.getStatus()));
		assertEquals(Map.of(
			"secret-name", Status.MISSING,
			"consumers[0]" + SEP + "secret-name", Status.OPTIONAL,
			"consumers[0]" + SEP + "secret", Status.OPTIONAL,
			"consumers[0]" + SEP + "nested" + SEP + "password", Status.OPTIONAL,
			"consumers[1]" + SEP + "secret-name", Status.MISSING,
			"consumers[1]" + SEP + "secret", Status.MISSING,
			"consumers[1]" + SEP + "nested" + SEP + "password", Status.MISSING), statuses);

		OptionalConfig optional = read("<optional optional='true' secret-name='" + UNDEFINED + "'/>");
		assertEquals(Status.OPTIONAL, SecretReferences.of(null, optional).get(0).getStatus());
	}

	/**
	 * An entry of a list with keys that has no key is named by its index.
	 */
	public void testAnonymousEntry() throws Exception {
		Config config = read("<config><anonymous>"
			+ "<entry id='first'><secret name='" + UNDEFINED + "'/></entry>"
			+ "<entry><secret name='" + UNDEFINED + "'/></entry>"
			+ "</anonymous></config>");

		assertEquals(Set.of("anonymous[first]" + SEP + "secret", "anonymous[1]" + SEP + "secret"),
			byPath(SecretReferences.of(null, config)).keySet());
	}

	public void testStoreNotStarted() throws Exception {
		Config config = read("<config><api-key name='" + SECRET + "'/></config>");
		List<SecretReference> whileStopped = new ArrayList<>();
		ModuleUtil.INSTANCE.restart(SecretStoreService.Module.INSTANCE,
			() -> whileStopped.addAll(SecretReferences.of(null, config)));

		assertEquals(1, whileStopped.size());
		SecretReference reference = whileStopped.get(0);
		assertEquals(Status.ERROR, reference.getStatus());
		assertEquals(I18NConstants.ERROR_SECRET_STORE_NOT_STARTED__NAME.fill(SECRET), reference.getMessage());
		assertNull(reference.getResolvedBy());
		assertEquals(SECRET, reference.getSecretName());
	}

	private static Map<String, SecretReference> byPath(List<SecretReference> references) {
		Map<String, SecretReference> result = new LinkedHashMap<>();
		for (SecretReference reference : references) {
			result.put(reference.getPath(), reference);
		}
		return result;
	}

	private static void assertNoSecret(List<SecretReference> references) {
		for (SecretReference reference : references) {
			for (Object part : new Object[] { reference, reference.getPath(), reference.getReference(),
				reference.getResolvedBy(), reference.getMessage() }) {
				String text = String.valueOf(part);
				for (String secret : SECRET_VALUES) {
					assertFalse("Secret in " + text, text.contains(secret));
				}
			}
		}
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

	private static void write(Path file, String content) throws IOException {
		Files.write(file, content.getBytes(StandardCharsets.UTF_8));
	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		Map<String, ConfigurationDescriptor> result = new HashMap<>();
		result.put(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(Config.class));
		result.put("phases", TypedConfiguration.getConfigurationDescriptor(PhaseConfig.class));
		result.put("overriding-phases", TypedConfiguration.getConfigurationDescriptor(OverridingPhaseConfig.class));
		result.put("optional", TypedConfiguration.getConfigurationDescriptor(OptionalConfig.class));
		result.put("data-source", TypedConfiguration.getConfigurationDescriptor(DataSourceConfig.class));
		return result;
	}

	public static Test suite() {
		return suite(TestSecretReferences.class, SecretStoreService.Module.INSTANCE);
	}

}
