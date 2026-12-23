/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.ConfigLoaderTestUtil;
import test.com.top_logic.basic.DeactivatedTest;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.MultiProperties;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.core.workspace.MetaConfEntry;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.tooling.ModuleLayoutConstants;
import com.top_logic.gui.config.ApplicationCustomizations;

/**
 * Test that the configuration files of the tested module for the classic UI are listed in its
 * {@link ModuleLayoutConstants#META_CONF_NAME}, and that all classes and properties named in them
 * exist.
 * 
 * <p>
 * A module that does not depend on the classic UI loads such a file only, if the application
 * contains the classic UI. If it is not present in the tested application, the classes named in the
 * file cannot be resolved, and only the reference to the file is checked.
 * </p>
 * 
 * @see MetaConfEntry#requiredConfig()
 */
@SuppressWarnings("javadoc")
@DeactivatedTest("Prevent duplicate execution: This is a test that should be run for every project. Such Tests are run via the TestAll, which explizitly calls such tests.")
public class TestClassicConfiguration extends TestCase {

	private static final Pattern CLASSIC_CONFIG = Pattern.compile(".*-classic(\\.conf)?\\.config\\.xml");

	public void testClassicConfigurationFiles() throws IOException {
		// The application root is the web application directory of the tested module.
		Path confDir = ConfigLoaderTestUtil.getApplicationRoot().toPath().resolve(ModuleLayoutConstants.CONF_PATH);
		Path metaConf = confDir.resolve(ModuleLayoutConstants.META_CONF_NAME);
		if (!Files.exists(metaConf)) {
			return;
		}

		List<MetaConfEntry> entries;
		try (InputStream in = Files.newInputStream(metaConf)) {
			entries = MetaConfEntry.readAll(in);
		}

		List<BinaryContent> configs = XMLProperties.Module.INSTANCE.config().getTypedConfigs();
		List<String> errors = new ArrayList<>();
		boolean checked = false;
		for (MetaConfEntry entry : entries) {
			String fileName = typedConfigName(entry.configName());
			if (!CLASSIC_CONFIG.matcher(fileName).matches()) {
				continue;
			}
			Path file = confDir.resolve(fileName);
			if (!Files.exists(file)) {
				errors.add("Missing configuration file: " + fileName);
				continue;
			}
			String requiredConfig = entry.requiredConfig();
			if (requiredConfig != null && !FileManager.getInstance()
				.exists(ModuleLayoutConstants.CONF_RESOURCE_PREFIX + '/' + requiredConfig)) {
				continue;
			}
			if (!isLoaded(configs, fileName)) {
				errors.add("Not loaded by the application: " + fileName);
				continue;
			}
			checked = true;
		}

		if (checked) {
			checkContents(errors, configs);
		}

		Set<String> listed =
			entries.stream().map(entry -> typedConfigName(entry.configName())).collect(Collectors.toSet());
		try (Stream<Path> files = Files.list(confDir)) {
			files.map(file -> file.getFileName().toString())
				.filter(name -> CLASSIC_CONFIG.matcher(name).matches())
				.filter(name -> !listed.contains(name))
				.forEach(name -> errors.add("Not listed in " + metaConf + ": " + name));
		}

		assertTrue(String.join("\n", errors), errors.isEmpty());
	}

	private static boolean isLoaded(List<BinaryContent> configs, String fileName) {
		String resource = ModuleLayoutConstants.CONF_RESOURCE_PREFIX + '/' + fileName;
		return configs.stream().anyMatch(config -> config.getName().endsWith(resource));
	}

	private static String typedConfigName(String configName) {
		return MultiProperties.isTypedConfigName(configName) ? configName
			: MultiProperties.typedConfigName(configName);
	}

	/**
	 * Reads the configuration of the application. The formats of the configuration resolve each class
	 * and each property named in a file.
	 * 
	 * <p>
	 * A file cannot be read on its own, because it refines configurations of other files.
	 * </p>
	 */
	private static void checkContents(List<String> errors, List<BinaryContent> configs) {
		BufferingProtocol log = new BufferingProtocol();
		try {
			InstantiationContext context = new DefaultInstantiationContext(log);
			new ConfigurationReader(context,
				Collections.singletonMap(ApplicationConfig.ROOT_TAG,
					TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class)))
						.setSources(configs)
						.setVariableExpander(AliasManager.getInstance().getExpander())
						.read();
			context.checkErrors();
			assertNotNull(ApplicationCustomizations.getInstance());
		} catch (ConfigurationException | RuntimeException ex) {
			errors.add("Invalid configuration: " + ex.getMessage() + " " + log.getErrors());
		}
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestClassicConfiguration.class, TypeIndex.Module.INSTANCE));
	}

}
