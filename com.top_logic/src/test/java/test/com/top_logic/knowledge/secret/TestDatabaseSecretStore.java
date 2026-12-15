/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.secret;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.KeyGenerator;
import javax.sql.DataSource;

import org.h2.jdbcx.JdbcDataSource;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ReflectionUtils;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.ConfigurationSchemaConstants;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.AbstractSecretStore;
import com.top_logic.basic.credential.ChainSecretStore;
import com.top_logic.basic.credential.EnvironmentSecretStore;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.credential.SecretReferences;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.credential.WritableSecretStore;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.sql.AbstractConfiguredConnectionPoolBase.DataSourceConfig;
import com.top_logic.basic.sql.AbstractConfiguredConnectionPoolBase.DataSourceConfig.EncryptedDriverOption;
import com.top_logic.basic.sql.SecretOptionsDataSource;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.secret.DatabaseSecretStore;
import com.top_logic.knowledge.secret.I18NConstants;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;

/**
 * Test case for {@link DatabaseSecretStore}.
 */
@SuppressWarnings("javadoc")
public class TestDatabaseSecretStore extends BasicTestCase {

	/** Name of the secret holding the key, delivered as system property by the environment store. */
	private static final String KEY_SECRET = "test_database_secret_store_key";

	private static final String SECRET = "test_database_secret_store_secret";

	private static final String OTHER = "test_database_secret_store_other";

	/** Name of the secret holding a database password, never set. */
	private static final String PASSWORD_SECRET = "test_database_secret_store_password";

	private static final String PASSWORD_OPTION = "password";

	private static final String VALUE = "plain-token-4711";

	private static final String OTHER_VALUE = "other-token-0815";

	private static final String PREFIX = "pfx_";

	/** The configuration of the engine holding the {@link SecretStoreService}. */
	private static final String ENGINE_CONFIG = "/WEB-INF/conf/tl_basic.config.xml";

	private static final InstantiationContext CONTEXT = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(KEY_SECRET, newKey());
	}

	@Override
	protected void tearDown() throws Exception {
		System.clearProperty(KEY_SECRET);
		KnowledgeBase kb = kb();
		try (Transaction tx = kb.beginTransaction()) {
			for (KnowledgeItem row : rows()) {
				row.delete();
			}
			tx.commit();
		}
		super.tearDown();
	}

	/**
	 * A written secret is found through the lookup path of the {@link SecretStoreService}, by the
	 * writable store of its chain.
	 */
	public void testLookupThroughService() {
		SecretStoreService service = newService(null);
		WritableSecretStore writable = service.getWritableStore();
		assertNotNull("Chain with a database store has no writable store.", writable);

		assertNull(service.lookup(SECRET, SecretPhase.RUNTIME));
		writable.store(SECRET, VALUE);
		assertEquals(VALUE, service.lookup(SECRET, SecretPhase.RUNTIME));
		assertEquals(VALUE, service.getSecret(SECRET, SecretPhase.RUNTIME));
		assertNull(service.lookup(OTHER, SecretPhase.RUNTIME));
	}

	/**
	 * The writable store of a chain with prefix writes the secret under the prefixed name, where
	 * the chain looks for it.
	 */
	public void testChainPrefix() {
		SecretStoreService service = newService(PREFIX);
		service.getWritableStore().store(SECRET, VALUE);

		assertEquals(VALUE, service.getSecret(SECRET, SecretPhase.RUNTIME));
		assertEquals(VALUE, newStore().lookup(PREFIX + SECRET, SecretPhase.RUNTIME));
		assertNull(newStore().lookup(SECRET, SecretPhase.RUNTIME));
	}

	/**
	 * A chain without writable store has none, and neither has the service.
	 */
	public void testNoWritableStore() {
		ChainSecretStore.Config chain = TypedConfiguration.newConfigItem(ChainSecretStore.Config.class);
		chain.getStores().add(TypedConfiguration.newConfigItem(EnvironmentSecretStore.Config.class));
		SecretStoreService.Config config = TypedConfiguration.newConfigItem(SecretStoreService.Config.class);
		config.setStore(chain);
		assertNull(new SecretStoreService(CONTEXT, config).getWritableStore());
	}

	/**
	 * A store in an overlay of the shipped configuration is placed in front of the secret directory
	 * of the engine, so that secrets are written to the database.
	 */
	public void testPositionedInEngineChain() throws ConfigurationException {
		String overlay = "<?xml version='1.0' encoding='utf-8' ?>"
			+ "<application config:interface='" + ApplicationConfig.Config.class.getName() + "'"
			+ " xmlns:config='" + ConfigurationSchemaConstants.CONFIG_NS + "'><services>"
			+ "<config service-class='" + SecretStoreService.class.getName() + "'>"
			+ "<instance class='" + SecretStoreService.class.getName() + "'>"
			+ "<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<database-store id='database' config:position='before' config:reference='directory'/>"
			+ "</stores></store></instance></config></services></application>";
		ApplicationConfig.Config config = (ApplicationConfig.Config) new ConfigurationReader(CONTEXT,
			Collections.singletonMap(ApplicationConfig.ROOT_TAG,
				TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class)))
			.setSources(Arrays.asList(FileManager.getInstance().getData(ENGINE_CONFIG),
				BinaryDataFactory.createBinaryData(overlay.getBytes(StandardCharsets.UTF_8), "text/xml",
					"overlay.config.xml")))
			.setVariableExpander(AliasManager.getInstance().getExpander())
			.read();
		SecretStoreService.Config service =
			(SecretStoreService.Config) config.getServices().get(SecretStoreService.class).getInstance();

		List<AbstractSecretStore.Config<?>> stores = ((ChainSecretStore.Config) service.getStore()).getStores();
		assertEquals(List.of("env", "database", "directory"),
			stores.stream().map(AbstractSecretStore.Config::getId).toList());
		assertTrue(stores.get(1) instanceof DatabaseSecretStore.Config);
	}

	/**
	 * Storing a secret again replaces it; removing it makes it absent.
	 */
	public void testReplaceAndRemove() {
		DatabaseSecretStore store = newStore();
		store.store(SECRET, VALUE);
		store.store(OTHER, OTHER_VALUE);
		store.store(SECRET, OTHER_VALUE);
		assertEquals(OTHER_VALUE, store.getSecret(SECRET, SecretPhase.RUNTIME));
		assertEquals(1, rows(SECRET).size());

		assertTrue(store.remove(SECRET));
		assertNull(store.lookup(SECRET, SecretPhase.RUNTIME));
		assertTrue(rows(SECRET).isEmpty());
		assertFalse(store.remove(SECRET));
		assertEquals(OTHER_VALUE, store.getSecret(OTHER, SecretPhase.RUNTIME));

		I18NRuntimeException ex = failure(() -> store.getSecret(SECRET, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_DATABASE_SECRET_UNDEFINED__NAME.fill(SECRET), ex.getErrorKey());
	}

	/**
	 * A secret is read by another store instance, i.e. it lives in the database only.
	 */
	public void testSurvivesFreshInstance() {
		newStore().store(SECRET, VALUE);
		assertEquals(VALUE, newStore().getSecret(SECRET, SecretPhase.RUNTIME));
	}

	/**
	 * The stored row holds neither the plain secret nor the key.
	 */
	public void testPlainValueNotStored() {
		newStore().store(SECRET, VALUE);
		List<KnowledgeItem> rows = rows(SECRET);
		assertEquals(1, rows.size());
		KnowledgeItem row = rows.get(0);
		String encodedKey = System.getProperty(KEY_SECRET);
		for (MOAttribute attribute : ((MOStructure) row.tTable()).getAttributes()) {
			Object value = row.getAttributeValue(attribute.getName());
			String text = String.valueOf(value);
			assertFalse("Plain secret stored in " + attribute.getName(), text.contains(VALUE));
			assertFalse("Key stored in " + attribute.getName(), text.contains(encodedKey));
		}
		String cipherText = (String) row.getAttributeValue(DatabaseSecretStore.CIPHER_TEXT_ATTR);
		assertFalse(new String(Base64.getDecoder().decode(cipherText)).contains(VALUE));
	}

	/**
	 * A modified cipher text is rejected with an error naming the secret but not containing it.
	 */
	public void testTamperedCipherTextRejected() {
		DatabaseSecretStore store = newStore();
		store.store(SECRET, VALUE);

		KnowledgeItem row = rows(SECRET).get(0);
		byte[] cipherText = Base64.getDecoder().decode((String) row.getAttributeValue(DatabaseSecretStore.CIPHER_TEXT_ATTR));
		cipherText[cipherText.length / 2] ^= 1;
		setCipherText(row, Base64.getEncoder().encodeToString(cipherText));

		assertNotAuthentic(store, SECRET);

		setCipherText(row, "no cipher text");
		assertNotAuthentic(store, SECRET);
	}

	/**
	 * The cipher text of one secret copied to the row of another is rejected.
	 */
	public void testSwappedCipherTextRejected() {
		DatabaseSecretStore store = newStore();
		store.store(SECRET, VALUE);
		store.store(OTHER, OTHER_VALUE);

		String otherCipherText =
			(String) rows(OTHER).get(0).getAttributeValue(DatabaseSecretStore.CIPHER_TEXT_ATTR);
		setCipherText(rows(SECRET).get(0), otherCipherText);

		assertNotAuthentic(store, SECRET);
		assertEquals(OTHER_VALUE, store.getSecret(OTHER, SecretPhase.RUNTIME));
	}

	/**
	 * A secret written with another key is rejected.
	 */
	public void testWrongKeyRejected() throws Exception {
		DatabaseSecretStore store = newStore();
		store.store(SECRET, VALUE);

		System.setProperty(KEY_SECRET, newKey());
		assertNotAuthentic(store, SECRET);
	}

	/**
	 * A missing key is reported naming the key secret, on writing and on reading.
	 */
	public void testMissingKey() {
		DatabaseSecretStore store = newStore();
		store.store(SECRET, VALUE);

		System.clearProperty(KEY_SECRET);
		ResKey expected = I18NConstants.ERROR_DATABASE_SECRET_KEY_MISSING__KEY.fill(KEY_SECRET);
		assertEquals(expected, failure(() -> store.store(OTHER, OTHER_VALUE)).getErrorKey());
		assertEquals(expected, failure(() -> store.lookup(SECRET, SecretPhase.RUNTIME)).getErrorKey());
		assertTrue(rows(OTHER).isEmpty());
	}

	/**
	 * A key that is no Base64 encoded AES key is reported naming the key secret.
	 */
	public void testInvalidKey() {
		System.setProperty(KEY_SECRET, Base64.getEncoder().encodeToString(new byte[7]));
		ResKey expected = I18NConstants.ERROR_DATABASE_SECRET_KEY_INVALID__KEY.fill(KEY_SECRET);
		assertEquals(expected, failure(() -> newStore().store(SECRET, VALUE)).getErrorKey());

		System.setProperty(KEY_SECRET, "not base64 !");
		assertEquals(expected, failure(() -> newStore().store(SECRET, VALUE)).getErrorKey());
	}

	/**
	 * The store neither holds nor accepts its own key, and rejects an empty secret.
	 */
	public void testOwnKeyAndEmptySecret() {
		DatabaseSecretStore store = newStore();
		assertNull(store.lookup(KEY_SECRET, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_DATABASE_SECRET_IS_KEY__NAME.fill(KEY_SECRET),
			failure(() -> store.store(KEY_SECRET, VALUE)).getErrorKey());
		assertEquals(I18NConstants.ERROR_DATABASE_SECRET_EMPTY__NAME.fill(SECRET),
			failure(() -> store.store(SECRET, "")).getErrorKey());
		assertTrue(rows().isEmpty());
	}

	/**
	 * The database is opened while its password is not set: the option is left out, and the
	 * database is not asked for the secret that opens it.
	 *
	 * <p>
	 * Each access of the store to the knowledge base opens a new physical connection of the data
	 * source, like a connection pool without idle connection. Asking the database for the password
	 * would therefore require the password again.
	 * </p>
	 */
	public void testDataSourceWithoutPassword() throws Exception {
		newStore().store(SECRET, VALUE);

		withService(serviceConfig(), service -> {
			List<Properties> createdWith = new ArrayList<>();
			SecretOptionsDataSource dataSource = new SecretOptionsDataSource(new Properties(),
				Map.of(PASSWORD_OPTION, namedSource(PASSWORD_SECRET)), options -> {
					createdWith.add(options);
					JdbcDataSource driver = new JdbcDataSource();
					driver.setURL("jdbc:h2:mem:TestDatabaseSecretStore");
					driver.setUser("sa");
					driver.setPassword(options.getProperty(PASSWORD_OPTION, ""));
					return driver;
				});

			AtomicInteger accesses = new AtomicInteger();
			withKnowledgeBaseAccess(() -> {
				accesses.incrementAndGet();
				assertConnects(dataSource);
			}, () -> {
				assertConnects(dataSource);
				assertEquals("Database asked for its password.", 0, accesses.get());

				// The store needs a new connection to deliver a secret of the running application.
				assertEquals(VALUE, service.getSecret(SECRET, SecretPhase.RUNTIME));
				assertEquals(1, accesses.get());
			});
			assertEquals("Absent password passed as option.", List.of(new Properties()), createdWith);
		});
	}

	/**
	 * A stored secret is delivered for {@link SecretPhase#RUNTIME} only, directly and through an
	 * override naming it.
	 */
	public void testStoredSecretNotDeliveredForStartup() throws Exception {
		DatabaseSecretStore store = newStore();
		store.store(SECRET, VALUE);

		assertEquals(VALUE, store.lookup(SECRET, SecretPhase.RUNTIME));
		assertEquals(VALUE, store.getSecret(SECRET, SecretPhase.RUNTIME));
		assertNull(store.lookup(SECRET, SecretPhase.STARTUP));
		assertEquals(I18NConstants.ERROR_DATABASE_SECRET_UNDEFINED__NAME.fill(SECRET),
			failure(() -> store.getSecret(SECRET, SecretPhase.STARTUP)).getErrorKey());

		SecretStoreService.Config config = serviceConfig();
		NamedSecretSource.Config alias = TypedConfiguration.newConfigItem(NamedSecretSource.Config.class);
		alias.setName(SECRET);
		SecretStoreService.SecretOverride override =
			TypedConfiguration.newConfigItem(SecretStoreService.SecretOverride.class);
		override.setName(OTHER);
		override.setSource(alias);
		config.getOverrides().put(OTHER, override);
		withService(config, service -> {
			for (String name : List.of(SECRET, OTHER)) {
				assertEquals(VALUE, service.lookup(name, SecretPhase.RUNTIME));
				assertEquals(VALUE, service.getSecret(name, SecretPhase.RUNTIME));
				assertNull(service.lookup(name, SecretPhase.STARTUP));
				failure(() -> service.getSecret(name, SecretPhase.STARTUP));
			}
		});
	}

	/**
	 * A secret needed for {@link SecretPhase#STARTUP} and the key of the store are refused with a
	 * reason.
	 */
	public void testStoreProblem() {
		SecretStoreService service = newService(null);
		assertNull(service.storeProblem(SECRET, SecretPhase.RUNTIME));
		assertTrue(service.canStore(SECRET, SecretPhase.RUNTIME));

		ResKey startupProblem = I18NConstants.ERROR_DATABASE_SECRET_FOR_STARTUP__NAME.fill(SECRET);
		assertEquals(startupProblem, service.storeProblem(SECRET, SecretPhase.STARTUP));
		assertFalse(service.canStore(SECRET, SecretPhase.STARTUP));
		assertEquals(startupProblem,
			failure(() -> service.store(SECRET, VALUE, SecretPhase.STARTUP)).getErrorKey());
		assertTrue(rows().isEmpty());

		DatabaseSecretStore store = newStore();
		for (SecretPhase phase : SecretPhase.values()) {
			assertEquals(I18NConstants.ERROR_DATABASE_SECRET_IS_KEY__NAME.fill(KEY_SECRET),
				store.storeProblem(KEY_SECRET, phase));
			assertFalse(service.canStore(KEY_SECRET, phase));
		}

		// Also while no other store delivers the key.
		System.clearProperty(KEY_SECRET);
		for (SecretPhase phase : SecretPhase.values()) {
			assertEquals(I18NConstants.ERROR_DATABASE_SECRET_IS_KEY__NAME.fill(KEY_SECRET),
				service.storeProblem(KEY_SECRET, phase));
		}
	}

	/**
	 * The overview of the secrets checks the key of the store and the database password as needed
	 * for {@link SecretPhase#STARTUP}: a password that is not set is missing, and the database is
	 * asked for neither of them.
	 */
	public void testOverview() throws Exception {
		SecretStoreService.Config config = serviceConfig();
		EncryptedDriverOption password = TypedConfiguration.newConfigItem(EncryptedDriverOption.class);
		password.setName(PASSWORD_OPTION);
		NamedSecretSource.Config passwordSource = TypedConfiguration.newConfigItem(NamedSecretSource.Config.class);
		passwordSource.setName(PASSWORD_SECRET);
		password.setValue(passwordSource);
		DataSourceConfig dataSource = TypedConfiguration.newConfigItem(DataSourceConfig.class);
		dataSource.getDriverOptions().put(PASSWORD_OPTION, password);

		withService(config, service -> {
			AtomicInteger accesses = new AtomicInteger();
			withKnowledgeBaseAccess(accesses::incrementAndGet, () -> {
				SecretReference key = SecretReferences.of(SecretStoreService.Module.INSTANCE, config).stream()
					.filter(reference -> KEY_SECRET.equals(reference.getSecretName()))
					.findFirst().get();
				assertEquals(SecretStoreService.Config.STORE + SecretReferences.PATH_SEPARATOR
					+ ChainSecretStore.Config.STORES + "[1]" + SecretReferences.PATH_SEPARATOR
					+ DatabaseSecretStore.Config.KEY_SECRET, key.getPath());
				assertEquals(SecretPhase.STARTUP, key.getPhase());
				assertEquals(SecretReference.Status.AVAILABLE, key.getStatus());

				List<SecretReference> passwords = SecretReferences.of(null, dataSource);
				assertEquals(1, passwords.size());
				assertEquals(PASSWORD_SECRET, passwords.get(0).getSecretName());
				assertEquals(SecretPhase.STARTUP, passwords.get(0).getPhase());
				assertEquals(SecretReference.Status.MISSING, passwords.get(0).getStatus());
			});
			assertEquals("Database asked for a secret needed for startup.", 0, accesses.get());
		});
	}

	private static void assertConnects(DataSource dataSource) throws SQLException {
		try (Connection connection = dataSource.getConnection();
				Statement statement = connection.createStatement()) {
			assertTrue(statement.execute("SELECT 1"));
		}
	}

	private static NamedSecretSource namedSource(String name) {
		NamedSecretSource.Config config = TypedConfiguration.newConfigItem(NamedSecretSource.Config.class);
		config.setName(name);
		return new NamedSecretSource(CONTEXT, config);
	}

	/**
	 * The configuration of the running {@link SecretStoreService}, with a
	 * {@link DatabaseSecretStore} as last store.
	 */
	private static SecretStoreService.Config serviceConfig() {
		SecretStoreService.Config config = TypedConfiguration
			.copy(SecretStoreService.Module.INSTANCE.getImplementationInstance().getConfig());
		ChainSecretStore.Config chain = TypedConfiguration.newConfigItem(ChainSecretStore.Config.class);
		chain.getStores().add((AbstractSecretStore.Config<?>) config.getStore());
		chain.getStores().add(storeConfig());
		config.setStore(chain);
		return config;
	}

	/**
	 * Runs the given test with a {@link SecretStoreService} of the given configuration as running
	 * service, without restarting the knowledge base depending on it.
	 */
	private static void withService(SecretStoreService.Config config, ServiceTest test) throws Exception {
		SecretStoreService service = new SecretStoreService(CONTEXT, config);
		Object saved = ReflectionUtils.setValue(SecretStoreService.Module.INSTANCE, "impl", service);
		try {
			test.run(service);
		} finally {
			ReflectionUtils.setValue(SecretStoreService.Module.INSTANCE, "impl", saved);
		}
	}

	/**
	 * Runs the given test while each search in the knowledge base first runs the given access.
	 */
	private static void withKnowledgeBaseAccess(Callback access, Callback test) throws Exception {
		KnowledgeBase kb = kb();
		Object proxy = Proxy.newProxyInstance(TestDatabaseSecretStore.class.getClassLoader(),
			new Class<?>[] { KnowledgeBase.class }, (self, method, args) -> {
				if (method.getName().equals("getObjectByAttribute")) {
					try {
						access.run();
					} catch (SQLException ex) {
						throw new KnowledgeBaseRuntimeException(ex);
					}
				}
				try {
					return method.invoke(kb, args);
				} catch (InvocationTargetException ex) {
					throw ex.getCause();
				}
			});
		PersistencyLayer layer = PersistencyLayer.Module.INSTANCE.getImplementationInstance();
		ReflectionUtils.setValue(layer, "kb", proxy);
		try {
			test.run();
		} finally {
			ReflectionUtils.setValue(layer, "kb", kb);
		}
	}

	/** Test run with a {@link SecretStoreService}. */
	private interface ServiceTest {
		void run(SecretStoreService service) throws Exception;
	}

	/** Operation that may fail. */
	private interface Callback {
		void run() throws Exception;
	}

	/**
	 * Storing, reading and removing a secret succeed in a thread without context.
	 */
	public void testInThreadWithoutContext() throws Throwable {
		DatabaseSecretStore store = newStore();
		inThreadWithoutContext(() -> {
			store.store(SECRET, VALUE);
			assertEquals(VALUE, store.getSecret(SECRET, SecretPhase.RUNTIME));
			assertTrue(store.remove(SECRET));
			assertNull(store.lookup(SECRET, SecretPhase.RUNTIME));
		});
		assertTrue(rows(SECRET).isEmpty());
	}

	/**
	 * Without interaction, {@link ThreadContext#inContextOrSystem(Class, ComputationEx2)} runs in a
	 * system context.
	 */
	public void testContextOrSystemWithoutInteraction() throws Throwable {
		inThreadWithoutContext(() -> {
			boolean systemContext =
				ThreadContext.inContextOrSystem(TestDatabaseSecretStore.class, () -> {
					assertNotNull(ThreadContextManager.getInteraction());
					return ThreadContext.isSystemContext();
				});
			assertTrue(systemContext);
			assertNull(ThreadContextManager.getInteraction());
		});
	}

	/**
	 * With an interaction, {@link ThreadContext#inContextOrSystem(Class, ComputationEx2)} runs in
	 * this interaction, without switching to a system context.
	 */
	public void testContextOrSystemInInteraction() throws Throwable {
		inThreadWithoutContext(() -> ThreadContext.inSystemContext(TestDatabaseSecretStore.class,
			() -> ThreadContext.withSecurityChecks(true, () -> {
				InteractionContext interaction = ThreadContextManager.getInteraction();
				String contextId = ThreadContextManager.getSubSession().getContextId();
				assertFalse(ThreadContext.isSecurityBypassed());

				ThreadContext.inContextOrSystem(DatabaseSecretStore.class, () -> {
					assertSame(interaction, ThreadContextManager.getInteraction());
					assertEquals(contextId, ThreadContextManager.getSubSession().getContextId());
					assertFalse(ThreadContext.isSecurityBypassed());
				});
			})));
	}

	/**
	 * Runs the given job in a new thread without context and waits for it, rethrowing its failure.
	 */
	private static void inThreadWithoutContext(Runnable job) throws Throwable {
		AtomicReference<Throwable> failure = new AtomicReference<>();
		Thread thread = new Thread(() -> {
			try {
				assertNull(ThreadContextManager.getInteraction());
				job.run();
			} catch (Throwable ex) {
				failure.set(ex);
			}
		}, TestDatabaseSecretStore.class.getSimpleName());
		thread.start();
		thread.join(TimeUnit.MINUTES.toMillis(1));
		assertFalse("Thread did not finish.", thread.isAlive());
		if (failure.get() != null) {
			throw failure.get();
		}
	}

	private void assertNotAuthentic(DatabaseSecretStore store, String name) {
		I18NRuntimeException ex = failure(() -> store.lookup(name, SecretPhase.RUNTIME));
		assertEquals(I18NConstants.ERROR_DATABASE_SECRET_NOT_AUTHENTIC__NAME.fill(name), ex.getErrorKey());
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			String message = cause.getMessage();
			assertTrue("Secret in message: " + message,
				message == null || !(message.contains(VALUE) || message.contains(OTHER_VALUE)));
		}
	}

	private static I18NRuntimeException failure(Runnable action) {
		try {
			action.run();
		} catch (I18NRuntimeException ex) {
			return ex;
		}
		fail("Expected failure.");
		return null;
	}

	private static void setCipherText(KnowledgeItem row, String cipherText) {
		try (Transaction tx = kb().beginTransaction()) {
			row.setAttributeValue(DatabaseSecretStore.CIPHER_TEXT_ATTR, cipherText);
			tx.commit();
		}
	}

	private static SecretStoreService newService(String prefix) {
		ChainSecretStore.Config chain = TypedConfiguration.newConfigItem(ChainSecretStore.Config.class);
		chain.setPrefix(prefix);
		chain.getStores().add(TypedConfiguration.newConfigItem(EnvironmentSecretStore.Config.class));
		chain.getStores().add(storeConfig());
		SecretStoreService.Config config = TypedConfiguration.newConfigItem(SecretStoreService.Config.class);
		config.setStore(chain);
		return new SecretStoreService(CONTEXT, config);
	}

	private static DatabaseSecretStore newStore() {
		return (DatabaseSecretStore) CONTEXT.getInstance(storeConfig());
	}

	private static DatabaseSecretStore.Config storeConfig() {
		DatabaseSecretStore.Config config = TypedConfiguration.newConfigItem(DatabaseSecretStore.Config.class);
		config.setKeySecret(KEY_SECRET);
		return config;
	}

	private static List<KnowledgeItem> rows(String name) {
		List<KnowledgeItem> result = new ArrayList<>();
		Iterator<KnowledgeItem> it =
			kb().getObjectsByAttribute(DatabaseSecretStore.TABLE, DatabaseSecretStore.NAME_ATTR, name);
		it.forEachRemaining(result::add);
		return result;
	}

	private static List<KnowledgeItem> rows() {
		return new ArrayList<>(kb().getAllKnowledgeObjects(DatabaseSecretStore.TABLE));
	}

	private static String newKey() throws NoSuchAlgorithmException {
		KeyGenerator generator = KeyGenerator.getInstance("AES");
		generator.init(256);
		return Base64.getEncoder().encodeToString(generator.generateKey().getEncoded());
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestDatabaseSecretStore.class);
	}

}
