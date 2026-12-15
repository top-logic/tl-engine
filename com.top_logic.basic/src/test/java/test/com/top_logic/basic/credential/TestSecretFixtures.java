/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.credential;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.ChainSecretStore;
import com.top_logic.basic.credential.EnvironmentSecretStore;
import com.top_logic.basic.credential.I18NConstants;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;

/**
 * Test case for the secret fixtures {@link FixedSecretSource} and {@link MemorySecretStore}.
 */
@SuppressWarnings("javadoc")
public class TestSecretFixtures extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "config";

	private static final String STORES_TAG = "secret-stores";

	private static final String SERVICE_CLASS = " class='" + SecretStoreService.class.getName() + "'";

	private static final String SECRET = "test_secret_fixtures_secret";

	private static final String OTHER = "test_secret_fixtures_other";

	private static final String UNDEFINED = "test_secret_fixtures_undefined";

	private static final String PREFIX = "pfx_";

	public interface Config extends ConfigurationItem {

		String API_KEY = "api-key";

		@Name(API_KEY)
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getApiKey();

	}

	private PolymorphicConfiguration<? extends SecretStore> _savedStore;

	private Map<String, SecretStoreService.SecretOverride> _savedOverrides;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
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
		super.tearDown();
	}

	public void testFixedSourceFromXML() throws Exception {
		Config config = read("<config><api-key class='" + FixedSecretSource.class.getName()
			+ "' value='s3cr3t'/></config>");
		assertTrue(config.getApiKey() instanceof FixedSecretSource.Config);

		SecretSource source = getInstance(config.getApiKey());
		assertEquals("s3cr3t", source.getSecret());
		assertEquals("s3cr3t", source.lookup());
		assertTrue(source.isAvailable());
		assertTrue(source.matches("s3cr3t"));
		assertFalse(source.matches("other"));
		assertFalse(source.matches(null));

		String xml = toXML(config);
		assertTrue("Not written as element with class: " + xml,
			xml.contains("class=\"" + FixedSecretSource.class.getName() + "\""));
		assertEquals(config, fromXML(xml));
	}

	public void testFixedSourceFromFactory() {
		SecretSource source = getInstance(FixedSecretSource.config("s3cr3t"));
		assertEquals("s3cr3t", source.getSecret());
		assertTrue(source.isAvailable());
	}

	public void testMemoryStore() throws Exception {
		install("<store class='" + MemorySecretStore.class.getName() + "'><secrets>"
			+ "<secret name='" + SECRET + "' value='s3cr3t'/>"
			+ "</secrets></store>");

		assertEquals("s3cr3t", named(SECRET).getSecret());
		assertTrue(named(SECRET).isAvailable());
		assertFalse(named(UNDEFINED).isAvailable());
		assertNull(named(UNDEFINED).lookup());
		assertEquals(I18NConstants.ERROR_SECRET_UNDEFINED__NAME.fill(UNDEFINED),
			failure(named(UNDEFINED)).getErrorKey());
	}

	public void testMemoryStoreWrite() throws Exception {
		install("<store class='" + MemorySecretStore.class.getName() + "' prefix='" + PREFIX + "'><secrets>"
			+ "<secret name='" + PREFIX + SECRET + "' value='initial'/>"
			+ "</secrets></store>");
		SecretStoreService service = service();

		assertTrue(service.getWritableStore() instanceof MemorySecretStore);
		assertTrue(service.canStore(SECRET, SecretPhase.RUNTIME));
		assertTrue(service.canStore(OTHER, SecretPhase.RUNTIME));

		service.store(SECRET, "replaced", SecretPhase.RUNTIME);
		assertEquals("replaced", named(SECRET).getSecret());

		service.store(OTHER, "written", SecretPhase.RUNTIME);
		assertEquals("written", named(OTHER).getSecret());
		assertEquals("Prefix not applied when writing.", "written",
			service.getWritableStore().lookup(OTHER, SecretPhase.RUNTIME));

		assertTrue(service.remove(OTHER, SecretPhase.RUNTIME));
		assertFalse(named(OTHER).isAvailable());
		assertFalse(service.getWritableStore().remove(OTHER));

		assertEquals(I18NConstants.ERROR_SECRET_EMPTY__NAME.fill(PREFIX + OTHER),
			failure(() -> service.getWritableStore().store(OTHER, "")).getErrorKey());
	}

	public void testMemoryStoreInChain() throws Exception {
		install("<store class='" + ChainSecretStore.class.getName() + "'><stores>"
			+ "<" + EnvironmentSecretStore.Config.TAG_NAME + "/>"
			+ "<" + MemorySecretStore.Config.TAG_NAME + "><secrets>"
			+ "<secret name='" + SECRET + "' value='from-memory'/>"
			+ "</secrets></" + MemorySecretStore.Config.TAG_NAME + ">"
			+ "</stores></store>");
		SecretStoreService service = service();

		assertEquals("from-memory", named(SECRET).getSecret());
		assertTrue(service.canStore(OTHER, SecretPhase.RUNTIME));
		service.store(OTHER, "written", SecretPhase.RUNTIME);
		assertEquals("written", named(OTHER).getSecret());
	}

	private SecretSource named(String name) throws ConfigurationException {
		Config config = read("<config><api-key name='" + name + "'/></config>");
		return getInstance(config.getApiKey());
	}

	private void install(String content) throws ConfigurationException {
		SecretStoreService.Config config =
			read("<" + STORES_TAG + SERVICE_CLASS + ">" + content + "</" + STORES_TAG + ">");
		global().setStore(TypedConfiguration.copy(config.getStore()));
		restartService();
	}

	private static SecretStoreService service() {
		return SecretStoreService.Module.INSTANCE.getImplementationInstance();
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

	private static I18NRuntimeException failure(SecretSource source) {
		Runnable operation = source::getSecret;
		return failure(operation);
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

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		Map<String, ConfigurationDescriptor> result = new HashMap<>();
		result.put(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(Config.class));
		result.put(STORES_TAG, TypedConfiguration.getConfigurationDescriptor(SecretStoreService.Config.class));
		return result;
	}

	public static Test suite() {
		return suite(TestSecretFixtures.class, SecretStoreService.Module.INSTANCE);
	}

}
