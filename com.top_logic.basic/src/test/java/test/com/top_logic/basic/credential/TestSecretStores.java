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
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.basic.TestConfigurationEncryption;
import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.ConfigurationEncryption;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.AbstractSecretStore;
import com.top_logic.basic.credential.ChainSecretStore;
import com.top_logic.basic.credential.DirectorySecretStore;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.EnvironmentSecretStore;
import com.top_logic.basic.credential.I18NConstants;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.credential.WritableSecretStore;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.basic.reflect.TypeIndex;

/**
 * Test case for {@link NamedSecretSource}, the {@link SecretStore}s and their configuration in
 * the {@link SecretStoreService}.
 */
@SuppressWarnings("javadoc")
public class TestSecretStores extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "config";

	private static final String STORES_TAG = "secret-stores";

	/** The implementation class of a {@link #STORES_TAG} configuration. */
	private static final String SERVICE_CLASS = " class='" + SecretStoreService.class.getName() + "'";

	private static final String SECRET = "test_secret_stores_secret";

	private static final String OTHER = "test_secret_stores_other";

	private static final String UNDEFINED = "test_secret_stores_undefined";

	private static final String PREFIX = "pfx_";

	/** The configuration of the engine holding the {@link SecretStoreService}. */
	private static final String ENGINE_CONFIG = "/WEB-INF/conf/tl_basic.config.xml";

	public interface Config extends ConfigurationItem {

		String API_KEY = "api-key";

		@Name(API_KEY)
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getApiKey();

	}

	private Path _dir;

	private PolymorphicConfiguration<? extends SecretStore> _savedStore;

	private Map<String, SecretStoreService.SecretOverride> _savedOverrides;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		assertTrue("Application configuration not available.", ApplicationConfig.Module.INSTANCE.isActive());
		_dir = Files.createTempDirectory("TestSecretStores");
		SecretStoreService.Config global = global();
		_savedStore = global.getStore();
		_savedOverrides = new LinkedHashMap<>(global.getOverrides());

		// The test configuration delivers the passwords of the test databases through a chain
		// with defaults; the tests start from the plain environment store.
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
		for (String name : new String[] { SECRET, OTHER, PREFIX + SECRET, PREFIX + OTHER }) {
			System.clearProperty(name);
		}
		try (Stream<Path> files = Files.walk(_dir)) {
			files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
		}
		super.tearDown();
	}

	public void testShortFormIsNamed() throws Exception {
		Config config = read("<config><api-key name='" + SECRET + "'/></config>");
		assertTrue(config.getApiKey() instanceof NamedSecretSource.Config);
		assertEquals(SECRET, ((NamedSecretSource.Config) config.getApiKey()).getName());

		String xml = toXML(config);
		assertFalse("Short form written with class: " + xml, xml.contains("class="));
		assertTrue("Not written as element: " + xml, xml.contains("<" + Config.API_KEY + " name=\"" + SECRET + "\""));

		Config copy = (Config) fromXML(xml);
		assertEquals(config, copy);
		assertTrue(copy.getApiKey() instanceof NamedSecretSource.Config);
	}

	public void testExplicitEnvironmentWrittenWithClass() throws Exception {
		Config config = read("<config><api-key class='" + EnvironmentSecretSource.class.getName()
			+ "' name='" + SECRET + "'/></config>");

		String xml = toXML(config);
		assertTrue("Environment source written without class: " + xml,
			xml.contains("class=\"" + EnvironmentSecretSource.class.getName() + "\""));

		Config copy = (Config) fromXML(xml);
		assertTrue(copy.getApiKey() instanceof EnvironmentSecretSource.Config);
		assertEquals(config, copy);
	}

	public void testDefaultStoreIsEnvironment() throws Exception {
		assertTrue(global().getStore() instanceof EnvironmentSecretStore.Config);

		SecretSource source = named(SECRET);
		System.setProperty(SECRET, "first");
		assertEquals("first", source.getSecret());

		System.setProperty(SECRET, "second");
		assertEquals("Variable must be read on each use.", "second", source.getSecret());
	}

	public void testDefaultStoreUndefined() throws Exception {
		assertFailure(I18NConstants.ERROR_SECRET_VARIABLE_UNDEFINED__NAME.fill(UNDEFINED), named(UNDEFINED));
	}

	public void testMatches() throws Exception {
		System.setProperty(SECRET, "s3cr3t");
		SecretSource source = named(SECRET);
		assertTrue(source.matches("s3cr3t"));
		assertFalse(source.matches("other"));
		assertFalse(source.matches(null));
	}

	/** A variable value in the authenticated encrypted format is decrypted. */
	public void testDefaultStoreEncrypted() throws Exception {
		System.setProperty(SECRET, ConfigurationEncryption.encrypt("s3cr3t"));
		SecretSource source = named(SECRET);
		assertEquals("s3cr3t", source.getSecret());
		assertEquals("s3cr3t", source.lookup());
		assertTrue(source.matches("s3cr3t"));
	}

	/**
	 * A variable value in the authenticated encrypted format that cannot be decrypted is an error
	 * naming the variable, but not the value.
	 */
	public void testDefaultStoreEncryptedInvalid() throws Exception {
		String encrypted = ConfigurationEncryption.encrypt("s3cr3t");
		String modified = encrypted.substring(0, encrypted.length() - 2)
			+ (encrypted.charAt(encrypted.length() - 2) == 'A' ? 'B' : 'A') + encrypted.charAt(encrypted.length() - 1);
		System.setProperty(SECRET, modified);
		SecretSource source = named(SECRET);

		I18NRuntimeException ex = failure(source);
		assertEquals(I18NConstants.ERROR_SECRET_VARIABLE_NOT_DECRYPTABLE__NAME.fill(SECRET), ex.getErrorKey());
		assertNoSecret(ex, modified);
		assertNoSecret(ex, "s3cr3t");

		ex = failure(() -> source.lookup());
		assertEquals(I18NConstants.ERROR_SECRET_VARIABLE_NOT_DECRYPTABLE__NAME.fill(SECRET), ex.getErrorKey());
	}

	/**
	 * A variable value in the unauthenticated encrypted format without prefix cannot be told apart
	 * from a plain value and is read unchanged.
	 */
	public void testDefaultStoreUnauthenticatedIsPlain() throws Exception {
		System.setProperty(SECRET, TestConfigurationEncryption.UNAUTHENTICATED_VALUE);
		assertEquals(TestConfigurationEncryption.UNAUTHENTICATED_VALUE, named(SECRET).getSecret());
	}

	public void testDirectoryStore() throws Exception {
		install("<store class='" + DirectorySecretStore.class.getName() + "' directory='" + _dir + "'/>");
		Path file = _dir.resolve(SECRET);
		write(file, "s3cr3t\n");
		SecretSource source = named(SECRET);

		assertEquals("Surrounding white space must be removed.", "s3cr3t", source.getSecret());

		write(file, "  rotated-secret \r\n");
		assertEquals("Changed file must be read again.", "rotated-secret", source.getSecret());
	}

	public void testDirectoryStoreInHome() throws Exception {
		String home = System.getProperty("user.home");
		System.setProperty("user.home", _dir.toString());
		try {
			Path secrets = Files.createDirectories(_dir.resolve(".app/secrets"));
			write(secrets.resolve(SECRET), "s3cr3t");
			install("<store class='" + DirectorySecretStore.class.getName() + "' directory='~/.app/secrets'/>");

			assertEquals("s3cr3t", named(SECRET).getSecret());
		} finally {
			System.setProperty("user.home", home);
		}
	}

	public void testDirectoryStoreMissing() throws Exception {
		install("<store class='" + DirectorySecretStore.class.getName() + "' directory='" + _dir + "'/>");

		assertFailure(I18NConstants.ERROR_SECRET_FILE_UNREADABLE__PATH.fill(_dir.resolve(UNDEFINED).toString()),
			named(UNDEFINED));
	}

	public void testDirectoryStoreEmpty() throws Exception {
		install("<store class='" + DirectorySecretStore.class.getName() + "' directory='" + _dir + "'/>");
		write(_dir.resolve(SECRET), " \n");

		assertFailure(I18NConstants.ERROR_SECRET_FILE_EMPTY__PATH.fill(_dir.resolve(SECRET).toString()),
			named(SECRET));
	}

	public void testDirectoryStoreRejectsPath() throws Exception {
		Path sub = Files.createDirectory(_dir.resolve("sub"));
		write(_dir.resolve(SECRET), "outside");
		install("<store class='" + DirectorySecretStore.class.getName() + "' directory='" + sub + "'/>");

		String name = "../" + SECRET;
		assertFailure(I18NConstants.ERROR_SECRET_NAME_INVALID__NAME.fill(name), named(name));
	}

	public void testChain() throws Exception {
		System.setProperty(OTHER, "from-env");
		install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<" + MemorySecretStore.Config.TAG_NAME + "><secrets>"
			+ "<secret name='" + SECRET + "' value='from-literal'/>"
			+ "<secret name='" + OTHER + "' value='shadowing'/>"
			+ "</secrets></" + MemorySecretStore.Config.TAG_NAME + ">"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME + "/>"
			+ "</stores></store>");

		assertEquals("from-literal", named(SECRET).getSecret());
		assertEquals("First store wins.", "shadowing", named(OTHER).getSecret());
	}

	public void testChainFallthrough() throws Exception {
		System.setProperty(OTHER, "from-env");
		install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/>"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME + "/>"
			+ "</stores></store>");
		write(_dir.resolve(SECRET), "from-file");

		assertEquals("from-file", named(SECRET).getSecret());
		assertEquals("Missing file falls through to next store.", "from-env", named(OTHER).getSecret());
	}

	public void testChainAllMissing() throws Exception {
		install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/>"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME + "/>"
			+ "</stores></store>");

		assertFailure(I18NConstants.ERROR_SECRET_UNDEFINED__NAME.fill(UNDEFINED), named(UNDEFINED));
	}

	public void testChainBrokenDoesNotFallThrough() throws Exception {
		System.setProperty(SECRET, "from-env");
		install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/>"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME + "/>"
			+ "</stores></store>");
		write(_dir.resolve(SECRET), "\n");

		assertFailure(I18NConstants.ERROR_SECRET_FILE_EMPTY__PATH.fill(_dir.resolve(SECRET).toString()),
			named(SECRET));
	}

	public void testPrefix() throws Exception {
		System.setProperty(SECRET, "unprefixed");
		System.setProperty(PREFIX + SECRET, "prefixed");
		install("<store class='" + EnvironmentSecretStore.class.getName() + "' prefix='" + PREFIX + "'/>");

		assertEquals("prefixed", named(SECRET).getSecret());
		assertFailure(I18NConstants.ERROR_SECRET_VARIABLE_UNDEFINED__NAME.fill(PREFIX + UNDEFINED), named(UNDEFINED));
	}

	public void testChainPrefix() throws Exception {
		write(_dir.resolve(PREFIX + SECRET), "prefixed-file");
		install("<store class='" + ChainSecretStore.class.getName() + "' prefix='" + PREFIX + "'><stores>"
			+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/>"
			+ "</stores></store>");

		assertEquals("prefixed-file", named(SECRET).getSecret());
		assertFailure(I18NConstants.ERROR_SECRET_UNDEFINED__NAME.fill(PREFIX + UNDEFINED), named(UNDEFINED));
	}

	public void testOverride() throws Exception {
		System.setProperty(SECRET, "from-env");
		System.setProperty(OTHER, "other-from-env");
		Path file = _dir.resolve("override");
		write(file, "from-override");
		install("<overrides><override name='" + SECRET + "'><source class='"
			+ "com.top_logic.basic.credential.FileSecretSource' path='" + file + "'/></override></overrides>");

		assertEquals("from-override", named(SECRET).getSecret());
		assertEquals("other-from-env", named(OTHER).getSecret());

		install("<overrides><override name='" + SECRET + "'>"
			+ FixedSecretSource.element("source", "changed-override") + "</override></overrides>");
		assertEquals("Changed override must be used.", "changed-override", named(SECRET).getSecret());

		install("");
		assertEquals("Removed override must no longer be used.", "from-env", named(SECRET).getSecret());
	}

	public void testOverrideAlias() throws Exception {
		System.setProperty(OTHER, "aliased");
		install("<overrides><override name='" + SECRET + "'><source name='" + OTHER + "'/></override></overrides>");

		assertEquals("aliased", named(SECRET).getSecret());
	}

	public void testOverrideCycle() throws Exception {
		install("<overrides>"
			+ "<override name='" + SECRET + "'><source name='" + OTHER + "'/></override>"
			+ "<override name='" + OTHER + "'><source name='" + SECRET + "'/></override>"
			+ "</overrides>");

		assertFailure(I18NConstants.ERROR_SECRET_OVERRIDE_CYCLE__NAME.fill(SECRET), named(SECRET));
	}

	public void testErrorsNeverContainSecret() throws Exception {
		install("<store class='" + MemorySecretStore.class.getName() + "' prefix='" + PREFIX + "'><secrets>"
			+ "<secret name='" + PREFIX + SECRET + "' value='TopSecretValue'/>"
			+ "<secret name='" + PREFIX + OTHER + "' value=''/>"
			+ "</secrets></store>");

		assertNoSecret(failure(named(UNDEFINED)), "TopSecretValue");
		assertNoSecret(failure(named(OTHER)), "TopSecretValue");

		Throwable parseFailure = null;
		try {
			read("<" + STORES_TAG + SERVICE_CLASS + "><overrides>"
				+ "<override name='" + SECRET + "' source='PlainTextPassword12345'/>"
				+ "</overrides></" + STORES_TAG + ">");
		} catch (Throwable ex) {
			parseFailure = ex;
		}
		assertNotNull("Plain text value accepted.", parseFailure);
		assertNoSecret(parseFailure, "PlainTextPassword12345");
	}

	/**
	 * The configuration of the {@link SecretStoreService} in an installation-specific fragment
	 * (loaded last, like a <code>tl_config</code> or <code>autoconf</code> fragment) is merged with
	 * the engine configuration by the reader of the application configuration: its store replaces
	 * the store of the engine, its overrides are added to the overrides of the configuration before
	 * it.
	 */
	public void testOverlayFragment() throws ConfigurationException, IOException {
		List<BinaryContent> engine = XMLProperties.Module.INSTANCE.config().getTypedConfigs();
		assertTrue("No engine configuration loaded.", !engine.isEmpty());

		SecretStoreService.Config engineOnly =
			serviceConfig(Collections.singletonList(FileManager.getInstance().getData(ENGINE_CONFIG)));
		assertStores(engineOnly, EnvironmentSecretStore.Config.class, DirectorySecretStore.Config.class);

		BinaryContent base = fragment("base.config.xml",
			"<store class='" + EnvironmentSecretStore.class.getName() + "'/>"
				+ "<overrides><override name='base_secret'>" + FixedSecretSource.element("source", "from-base")
				+ "</override></overrides>");
		BinaryContent overlay = fragment("overlay.config.xml",
			"<store class='" + DirectorySecretStore.class.getName() + "' directory='" + _dir + "'/>"
				+ "<overrides><override name='overlay_secret'>" + FixedSecretSource.element("source", "from-overlay")
				+ "</override></overrides>");
		List<BinaryContent> sources = new ArrayList<>(engine);
		sources.add(base);
		sources.add(overlay);

		SecretStoreService.Config merged = serviceConfig(sources);

		assertTrue("Store of the overlay replaces the store before it: " + merged.getStore(),
			merged.getStore() instanceof DirectorySecretStore.Config);
		assertEquals(_dir.toString(), ((DirectorySecretStore.Config) merged.getStore()).getDirectory());
		assertEquals("Overrides are added.", Set.of("base_secret", "overlay_secret"), merged.getOverrides().keySet());

		installStore(merged);
		write(_dir.resolve(SECRET), "from-directory");
		assertEquals("from-directory", named(SECRET).getSecret());
		assertEquals("from-base", named("base_secret").getSecret());
		assertEquals("from-overlay", named("overlay_secret").getSecret());
	}

	/**
	 * A {@link ChainSecretStore} of an installation is appended to the chain of the engine, with
	 * <code>config:override</code> it replaces that chain.
	 */
	public void testOverlayChain() throws ConfigurationException, IOException {
		BinaryContent engine = FileManager.getInstance().getData(ENGINE_CONFIG);
		String stores = "<stores><" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/><"
			+ EnvironmentSecretStore.Config.TAG_NAME + "/></stores></store>";
		String store = "<store class='" + ChainSecretStore.class.getName() + "'";

		assertStores(serviceConfig(Arrays.asList(engine, fragment("append.config.xml", store + ">" + stores))),
			EnvironmentSecretStore.Config.class, DirectorySecretStore.Config.class,
			DirectorySecretStore.Config.class, EnvironmentSecretStore.Config.class);
		assertStores(
			serviceConfig(
				Arrays.asList(engine, fragment("replace.config.xml", store + " config:override='true'>" + stores))),
			DirectorySecretStore.Config.class, EnvironmentSecretStore.Config.class);
	}

	/**
	 * The stores of the engine have ids, by which an overlay places a store relative to one of them
	 * or changes one of them without <code>config:override</code>.
	 */
	public void testOverlayChainById() throws ConfigurationException, IOException {
		SecretStoreService.Config positioned = overlayChain("<" + MemorySecretStore.Config.TAG_NAME
			+ " id='memory' config:position='before' config:reference='directory'/>");
		assertStores(positioned, EnvironmentSecretStore.Config.class, MemorySecretStore.Config.class,
			DirectorySecretStore.Config.class);
		assertEquals(List.of("env", "memory", "directory"), ids(positioned));

		SecretStoreService.Config updated = overlayChain("<" + DirectorySecretStore.Config.TAG_NAME
			+ " id='directory' directory='" + _dir + "'/>");
		assertEquals(List.of("env", "directory"), ids(updated));
		assertEquals(_dir.toString(), ((DirectorySecretStore.Config) stores(updated).get(1)).getDirectory());

		SecretStoreService.Config anonymous = overlayChain("<" + MemorySecretStore.Config.TAG_NAME + "/>"
			+ "<" + MemorySecretStore.Config.TAG_NAME + "/>"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME
			+ " config:position='before' config:reference='directory'/>");
		assertStores(anonymous, EnvironmentSecretStore.Config.class, EnvironmentSecretStore.Config.class,
			DirectorySecretStore.Config.class, MemorySecretStore.Config.class, MemorySecretStore.Config.class);
		assertEquals(Arrays.asList("env", null, "directory", null, null), ids(anonymous));
	}

	/**
	 * Every store implementation is an option for the stores of a chain: it extends the type of the
	 * list entries.
	 */
	public void testChainAcceptsAllStores() {
		PropertyDescriptor stores = TypedConfiguration.getConfigurationDescriptor(ChainSecretStore.Config.class)
			.getProperty(ChainSecretStore.Config.STORES);
		assertEquals(AbstractSecretStore.class, stores.getInstanceType());
		assertEquals(AbstractSecretStore.Config.ID, stores.getKeyProperty().getPropertyName());
		for (Class<?> store : TypeIndex.getInstance().getSpecializations(SecretStore.class, true, false, false)) {
			if (store.isAnonymousClass() || store.isMemberClass()) {
				// A view of a store.
				continue;
			}
			assertTrue("Not accepted in a chain: " + store, AbstractSecretStore.class.isAssignableFrom(store));
		}
	}

	/** The configuration of the engine, with the given stores in an overlay. */
	private SecretStoreService.Config overlayChain(String stores) throws ConfigurationException {
		return serviceConfig(Arrays.asList(FileManager.getInstance().getData(ENGINE_CONFIG),
			fragment("overlay.config.xml", "<store class='" + ChainSecretStore.class.getName() + "'><stores>"
				+ stores + "</stores></store>")));
	}

	private static List<String> ids(SecretStoreService.Config config) {
		return stores(config).stream().map(AbstractSecretStore.Config::getId).collect(Collectors.toList());
	}

	private static List<AbstractSecretStore.Config<?>> stores(SecretStoreService.Config config) {
		return ((ChainSecretStore.Config) config.getStore()).getStores();
	}

	private static void assertStores(SecretStoreService.Config config, Class<?>... expected) {
		List<AbstractSecretStore.Config<?>> stores = stores(config);
		assertEquals(expected.length, stores.size());
		for (int n = 0; n < expected.length; n++) {
			assertTrue("Store " + n + ": " + stores.get(n), expected[n].isInstance(stores.get(n)));
		}
	}

	/**
	 * The development secrets of an application: a {@link ChainSecretStore} asking the environment
	 * first and a {@link DirectorySecretStore} with one file per secret after it. A variable takes
	 * precedence over the file, in plain form or with the prefix <code>unencrypted:</code>.
	 */
	public void testDevelopmentSecretsDirectory() throws Exception {
		install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME + "/>"
			+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/>"
			+ "</stores></store>");
		write(_dir.resolve(SECRET), "from-file\n");

		assertEquals("from-file", named(SECRET).getSecret());

		System.setProperty(SECRET, "from-env");
		assertEquals("from-env", named(SECRET).getSecret());

		System.setProperty(SECRET, "unencrypted:prefixed-env");
		assertEquals("prefixed-env", named(SECRET).getSecret());

		assertFailure(I18NConstants.ERROR_SECRET_UNDEFINED__NAME.fill(OTHER), named(OTHER));
	}

	/**
	 * A variable read by the environment store holds the plain secret or, as accepted form, the
	 * secret with the prefix <code>unencrypted:</code>; the prefix alone counts as undefined.
	 */
	public void testEnvironmentStorePrefix() throws Exception {
		System.setProperty(SECRET, "plain-value");
		assertEquals("plain-value", named(SECRET).getSecret());

		System.setProperty(SECRET, "unencrypted:prefixed-value");
		assertEquals("prefixed-value", named(SECRET).getSecret());
		assertEquals("prefixed-value", named(SECRET).lookup());

		System.setProperty(SECRET, "unencrypted:");
		assertNull(named(SECRET).lookup());
		I18NRuntimeException ex = failure(named(SECRET));
		assertEquals(I18NConstants.ERROR_SECRET_VARIABLE_UNDEFINED__NAME.fill(SECRET), ex.getErrorKey());
		assertNoSecret(ex, "unencrypted:");
	}

	/**
	 * A named secret cannot be read while the {@link SecretStoreService} is not started.
	 */
	public void testServiceNotStarted() throws Exception {
		System.setProperty(SECRET, "from-env");
		SecretSource source = named(SECRET);
		assertEquals("from-env", source.getSecret());

		ModuleUtil.INSTANCE.shutDown(SecretStoreService.Module.INSTANCE);
		try {
			assertFailure(I18NConstants.ERROR_SECRET_STORE_NOT_STARTED__NAME.fill(SECRET), source);
		} finally {
			ModuleUtil.INSTANCE.startUp(SecretStoreService.Module.INSTANCE);
		}
		assertEquals("from-env", source.getSecret());
	}

	/**
	 * A secret written to a writable {@link DirectorySecretStore} is read back under its name,
	 * replaced by a second write and gone after removing it.
	 */
	public void testDirectoryStoreWrite() throws Exception {
		install(directoryStore(_dir));
		SecretStoreService service = service();
		assertNotNull("Writable directory has no writable store.", service.getWritableStore());
		assertNull(service.getWritableStore().storeProblem(SECRET, SecretPhase.RUNTIME));
		assertNull(service.storeProblem(SECRET, SecretPhase.RUNTIME));
		assertTrue(service.canStore(SECRET, SecretPhase.RUNTIME));

		service.store(SECRET, "written", SecretPhase.RUNTIME);
		assertEquals("written", named(SECRET).getSecret());

		service.store(SECRET, "replaced", SecretPhase.RUNTIME);
		assertEquals("Replaced file must be read again.", "replaced", named(SECRET).getSecret());
		service.store(SECRET, "again", SecretPhase.RUNTIME);
		assertEquals("again", named(SECRET).getSecret());
		assertEquals("Temporary files left behind.", List.of(SECRET), fileNames(_dir));

		assertTrue(service.remove(SECRET, SecretPhase.RUNTIME));
		assertNull(named(SECRET).lookup());
		assertFalse("Removed twice.", service.remove(SECRET, SecretPhase.RUNTIME));
	}

	public void testDirectoryStoreWriteRejectsEmpty() throws Exception {
		install(directoryStore(_dir));

		assertEquals(I18NConstants.ERROR_SECRET_EMPTY__NAME.fill(SECRET),
			storeFailure(SECRET, " \n").getErrorKey());
		assertEquals(I18NConstants.ERROR_SECRET_EMPTY__NAME.fill(SECRET),
			storeFailure(SECRET, null).getErrorKey());
		assertFalse(Files.exists(_dir.resolve(SECRET)));
	}

	public void testDirectoryStoreWriteInvalidName() throws Exception {
		Path sub = Files.createDirectory(_dir.resolve("sub"));
		install(directoryStore(sub));
		String name = "../" + SECRET;

		assertFalse(service().canStore(name, SecretPhase.RUNTIME));
		assertFalse(service().canStore("", SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_SECRET_NAME_INVALID__NAME.fill(name), service().storeProblem(name, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_SECRET_NAME_INVALID__NAME.fill(""), service().storeProblem("", SecretPhase.RUNTIME));
		String nested = "nested/" + SECRET;
		assertEquals(I18NConstants.ERROR_SECRET_NAME_INVALID__NAME.fill(nested), service().storeProblem(nested, SecretPhase.RUNTIME));
		I18NRuntimeException ex = storeFailure(name, "TopSecretValue");
		assertEquals(I18NConstants.ERROR_SECRET_NAME_INVALID__NAME.fill(name), ex.getErrorKey());
		assertNoSecret(ex, "TopSecretValue");
		assertFalse(Files.exists(_dir.resolve(SECRET)));
	}

	public void testDirectoryStoreWriteOwnerOnly() throws Exception {
		if (!_dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
			return;
		}
		install(directoryStore(_dir));

		service().store(SECRET, "written", SecretPhase.RUNTIME);
		assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
			Files.getPosixFilePermissions(_dir.resolve(SECRET)));
	}

	public void testDirectoryStoreReadOnlyDirectory() throws Exception {
		if (!makeReadOnly(_dir)) {
			return;
		}
		try {
			install(directoryStore(_dir));
			SecretStoreService service = service();

			assertNull("Read-only directory has a writable store.", service.getWritableStore());
			assertFalse(service.canStore(SECRET, SecretPhase.RUNTIME));
			assertEquals(I18NConstants.ERROR_NO_WRITABLE_SECRET_STORE__NAME.fill(SECRET),
				storeFailure(SECRET, "written").getErrorKey());

			makeWritable(_dir);
			assertNotNull("Writability is decided on each call.", service.getWritableStore());
			assertTrue(service.canStore(SECRET, SecretPhase.RUNTIME));
		} finally {
			makeWritable(_dir);
		}
	}

	/**
	 * A missing directory that can be created is writable. It is created with its missing parents
	 * by storing a secret only, not by starting the service, checking or reading.
	 */
	public void testDirectoryStoreMissingDirectory() throws Exception {
		Path parent = _dir.resolve("missing");
		Path directory = parent.resolve("nested/secrets");
		install(directoryStore(directory));
		SecretStoreService service = service();

		assertNotNull("Missing directory that can be created is not writable.", service.getWritableStore());
		assertNull(service.getWritableStore().storeProblem(SECRET, SecretPhase.RUNTIME));
		assertNull(service.storeProblem(SECRET, SecretPhase.RUNTIME));
		assertTrue(service.canStore(SECRET, SecretPhase.RUNTIME));
		assertFalse(service.canRemove(SECRET, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_SECRET_NAME_INVALID__NAME.fill("../" + SECRET),
			service.storeProblem("../" + SECRET, SecretPhase.RUNTIME));
		assertNull(service.lookup(SECRET, SecretPhase.RUNTIME));
		assertFalse(service.remove(SECRET, SecretPhase.RUNTIME));
		storeFailure(SECRET, " ");
		assertFalse("Directory created without storing a secret.", Files.exists(parent));

		service.store(SECRET, "written", SecretPhase.RUNTIME);
		assertEquals("written", named(SECRET).getSecret());
		assertEquals(List.of(SECRET), fileNames(directory));
		if (_dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
			for (Path created = directory; !created.equals(_dir); created = created.getParent()) {
				assertEquals("Permissions of " + created, "rwx------",
					PosixFilePermissions.toString(Files.getPosixFilePermissions(created)));
			}
		}
	}

	/** The permissions of an existing directory are not changed by creating directories in it. */
	public void testDirectoryStoreKeepsPermissions() throws Exception {
		if (!_dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
			return;
		}
		Path existing = Files.createDirectory(_dir.resolve("existing"));
		Set<PosixFilePermission> permissions = PosixFilePermissions.fromString("rwxr-x---");
		Files.setPosixFilePermissions(existing, permissions);
		install(directoryStore(existing.resolve("secrets")));
		service().store(SECRET, "written", SecretPhase.RUNTIME);
		assertEquals(permissions, Files.getPosixFilePermissions(existing));

		install(directoryStore(existing));
		service().store(SECRET, "written", SecretPhase.RUNTIME);
		assertEquals(permissions, Files.getPosixFilePermissions(existing));
	}

	public void testDirectoryStoreAncestorReadOnly() throws Exception {
		if (!makeReadOnly(_dir)) {
			return;
		}
		try {
			install(directoryStore(_dir.resolve("missing/secrets")));
			assertNotWritable();
		} finally {
			makeWritable(_dir);
		}
	}

	public void testDirectoryStoreAncestorIsFile() throws Exception {
		Path file = _dir.resolve("file");
		write(file, "no directory");

		install(directoryStore(file.resolve("missing/secrets")));
		assertNotWritable();
		install(directoryStore(file));
		assertNotWritable();
	}

	/** A symbolic link without target is neither a directory nor can one be created in its place. */
	public void testDirectoryStoreDanglingLink() throws Exception {
		Path link = _dir.resolve("link");
		try {
			Files.createSymbolicLink(link, _dir.resolve("no-target"));
		} catch (IOException | UnsupportedOperationException ex) {
			// No symbolic links on this platform.
			return;
		}

		install(directoryStore(link.resolve("secrets")));
		assertNotWritable();
		install(directoryStore(link));
		assertNotWritable();
	}

	/**
	 * A directory that cannot be created when storing a secret is reported with the path, but
	 * without the secret.
	 */
	public void testDirectoryStoreCreationFails() throws Exception {
		if (!_dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
			return;
		}
		// A file name exceeding the limit of the file system passes the check of the ancestors.
		Path directory = _dir.resolve("x".repeat(300));
		install(directoryStore(directory));

		I18NRuntimeException ex = storeFailure(SECRET, "TopSecretValue");
		assertEquals(
			I18NConstants.ERROR_SECRET_FILE_NOT_WRITABLE__PATH.fill(directory.resolve(SECRET).toString()),
			ex.getErrorKey());
		assertNoSecret(ex, "TopSecretValue");
	}

	private static void assertNotWritable() {
		assertNull(service().getWritableStore());
		assertFalse(service().canStore(SECRET, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_NO_WRITABLE_SECRET_STORE__NAME.fill(SECRET),
			storeFailure(SECRET, "written").getErrorKey());
	}

	/**
	 * The order of the stores decides where a {@link ChainSecretStore} writes a secret, also if the
	 * directory of the first store is missing and the second store exists.
	 */
	public void testChainWritesToFirstWritableStore() throws Exception {
		Path missing = _dir.resolve("missing");
		Path existing = Files.createDirectory(_dir.resolve("existing"));
		String missingStore = "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + missing + "'/>";
		String existingStore = "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + existing + "'/>";
		String chain = "<store class='" + ChainSecretStore.class.getName() + "'><stores>";

		install(chain + existingStore + missingStore + "</stores></store>");
		service().store(OTHER, "written", SecretPhase.RUNTIME);
		assertEquals(List.of(OTHER), fileNames(existing));
		assertFalse(Files.exists(missing));

		install(chain + missingStore + existingStore + "</stores></store>");
		service().store(SECRET, "written", SecretPhase.RUNTIME);
		assertEquals(List.of(SECRET), fileNames(missing));
		assertEquals(List.of(OTHER), fileNames(existing));
		assertEquals("written", named(SECRET).getSecret());
	}

	public void testDirectoryStoreReadOnlyFile() throws Exception {
		Path file = _dir.resolve(SECRET);
		write(file, "read-only");
		if (!makeReadOnly(file)) {
			return;
		}
		install(directoryStore(_dir));
		SecretStoreService service = service();

		assertNotNull(service.getWritableStore());
		assertFalse("Read-only file can be stored.", service.canStore(SECRET, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_SECRET_FILE_NOT_WRITABLE__PATH.fill(file.toString()),
			service.storeProblem(SECRET, SecretPhase.RUNTIME));
		assertTrue(service.canStore(OTHER, SecretPhase.RUNTIME));
		assertNull(service.storeProblem(OTHER, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_SECRET_FILE_NOT_WRITABLE__PATH.fill(file.toString()),
			storeFailure(SECRET, "written").getErrorKey());
		assertEquals(I18NConstants.ERROR_SECRET_FILE_NOT_WRITABLE__PATH.fill(file.toString()),
			failure(() -> service.getWritableStore().store(SECRET, "written")).getErrorKey());
		assertEquals("read-only", named(SECRET).getSecret());
	}

	public void testDirectoryStoreWritePrefix() throws Exception {
		install("<store class='" + DirectorySecretStore.class.getName() + "' directory='" + _dir
			+ "' prefix='" + PREFIX + "'/>");

		service().store(SECRET, "prefixed", SecretPhase.RUNTIME);
		assertEquals("prefixed", new String(Files.readAllBytes(_dir.resolve(PREFIX + SECRET)), StandardCharsets.UTF_8));
		assertEquals("prefixed", named(SECRET).getSecret());
	}

	/**
	 * A {@link ChainSecretStore} cannot store a name a store in front of its writable store holds:
	 * the written secret would not be delivered.
	 */
	public void testChainWriteShadowed() throws Exception {
		System.setProperty(SECRET, "from-env");
		install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME + "/>"
			+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/>"
			+ "</stores></store>");
		SecretStoreService service = service();

		assertFalse("Name of a preceding store can be stored.", service.canStore(SECRET, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_SECRET_HELD_BY_PRECEDING_STORE__NAME.fill(SECRET),
			service.storeProblem(SECRET, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_SECRET_HELD_BY_PRECEDING_STORE__NAME.fill(SECRET),
			storeFailure(SECRET, "written").getErrorKey());
		assertFalse(Files.exists(_dir.resolve(SECRET)));

		assertTrue(service.canStore(OTHER, SecretPhase.RUNTIME));
		assertNull(service.storeProblem(OTHER, SecretPhase.RUNTIME));
		service.store(OTHER, "written", SecretPhase.RUNTIME);
		assertEquals("written", named(OTHER).getSecret());

		System.setProperty(OTHER, "from-env");
		assertFalse("Variable set later shadows the written secret.", service.canStore(OTHER, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_SECRET_HELD_BY_PRECEDING_STORE__NAME.fill(OTHER),
			service.storeProblem(OTHER, SecretPhase.RUNTIME));
		assertTrue("A shadowed secret can still be removed from its store.",
			service.getWritableStore().remove(OTHER));
	}

	/**
	 * A secret delivered by a store behind the writable store can be written but not removed;
	 * after writing, the writable store holds it and it can be removed.
	 */
	public void testChainCanRemove() throws Exception {
		install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/>"
			+ "<" + MemorySecretStore.Config.TAG_NAME + "><secrets>"
			+ "<secret name='" + SECRET + "' value='from-literal'/>"
			+ "</secrets></" + MemorySecretStore.Config.TAG_NAME + ">"
			+ "</stores></store>");
		SecretStoreService service = service();

		assertTrue(service.canStore(SECRET, SecretPhase.RUNTIME));
		assertFalse("Secret of a store behind the writable store can be removed.", service.canRemove(SECRET, SecretPhase.RUNTIME));
		assertFalse("Missing secret can be removed.", service.canRemove(OTHER, SecretPhase.RUNTIME));

		service.store(SECRET, "written", SecretPhase.RUNTIME);
		assertEquals("written", named(SECRET).getSecret());
		assertTrue(service.canRemove(SECRET, SecretPhase.RUNTIME));

		assertTrue(service.remove(SECRET, SecretPhase.RUNTIME));
		assertFalse(service.canRemove(SECRET, SecretPhase.RUNTIME));
		assertEquals("from-literal", named(SECRET).getSecret());
	}

	/**
	 * A store in front of the writable store that holds a name but cannot deliver it still takes
	 * precedence.
	 */
	public void testChainWriteShadowedByBrokenStore() throws Exception {
		Path first = Files.createDirectory(_dir.resolve("first"));
		Path second = Files.createDirectory(_dir.resolve("second"));
		write(first.resolve(SECRET), "\n");
		if (!makeReadOnly(first)) {
			return;
		}
		try {
			install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
				+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + first + "'/>"
				+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + second + "'/>"
				+ "</stores></store>");

			assertFalse(service().canStore(SECRET, SecretPhase.RUNTIME));
			assertEquals(I18NConstants.ERROR_SECRET_HELD_BY_PRECEDING_STORE__NAME.fill(SECRET),
				service().storeProblem(SECRET, SecretPhase.RUNTIME));
			assertTrue(service().canStore(OTHER, SecretPhase.RUNTIME));
			service().store(OTHER, "written", SecretPhase.RUNTIME);
			assertTrue(Files.exists(second.resolve(OTHER)));
		} finally {
			makeWritable(first);
		}
	}

	public void testChainWritePrefix() throws Exception {
		install("<store class='" + ChainSecretStore.class.getName() + "' prefix='" + PREFIX + "'><stores>"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME + "/>"
			+ "<" + DirectorySecretStore.Config.TAG_NAME + " directory='" + _dir + "'/>"
			+ "</stores></store>");
		SecretStoreService service = service();

		service.store(SECRET, "prefixed", SecretPhase.RUNTIME);
		assertTrue(Files.exists(_dir.resolve(PREFIX + SECRET)));
		assertFalse(Files.exists(_dir.resolve(SECRET)));
		assertEquals("prefixed", named(SECRET).getSecret());

		System.setProperty(PREFIX + OTHER, "from-env");
		assertFalse("Prefixed variable shadows.", service.canStore(OTHER, SecretPhase.RUNTIME));
		System.setProperty(OTHER, "from-env");
		System.clearProperty(PREFIX + OTHER);
		assertTrue("Unprefixed variable does not shadow.", service.canStore(OTHER, SecretPhase.RUNTIME));
	}

	public void testCanStoreOverride() throws Exception {
		install(directoryStore(_dir)
			+ "<overrides><override name='" + SECRET + "'>" + FixedSecretSource.element("source", "from-override")
			+ "</override></overrides>");
		SecretStoreService service = service();

		assertFalse("Overridden name can be stored.", service.canStore(SECRET, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_SECRET_OVERRIDDEN__NAME.fill(SECRET),
			storeFailure(SECRET, "written").getErrorKey());
		assertEquals(I18NConstants.ERROR_SECRET_OVERRIDDEN__NAME.fill(SECRET),
			failure(() -> service.remove(SECRET, SecretPhase.RUNTIME)).getErrorKey());
		assertTrue(service.canStore(OTHER, SecretPhase.RUNTIME));
	}

	public void testCanStoreWithoutWritableStore() throws Exception {
		assertNull(service().getWritableStore());
		assertFalse(SecretStoreService.canStoreSecret(SECRET, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_NO_WRITABLE_SECRET_STORE__NAME.fill(SECRET),
			failure(() -> SecretStoreService.storeSecret(SECRET, "written", SecretPhase.RUNTIME)).getErrorKey());
	}

	public void testWritableStoreDefaultStoreProblem() throws Exception {
		WritableSecretStore store = new WritableSecretStore() {
			@Override
			public String lookup(String name, SecretPhase phase) {
				return null;
			}

			@Override
			public void store(String name, String secret) {
				// Nothing to store.
			}

			@Override
			public boolean remove(String name) {
				return false;
			}
		};
		assertNull(store.storeProblem(SECRET, SecretPhase.RUNTIME));
		assertSame(store, store.getWritableStore());
	}

	/**
	 * A {@link WritableSecretStore} that does not override
	 * {@link WritableSecretStore#storeProblem(String, SecretPhase)} accepts every name, also
	 * through the {@link SecretStoreService}.
	 */
	public void testServiceStoreProblemOfDefaultStore() throws Exception {
		install("<store class='" + MemorySecretStore.class.getName() + "'/>");
		SecretStoreService service = service();

		assertTrue(service.getWritableStore() instanceof MemorySecretStore);
		assertNull(service.storeProblem(SECRET, SecretPhase.RUNTIME));
		assertNull(SecretStoreService.storeSecretProblem(SECRET, SecretPhase.RUNTIME));
		assertTrue(service.canStore(SECRET, SecretPhase.RUNTIME));
	}

	/**
	 * The phase a consumer asks for reaches the store through the {@link SecretStoreService}, also
	 * through an override naming another secret.
	 */
	public void testPhaseReachesStore() throws Exception {
		install("<store class='" + RecordingSecretStore.class.getName() + "'/>"
			+ "<overrides><override name='" + OTHER + "'><source name='" + SECRET + "'/></override></overrides>");
		RecordingSecretStore.takeRequests();

		for (SecretPhase phase : SecretPhase.values()) {
			for (String name : List.of(SECRET, OTHER)) {
				assertNull(service().lookup(name, phase));
				assertRequests(phase, SECRET);
				assertNull(SecretStoreService.lookupSecret(name, phase));
				assertRequests(phase, SECRET);
				assertNull(named(name).lookup(phase));
				assertRequests(phase, SECRET);

				failure(() -> service().getSecret(name, phase));
				assertRequests(phase, SECRET);
				failure(() -> SecretStoreService.secret(name, phase));
				assertRequests(phase, SECRET);
				SecretSource source = named(name);
				failure(() -> source.getSecret(phase));
				assertRequests(phase, SECRET);
			}
		}

		assertNull(named(OTHER).lookup());
		assertRequests(SecretPhase.RUNTIME, SECRET);
		failure(named(OTHER));
		assertRequests(SecretPhase.RUNTIME, SECRET);
	}

	/**
	 * A {@link ChainSecretStore} passes the phase to each of its stores, for reading a secret and
	 * for checking whether a store in front of the writable store holds it.
	 */
	public void testPhaseReachesChainedStores() throws Exception {
		install("<store class='" + ChainSecretStore.class.getName() + "' prefix='" + PREFIX + "'><stores>"
			+ "<" + RecordingSecretStore.Config.TAG_NAME + "/>"
			+ "<" + RecordingSecretStore.Config.TAG_NAME + " prefix='x_'/>"
			+ "<" + MemorySecretStore.Config.TAG_NAME + "/>"
			+ "</stores></store>");
		RecordingSecretStore.takeRequests();
		String first = PREFIX + SECRET;
		String second = "x_" + PREFIX + SECRET;

		for (SecretPhase phase : SecretPhase.values()) {
			assertNull(service().lookup(SECRET, phase));
			assertRequests(phase, first, second);

			assertNull(service().storeProblem(SECRET, phase));
			assertRequests(phase, first, second);
			assertNull(SecretStoreService.storeSecretProblem(SECRET, phase));
			assertRequests(phase, first, second);
			assertTrue(SecretStoreService.canStoreSecret(SECRET, phase));
			assertRequests(phase, first, second);
			assertFalse(SecretStoreService.canRemoveSecret(SECRET, phase));
			assertRequests(phase, first, second);

			SecretStoreService.storeSecret(SECRET, "written", phase);
			assertRequests(phase, first, second);
			assertEquals("written", service().getWritableStore().getSecret(SECRET, phase));
			assertRequests(phase);
			assertTrue(SecretStoreService.removeSecret(SECRET, phase));
			assertRequests(phase, first, second);
		}
	}

	/**
	 * A writable {@link DirectorySecretStore} accepts and delivers a secret needed for
	 * {@link SecretPhase#STARTUP}.
	 */
	public void testDirectoryStoreStartupSecret() throws Exception {
		install(directoryStore(_dir));
		SecretStoreService service = service();

		assertNull(service.storeProblem(SECRET, SecretPhase.STARTUP));
		assertTrue(service.canStore(SECRET, SecretPhase.STARTUP));
		service.store(SECRET, "written", SecretPhase.STARTUP);
		assertEquals("written", service.getSecret(SECRET, SecretPhase.STARTUP));
		assertEquals("written", service.getSecret(SECRET, SecretPhase.RUNTIME));
		assertTrue(service.canRemove(SECRET, SecretPhase.STARTUP));
	}

	/**
	 * Asserts that the {@link RecordingSecretStore}s have been asked for exactly the given keys in
	 * the given phase since the last check.
	 */
	private static void assertRequests(SecretPhase phase, String... keys) {
		assertEquals(Stream.of(keys).map(key -> new RecordingSecretStore.Request(key, phase)).toList(),
			RecordingSecretStore.takeRequests());
	}

	private static String directoryStore(Path directory) {
		return "<store class='" + DirectorySecretStore.class.getName() + "' directory='" + directory + "'/>";
	}

	private static SecretStoreService service() {
		return SecretStoreService.Module.INSTANCE.getImplementationInstance();
	}

	private static List<String> fileNames(Path directory) throws IOException {
		try (Stream<Path> files = Files.list(directory)) {
			return files.map(file -> file.getFileName().toString()).sorted().toList();
		}
	}

	/**
	 * Removes the write permission of the given file.
	 *
	 * @return Whether the file is read-only afterwards. It is not when the file system has no
	 *         POSIX permissions or the test runs with privileges ignoring them.
	 */
	private static boolean makeReadOnly(Path file) throws IOException {
		if (!file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
			return false;
		}
		Files.setPosixFilePermissions(file,
			PosixFilePermissions.fromString(Files.isDirectory(file) ? "r-x------" : "r--------"));
		return !Files.isWritable(file);
	}

	private static void makeWritable(Path file) throws IOException {
		Files.setPosixFilePermissions(file,
			PosixFilePermissions.fromString(Files.isDirectory(file) ? "rwx------" : "rw-------"));
	}

	private static I18NRuntimeException storeFailure(String name, String secret) {
		return failure(() -> service().store(name, secret, SecretPhase.RUNTIME));
	}

	private static I18NRuntimeException failure(Runnable operation) {
		try {
			operation.run();
			fail("Failure not reported.");
			return null;
		} catch (I18NRuntimeException ex) {
			return ex;
		}
	}

	/**
	 * Reads the given typed configuration files the way the application configuration is loaded
	 * and returns the configuration of the {@link SecretStoreService}.
	 */
	private SecretStoreService.Config serviceConfig(List<BinaryContent> sources) throws ConfigurationException {
		Map<String, ConfigurationDescriptor> descriptors = Collections.singletonMap(ApplicationConfig.ROOT_TAG,
			TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class));
		ApplicationConfig.Config config = (ApplicationConfig.Config) new ConfigurationReader(context, descriptors)
			.setSources(sources)
			.setVariableExpander(AliasManager.getInstance().getExpander())
			.read();
		context.checkErrors();
		return (SecretStoreService.Config) config.getServices().get(SecretStoreService.class).getInstance();
	}

	private static BinaryContent fragment(String name, String content) {
		String xml = "<?xml version='1.0' encoding='utf-8' ?>"
			+ "<application config:interface='com.top_logic.basic.config.ApplicationConfig$Config'"
			+ " xmlns:config='http://www.top-logic.com/ns/config/6.0'><services>"
			+ "<config service-class='" + SecretStoreService.class.getName() + "'>"
			+ "<instance class='" + SecretStoreService.class.getName() + "'>" + content + "</instance>"
			+ "</config></services></application>";
		return BinaryDataFactory.createBinaryData(xml.getBytes(StandardCharsets.UTF_8), "text/xml", name);
	}

	private SecretSource named(String name) throws ConfigurationException {
		Config config = read("<config><api-key name='" + name + "'/></config>");
		return getInstance(config.getApiKey());
	}

	/**
	 * Installs the given content of a {@link SecretStoreService.Config} as configuration of the
	 * running service.
	 */
	private void install(String content) throws ConfigurationException {
		installStore(read("<" + STORES_TAG + SERVICE_CLASS + ">" + content + "</" + STORES_TAG + ">"));
	}

	private void installStore(SecretStoreService.Config config) {
		SecretStoreService.Config global = global();
		global.setStore(TypedConfiguration.copy(config.getStore()));
		global.getOverrides().clear();
		for (SecretStoreService.SecretOverride override : config.getOverrides().values()) {
			SecretStoreService.SecretOverride copy = TypedConfiguration.copy(override);
			global.getOverrides().put(copy.getName(), copy);
		}
		restartService();
	}

	/**
	 * Starts the {@link SecretStoreService} again with its current configuration.
	 */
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

	private static I18NRuntimeException failure(SecretSource source) {
		try {
			source.getSecret();
			fail("Missing secret not reported.");
			return null;
		} catch (I18NRuntimeException ex) {
			return ex;
		}
	}

	private static void assertFailure(Object expectedKey, SecretSource source) {
		assertEquals(expectedKey, failure(source).getErrorKey());
	}

	private static void assertNoSecret(Throwable ex, String secret) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			String message = cause.getMessage();
			assertTrue("Secret in message: " + message, message == null || !message.contains(secret));
		}
	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		Map<String, ConfigurationDescriptor> result = new HashMap<>();
		result.put(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(Config.class));
		result.put(STORES_TAG, TypedConfiguration.getConfigurationDescriptor(SecretStoreService.Config.class));
		return result;
	}

	public static Test suite() {
		return suite(TestSecretStores.class, SecretStoreService.Module.INSTANCE);
	}

}
