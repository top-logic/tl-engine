/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.admin.component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.MultiFileManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.I18NConstants;
import com.top_logic.basic.config.constraint.impl.NonNegative;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.tooling.ModuleLayoutConstants;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.util.autoconf.InAppServiceConfigStore;
import com.top_logic.util.autoconf.ServiceConfigurationCheck;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the service configuration operations of {@link TLServiceUtils}.
 *
 * <p>
 * The test redirects the autoconf folder to a temporary directory through the system property
 * {@link XMLProperties.Setting#AUTO_CONF}, so that no configuration is written to the source tree.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TestTLServiceUtilsConfiguration extends BasicTestCase {

	/**
	 * Service with a configuration to edit.
	 */
	public static class ConfiguredService extends ManagedClass {

		/** One of the reasons the {@link Module} refuses a configuration with. */
		static final ResKey REFUSAL = I18NConstants.POSITIVE_VALUE_EXPECTED;

		/**
		 * Configuration of {@link ConfiguredService}.
		 */
		public interface Config<I extends ConfiguredService> extends ServiceConfiguration<I> {

			/** Configuration name of {@link #getCount()}. */
			String COUNT = "count";

			/**
			 * An example value.
			 */
			@Name(COUNT)
			@IntDefault(1)
			@Constraint(NonNegative.class)
			int getCount();

			/**
			 * @see #getCount()
			 */
			void setCount(int value);

		}

		/**
		 * Creates a {@link ConfiguredService} from configuration.
		 */
		public ConfiguredService(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		/**
		 * Creates a {@link ConfiguredService} started by the test.
		 */
		ConfiguredService() {
			super();
		}

		/**
		 * Module of {@link ConfiguredService}, refusing a {@link Config#getCount()} of zero.
		 */
		public static final class Module extends TestModule<ConfiguredService> implements ServiceConfigurationCheck {

			/** Singleton {@link Module} instance. */
			public static final Module INSTANCE = new Module();

			private Module() {
				super(ConfiguredService.class);
			}

			@Override
			protected ConfiguredService newImplementationInstance() throws ModuleException {
				return new ConfiguredService();
			}

			@Override
			public List<ResKey> getConfigurationProblems(ServiceConfiguration<?> config) {
				return ((Config<?>) config).getCount() == 0
					? List.of(REFUSAL, I18NConstants.MUST_NOT_BE_EMPTY__PROPERTY.fill(Config.COUNT))
					: List.of();
			}
		}

	}

	/**
	 * Service with a keyed list in its configuration, configured in a base configuration layer.
	 */
	public static class ListService extends ManagedClass {

		/**
		 * Configuration of {@link ListService}.
		 */
		public interface Config<I extends ListService> extends ServiceConfiguration<I> {

			/** Configuration name of {@link #getEntries()}. */
			String ENTRIES = "entries";

			/**
			 * Entries identified by their name.
			 */
			@Name(ENTRIES)
			@Key(Entry.NAME)
			@EntryTag(Entry.TAG)
			List<Entry> getEntries();

		}

		/**
		 * An entry of {@link Config#getEntries()}.
		 */
		public interface Entry extends ConfigurationItem {

			/** Tag of an entry. */
			String TAG = "entry";

			/** Configuration name of {@link #getName()}. */
			String NAME = "name";

			/** Configuration name of {@link #getValue()}. */
			String VALUE = "value";

			/** Configuration name of {@link #getLabel()}. */
			String LABEL = "label";

			/**
			 * The key of the entry.
			 */
			@Name(NAME)
			@Mandatory
			String getName();

			/**
			 * @see #getName()
			 */
			void setName(String value);

			/**
			 * An example value.
			 */
			@Name(VALUE)
			String getValue();

			/**
			 * @see #getValue()
			 */
			void setValue(String value);

			/**
			 * Another example value.
			 */
			@Name(LABEL)
			String getLabel();

		}

		/**
		 * Creates a {@link ListService} from configuration.
		 */
		public ListService(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		/**
		 * Module of {@link ListService}.
		 */
		public static final class Module extends TestModule<ListService> {

			/** Singleton {@link Module} instance. */
			public static final Module INSTANCE = new Module();

			private Module() {
				super(ListService.class);
			}

			@Override
			protected ListService newImplementationInstance() throws ModuleException {
				throw new UnsupportedOperationException("Test module is not started.");
			}
		}

	}

	/**
	 * Service whose configuration must not be edited in the application.
	 */
	@InApp(false)
	public static class FixedService extends ManagedClass {

		/**
		 * Module of {@link FixedService}.
		 */
		public static final class Module extends TestModule<FixedService> {

			/** Singleton {@link Module} instance. */
			public static final Module INSTANCE = new Module();

			private Module() {
				super(FixedService.class);
			}

			@Override
			protected FixedService newImplementationInstance() throws ModuleException {
				throw new UnsupportedOperationException("Test module is not started.");
			}
		}

	}

	/**
	 * Service whose module creates it without a configuration.
	 */
	public static class PlainService extends ManagedClass {

		/**
		 * Creates a {@link PlainService}, there is no configuration constructor.
		 */
		protected PlainService() {
			super();
		}

		/**
		 * Module of {@link PlainService}.
		 */
		public static final class Module extends BasicRuntimeModule<PlainService> {

			/** Singleton {@link Module} instance. */
			public static final Module INSTANCE = new Module();

			private Module() {
				super();
			}

			@Override
			public Collection<? extends Class<? extends BasicRuntimeModule<?>>> getDependencies() {
				return NO_DEPENDENCIES;
			}

			@Override
			public Class<PlainService> getImplementation() {
				return PlainService.class;
			}

			@Override
			protected PlainService newImplementationInstance() throws ModuleException {
				return new PlainService();
			}
		}

	}

	/**
	 * Module of a test service created from its service configuration.
	 */
	abstract static class TestModule<M extends ManagedClass> extends TypedRuntimeModule<M> {

		private final Class<M> _implementation;

		TestModule(Class<M> implementation) {
			_implementation = implementation;
		}

		@Override
		public Collection<? extends Class<? extends BasicRuntimeModule<?>>> getDependencies() {
			return NO_DEPENDENCIES;
		}

		@Override
		public Class<M> getImplementation() {
			return _implementation;
		}
	}

	private File _autoconf;

	private String _formerAutoconf;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_autoconf = BasicTestCase.createNamedTestFile("autoconf");
		FileUtilities.deleteR(_autoconf);
		FileUtilities.enforceDirectory(_autoconf);

		_formerAutoconf = System.getProperty(XMLProperties.Setting.AUTO_CONF);
		System.setProperty(XMLProperties.Setting.AUTO_CONF, _autoconf.getAbsolutePath());
		TLServiceUtils.reloadConfigurations();
		ConfiguredService.Module.INSTANCE.discardConfigurationBaseline();

		assertEquals("Autoconf folder not redirected, test would write to the application.",
			_autoconf.getAbsoluteFile(), XMLProperties.Setting.resolveAutoconfFolder().getAbsoluteFile());
	}

	@Override
	protected void tearDown() throws Exception {
		if (ConfiguredService.Module.INSTANCE.isActive()) {
			ModuleUtil.INSTANCE.shutDown(ConfiguredService.Module.INSTANCE);
		}
		FileUtilities.deleteR(_autoconf);
		if (_formerAutoconf == null) {
			System.clearProperty(XMLProperties.Setting.AUTO_CONF);
		} else {
			System.setProperty(XMLProperties.Setting.AUTO_CONF, _formerAutoconf);
		}
		TLServiceUtils.reloadConfigurations();
		super.tearDown();
	}

	/**
	 * A service configured with another configuration interface than a service configuration has
	 * no service configuration, which is no error.
	 */
	public void testServiceWithoutServiceConfiguration() throws ConfigurationException {
		assertFalse(ApplicationConfig.getInstance().hasServiceConfiguration(ApplicationConfig.class));
		assertFalse(TLServiceUtils.hasServiceConfiguration(ApplicationConfig.Module.INSTANCE));
		assertNull(TLServiceUtils.getServiceConfiguration(ApplicationConfig.Module.INSTANCE));
	}

	/**
	 * A service whose module creates it itself has no service configuration, also when it cannot
	 * be created from a configuration at all, which is no error.
	 */
	public void testServiceCreatedByModule() {
		assertFalse(TLServiceUtils.hasServiceConfiguration(PlainService.Module.INSTANCE));
		assertNull(TLServiceUtils.getServiceConfiguration(PlainService.Module.INSTANCE));
	}

	/**
	 * Storing and resetting a configuration changes the effective configuration; the module reports
	 * a change only while the stored configuration differs from the one it was started with.
	 */
	public void testStoreAndReset() throws ModuleException {
		ConfiguredService.Module module = startedModule();
		assertTrue(TLServiceUtils.hasServiceConfiguration(module));
		assertTrue(TLServiceUtils.isInAppEditable(module));
		assertFalse(TLServiceUtils.hasInAppConfiguration(module));
		assertFalse("Nothing to reset.", TLServiceUtils.resetServiceConfiguration(module));
		assertFalse(module.isConfigurationChanged());

		ConfiguredService.Config<?> config = editableConfig(module);
		assertEquals(1, config.getCount());
		config.setCount(42);
		assertEquals("Editing the copy does not change the effective configuration.", 1, effectiveCount(module));

		TLServiceUtils.storeServiceConfiguration(module, config);
		assertTrue(TLServiceUtils.hasInAppConfiguration(module));
		assertTrue(storedFile(module).exists());
		assertEquals(42, effectiveCount(module));
		assertTrue(module.isConfigurationChanged());

		assertTrue(TLServiceUtils.resetServiceConfiguration(module));
		assertFalse(TLServiceUtils.hasInAppConfiguration(module));
		assertEquals(1, effectiveCount(module));
		assertFalse("Back to the state the service was started with.", module.isConfigurationChanged());
		assertFalse("Nothing to discard.", TLServiceUtils.discardConfigurationChanges(module));
	}

	/**
	 * Discarding the changes of a service started without stored configuration removes the stored
	 * configuration.
	 */
	public void testDiscardToAbsent() throws ModuleException {
		ConfiguredService.Module module = startedModule();
		storeCount(module, 42);
		storeCount(module, 43);
		assertTrue(module.isConfigurationChanged());

		assertTrue(TLServiceUtils.discardConfigurationChanges(module));
		assertFalse(storedFile(module).exists());
		assertEquals(1, effectiveCount(module));
		assertFalse(module.isConfigurationChanged());
		assertNull(module.getConfigurationBaseline());
		assertFalse("Nothing left to discard.", TLServiceUtils.discardConfigurationChanges(module));
	}

	/**
	 * Discarding the changes of a service started with a stored configuration restores that
	 * configuration; a restart drops the baseline.
	 */
	public void testDiscardToContent() throws Exception {
		ConfiguredService.Module module = startedModule();
		storeCount(module, 5);
		assertTrue(module.isConfigurationChanged());

		ModuleUtil.INSTANCE.restart(module, null);
		assertNull("Restart applies the stored configuration.", module.getConfigurationBaseline());
		assertFalse(module.isConfigurationChanged());
		byte[] startContent = Files.readAllBytes(storedFile(module).toPath());

		storeCount(module, 42);
		assertTrue(module.isConfigurationChanged());
		assertTrue(TLServiceUtils.resetServiceConfiguration(module));
		assertTrue("Reset removes the configuration the service was started with.",
			module.isConfigurationChanged());

		assertTrue(TLServiceUtils.discardConfigurationChanges(module));
		assertTrue(Arrays.equals(startContent, Files.readAllBytes(storedFile(module).toPath())));
		assertEquals(5, effectiveCount(module));
		assertFalse(module.isConfigurationChanged());
	}

	/**
	 * Storing the configuration a service was started with is no change, even though a stored
	 * configuration did not exist before; a different value is a change, and discarding removes the
	 * stored configuration again.
	 */
	public void testStoreUnchangedValues() throws ModuleException {
		ConfiguredService.Module module = startedModule();
		assertFalse(storedFile(module).exists());

		storeCount(module, 1);
		assertTrue(storedFile(module).exists());
		assertFalse("The stored values are the ones in use.", module.isConfigurationChanged());

		storeCount(module, 2);
		assertTrue(module.isConfigurationChanged());

		assertTrue(TLServiceUtils.discardConfigurationChanges(module));
		assertFalse(storedFile(module).exists());
		assertFalse(module.isConfigurationChanged());
	}

	/**
	 * A configuration violating its constraints is not stored.
	 */
	public void testStoreInvalid() {
		ConfiguredService.Module module = ConfiguredService.Module.INSTANCE;
		ConfiguredService.Config<?> config = editableConfig(module);
		config.setCount(-1);

		try {
			TLServiceUtils.storeServiceConfiguration(module, config);
			fail("Constraint violation not detected.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertFalse(TLServiceUtils.hasInAppConfiguration(module));
		assertEquals(1, effectiveCount(module));
		assertFalse("A failed store is no change.", module.isConfigurationChanged());
	}

	/**
	 * A configuration the service refuses is not stored and is no change, whether the service is
	 * running or not; the message names every reason. A configuration it accepts is stored.
	 */
	public void testStoreRefusedByService() throws ModuleException {
		ConfiguredService.Module module = ConfiguredService.Module.INSTANCE;
		assertFalse(module.isActive());
		assertRefused(module);
		ModuleUtil.INSTANCE.startUp(module);
		assertRefused(module);

		storeCount(module, 2);
		assertTrue(TLServiceUtils.hasInAppConfiguration(module));
		assertEquals(2, effectiveCount(module));
		assertTrue(module.isConfigurationChanged());

		try {
			storeCount(module, 0);
			fail("Configuration refused by the service was stored.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertEquals("The configuration stored before is kept.", 2, effectiveCount(module));
	}

	private static void assertRefused(ConfiguredService.Module module) {
		try {
			storeCount(module, 0);
			fail("Configuration refused by the service was stored.");
		} catch (TopLogicException ex) {
			List<ResKey> reasons = module.getConfigurationProblems(zeroCount(module));
			ResKey message = ex.getErrorKey();
			assertEquals(com.top_logic.basic.I18NConstants.JOIN__A_B.fill(reasons.get(0), reasons.get(1)),
				message.arguments()[1]);
		}
		assertFalse(storedFile(module).exists());
		assertEquals(1, effectiveCount(module));
		assertNull(module.getConfigurationBaseline());
		assertFalse("A refused configuration is no change.", module.isConfigurationChanged());
	}

	private static ConfiguredService.Config<?> zeroCount(ConfiguredService.Module module) {
		ConfiguredService.Config<?> config = editableConfig(module);
		config.setCount(0);
		return config;
	}

	/**
	 * The stored configuration holds the changes compared to the configuration of the underlying
	 * layers only: entries added later to the underlying layers take effect, an entry removed in
	 * the editor stays removed, and resetting returns to the underlying configuration.
	 */
	public void testStoreOverlay() throws Exception {
		ListService.Module module = ListService.Module.INSTANCE;
		writeBase(baseEntry("a", "a1") + baseEntry("b", "b1") + baseEntry("c", "c1"));
		assertEquals(Arrays.asList("a", "b", "c"), names(listConfig(module)));

		ListService.Config<?> config = listConfig(module);
		List<ListService.Entry> entries = config.getEntries();
		entry(entries, "a").setValue("a2");
		entries.remove(entry(entries, "b"));
		ListService.Entry added = TypedConfiguration.newConfigItem(ListService.Entry.class);
		added.setName("d");
		added.setValue("d1");
		entries.add(added);
		TLServiceUtils.storeServiceConfiguration(module, config);

		String stored = FileUtilities.readFileToString(storedFile(module));
		assertFalse(stored, stored.contains("override"));
		assertFalse("Unchanged entry is not stored: " + stored, stored.contains("\"c\""));
		assertFalse("Unchanged property is not stored: " + stored, stored.contains(ListService.Entry.LABEL));
		assertTrue(stored, stored.contains("operation=\"remove\""));
		assertTrue(stored, stored.contains("value=\"a2\""));
		assertTrue(stored, stored.contains("value=\"d1\""));
		assertEquals(Arrays.asList("a", "c", "d"), names(listConfig(module)));
		assertEquals("a2", entry(listConfig(module).getEntries(), "a").getValue());
		assertEquals("Unchanged property keeps following the underlying layers.", "label-a",
			entry(listConfig(module).getEntries(), "a").getLabel());

		// A later change of the underlying layers.
		writeBase(baseEntry("a", "a1") + baseEntry("b", "b1") + baseEntry("c", "c1") + baseEntry("e", "e1"));
		List<ListService.Entry> effective = listConfig(module).getEntries();
		assertEquals(Arrays.asList("a", "c", "e", "d"), names(listConfig(module)));
		assertEquals("a2", entry(effective, "a").getValue());

		assertTrue(TLServiceUtils.resetServiceConfiguration(module));
		assertEquals(Arrays.asList("a", "b", "c", "e"), names(listConfig(module)));
		assertEquals("a1", entry(listConfig(module).getEntries(), "a").getValue());
	}

	/**
	 * A configuration stored in the autoconf folder of the application module, where it is a
	 * resource of the web application and no file of an external autoconf folder, is not part of
	 * its own base configuration: an entry it added is stored again as added entry when it is
	 * changed later on.
	 */
	public void testStoreInApplicationModule() throws Exception {
		inApplicationModule(webappAutoconf -> {
			ListService.Module module = ListService.Module.INSTANCE;
			writeBase(webappAutoconf, baseEntry("a", "a1"));

			ListService.Config<?> config = listConfig(module);
			ListService.Entry added = TypedConfiguration.newConfigItem(ListService.Entry.class);
			added.setName("d");
			added.setValue("d1");
			config.getEntries().add(added);
			TLServiceUtils.storeServiceConfiguration(module, config);
			assertEquals(Arrays.asList("a", "d"), names(listConfig(module)));

			ListService.Config<?> changed = listConfig(module);
			entry(changed.getEntries(), "d").setValue("d2");
			TLServiceUtils.storeServiceConfiguration(module, changed);

			String stored = FileUtilities.readFileToString(storedFile(module));
			assertTrue("The entry is not in the base configuration, it is added: " + stored,
				Pattern.compile("name=\"d\"\\s+config:operation=\"addOrUpdate\"").matcher(stored).find());
			assertEquals(Arrays.asList("a", "d"), names(listConfig(module)));
			assertEquals("d2", entry(listConfig(module).getEntries(), "d").getValue());
		});
	}

	/**
	 * A file of the external autoconf folder that is deleted after the configuration layers have
	 * been determined contributes nothing to the base configuration, storing still works.
	 */
	public void testStoreWithDeletedLayerFile() throws Exception {
		ListService.Module module = ListService.Module.INSTANCE;
		writeBase(baseEntry("a", "a1"));
		assertStoreWithDeletedLayer(module, _autoconf);
	}

	/**
	 * A configuration resource of the autoconf folder of the application module that is deleted
	 * after the configuration layers have been determined contributes nothing to the base
	 * configuration, storing still works.
	 */
	public void testStoreWithDeletedLayerResource() throws Exception {
		inApplicationModule(webappAutoconf -> {
			ListService.Module module = ListService.Module.INSTANCE;
			writeBase(webappAutoconf, baseEntry("a", "a1"));
			assertStoreWithDeletedLayer(module, webappAutoconf);
		});
	}

	private static void assertStoreWithDeletedLayer(ListService.Module module, File autoconf) throws IOException {
		File vanished = new File(autoconf, "1-vanished" + InAppServiceConfigStore.FILE_SUFFIX);
		FileUtilities.writeStringToFile(
			"<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n<application/>\n", vanished, StringServices.UTF8);
		TLServiceUtils.reloadConfigurations();
		assertTrue(vanished.delete());

		ListService.Config<?> config = listConfig(module);
		entry(config.getEntries(), "a").setValue("a2");
		TLServiceUtils.storeServiceConfiguration(module, config);

		String stored = FileUtilities.readFileToString(storedFile(module));
		assertTrue(stored, stored.contains("value=\"a2\""));
		assertFalse("The base entry is changed, not added: " + stored, stored.contains("operation=\"add"));
		assertEquals("a2", entry(listConfig(module).getEntries(), "a").getValue());
	}

	/**
	 * Runs the given test with an application module whose web application folder has an autoconf
	 * folder and no external autoconf folder.
	 */
	private void inApplicationModule(AutoconfTest test) throws Exception {
		FileManager formerFileManager = FileManager.getInstance();
		File webapp = BasicTestCase.createNamedTestFile("webapp");
		FileUtilities.deleteR(webapp);
		File webappAutoconf = new File(webapp, ModuleLayoutConstants.AUTOCONF_PATH);
		FileUtilities.enforceDirectory(webappAutoconf);
		List<Path> paths = new ArrayList<>();
		paths.add(webapp.toPath());
		paths.addAll(formerFileManager.getPaths());
		FileManager.setInstance(MultiFileManager.createMultiFileManager(paths, webapp.toPath()));
		System.clearProperty(XMLProperties.Setting.AUTO_CONF);
		try {
			TLServiceUtils.reloadConfigurations();
			assertEquals(webappAutoconf.getAbsoluteFile(),
				XMLProperties.Setting.resolveAutoconfFolder().getAbsoluteFile());
			test.run(webappAutoconf);
		} finally {
			System.setProperty(XMLProperties.Setting.AUTO_CONF, _autoconf.getAbsolutePath());
			FileManager.setInstance(formerFileManager);
			FileUtilities.deleteR(webapp);
			TLServiceUtils.reloadConfigurations();
		}
	}

	/**
	 * A test operating on an autoconf folder.
	 */
	private interface AutoconfTest {

		/**
		 * Runs the test.
		 *
		 * @param autoconf
		 *        The autoconf folder of the application module.
		 */
		void run(File autoconf) throws Exception;

	}

	private void writeBase(String entries) throws IOException {
		writeBase(_autoconf, entries);
	}

	private static void writeBase(File autoconf, String entries) throws IOException {
		String content = "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n"
			+ "<application xmlns:config=\"http://www.top-logic.com/ns/config/6.0\">\n"
			+ "	<services>\n"
			+ "		<config service-class=\"" + ListService.class.getName() + "\">\n"
			+ "			<instance class=\"" + ListService.class.getName() + "\">\n"
			+ "				<" + ListService.Config.ENTRIES + ">\n"
			+ entries
			+ "				</" + ListService.Config.ENTRIES + ">\n"
			+ "			</instance>\n"
			+ "		</config>\n"
			+ "	</services>\n"
			+ "</application>\n";
		// Sorts before the stored file, so that it is read as one of the underlying layers.
		FileUtilities.writeStringToFile(content, new File(autoconf, "0-base" + InAppServiceConfigStore.FILE_SUFFIX),
			StringServices.UTF8);
		TLServiceUtils.reloadConfigurations();
	}

	private static String baseEntry(String name, String value) {
		return "					<" + ListService.Entry.TAG + " " + ListService.Entry.NAME + "=\"" + name + "\" "
			+ ListService.Entry.VALUE + "=\"" + value + "\" " + ListService.Entry.LABEL + "=\"label-" + name
			+ "\"/>\n";
	}

	private static ListService.Config<?> listConfig(ListService.Module module) {
		return (ListService.Config<?>) TLServiceUtils.getServiceConfiguration(module);
	}

	private static ListService.Entry entry(List<ListService.Entry> entries, String name) {
		for (ListService.Entry entry : entries) {
			if (name.equals(entry.getName())) {
				return entry;
			}
		}
		throw new AssertionError("No entry '" + name + "'.");
	}

	private static List<String> names(ListService.Config<?> config) {
		List<String> result = new ArrayList<>();
		for (ListService.Entry entry : config.getEntries()) {
			result.add(entry.getName());
		}
		return result;
	}

	/**
	 * A service annotated with {@link InApp} <code>false</code> is not editable.
	 */
	public void testNotInAppEditable() {
		assertFalse(TLServiceUtils.isInAppEditable(FixedService.Module.INSTANCE));
	}

	private static ConfiguredService.Module startedModule() throws ModuleException {
		ConfiguredService.Module module = ConfiguredService.Module.INSTANCE;
		ModuleUtil.INSTANCE.startUp(module);
		return module;
	}

	private static void storeCount(ConfiguredService.Module module, int count) {
		ConfiguredService.Config<?> config = editableConfig(module);
		config.setCount(count);
		TLServiceUtils.storeServiceConfiguration(module, config);
	}

	private static File storedFile(BasicRuntimeModule<?> module) {
		return InAppServiceConfigStore.fileFor(module);
	}

	private static ConfiguredService.Config<?> editableConfig(ConfiguredService.Module module) {
		return (ConfiguredService.Config<?>) TLServiceUtils.getServiceConfiguration(module);
	}

	private static int effectiveCount(ConfiguredService.Module module) {
		return editableConfig(module).getCount();
	}

	/**
	 * Tests of this suite.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(new TestSuite(TestTLServiceUtilsConfiguration.class));
	}

}
