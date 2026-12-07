/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.autoconf;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import javax.xml.stream.XMLStreamException;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationOverlay;
import com.top_logic.basic.config.ConfigurationOverlayWriter;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.copy.ConfigCopier;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.FileBasedBinaryData;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ManagedClass.ServiceConfiguration;
import com.top_logic.basic.module.TypedRuntimeModule.ModuleConfiguration;
import com.top_logic.basic.xml.XMLPrettyPrinter;
import com.top_logic.gui.ThemeUtil;

/**
 * The service configurations an application stores in the autoconf folder of its top level module.
 *
 * <p>
 * Each service keeps its configuration in a file of its own, named after the service class. The
 * content of such a file is an application configuration holding a single service entry, which is
 * layered onto the configuration of the underlying configuration layers, the base configuration (see
 * {@link #readBase(File)}). The service editors store the changes of the edited configuration
 * compared to the base configuration only (see {@link #store(BasicRuntimeModule, ServiceConfiguration)}),
 * so that the settings they do not change keep following the base configuration.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class InAppServiceConfigStore {

	/** Root tag of an application configuration. */
	public static final String APPLICATION_TAG = "application";

	/** Suffix of the file holding the configuration of a single service. */
	public static final String FILE_SUFFIX = ".config.xml";

	private InAppServiceConfigStore() {
		// Only static operations.
	}

	/**
	 * The file holding the stored configuration of the service of the given module.
	 *
	 * @param module
	 *        The module of the service.
	 * @return The file, existing or not.
	 */
	public static File fileFor(BasicRuntimeModule<?> module) {
		return new File(XMLProperties.Setting.resolveAutoconfFolder(), fileName(module));
	}

	/**
	 * The name of the file holding the stored configuration of the service of the given module.
	 *
	 * @param module
	 *        The module of the service.
	 * @return The file name, see {@link #FILE_SUFFIX}.
	 */
	public static String fileName(BasicRuntimeModule<?> module) {
		return module.getImplementation().getName() + FILE_SUFFIX;
	}

	/**
	 * Reads the application configuration from the given file.
	 *
	 * <p>
	 * Aliases in the file are resolved as when the application configuration is loaded at startup.
	 * </p>
	 *
	 * @param file
	 *        The file to read.
	 * @return The stored configuration, an empty one when the file does not exist.
	 * @throws ConfigurationException
	 *         When the file cannot be parsed.
	 */
	public static ApplicationConfig.Config read(File file) throws ConfigurationException {
		if (!file.exists()) {
			return TypedConfiguration.newConfigItem(ApplicationConfig.Config.class);
		}
		InstantiationContext context = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;
		ConfigurationReader reader = new ConfigurationReader(context, descriptors());
		reader.setSource(BinaryDataFactory.createBinaryData(file));
		reader.setVariableExpander(AliasManager.getInstance().getExpander());
		return (ApplicationConfig.Config) reader.read();
	}

	/**
	 * Creates the service entry of an application configuration.
	 *
	 * @param serviceClass
	 *        The service the entry configures.
	 * @param instance
	 *        The configuration of the service.
	 * @return The entry, not yet part of an application configuration.
	 *
	 * @see com.top_logic.basic.config.ApplicationConfig.Config#getServices()
	 */
	public static ModuleConfiguration newServiceEntry(Class<? extends ManagedClass> serviceClass,
			ServiceConfiguration<?> instance) {
		ModuleConfiguration result = TypedConfiguration.newConfigItem(ModuleConfiguration.class);
		result.setServiceClass(serviceClass);
		result.setInstance(instance);
		return result;
	}

	/**
	 * Stores the given configuration of the service of the given module as overlay onto its base
	 * configuration, dropping a configuration stored before.
	 *
	 * <p>
	 * The stored file holds the changes of the given configuration compared to the configuration
	 * of the service in the base configuration (see {@link #readBase(File)}) only, see
	 * {@link ConfigurationOverlay}. Settings the given configuration does not change keep following
	 * the base configuration, also when it changes later on.
	 * </p>
	 *
	 * @param module
	 *        The module of the service.
	 * @param instance
	 *        The configuration to store.
	 * @return The written file.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the base configuration cannot be read.
	 */
	public static File store(BasicRuntimeModule<?> module, ServiceConfiguration<?> instance)
			throws IOException, ConfigurationException {
		File file = fileFor(module);
		store(file, module.getImplementation(), instance);
		return file;
	}

	/**
	 * Stores the given configuration of the given service in the given file as overlay onto its
	 * base configuration, dropping a configuration stored there before.
	 *
	 * @param file
	 *        The stored file of the service, existing or not. The base configuration is the
	 *        configuration of all configuration layers but this file, see {@link #readBase(File)}.
	 * @param serviceClass
	 *        The service the configuration belongs to.
	 * @param instance
	 *        The configuration to store.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the base configuration cannot be read.
	 *
	 * @see #store(BasicRuntimeModule, ServiceConfiguration)
	 */
	public static void store(File file, Class<? extends ManagedClass> serviceClass, ServiceConfiguration<?> instance)
			throws IOException, ConfigurationException {
		ApplicationConfig.Config base = TypedConfiguration.newConfigItem(ApplicationConfig.Config.class);
		ApplicationConfig.Config edited = TypedConfiguration.newConfigItem(ApplicationConfig.Config.class);
		ModuleConfiguration baseEntry = readBase(file).getServices().get(serviceClass);
		ModuleConfiguration editedEntry;
		if (baseEntry == null) {
			editedEntry = newServiceEntry(serviceClass, instance);
		} else {
			base.getServices().put(serviceClass, ConfigCopier.copy(baseEntry));
			editedEntry = ConfigCopier.copy(baseEntry);
			editedEntry.setInstance(instance);
		}
		edited.getServices().put(serviceClass, editedEntry);

		writeOverlay(file, ConfigurationOverlay.create(base, edited));
	}

	/**
	 * Writes the given overlay of an application configuration to the given file, creating the
	 * folder of the file when it does not exist.
	 *
	 * @param file
	 *        The file to write.
	 * @param overlay
	 *        The changes of an application configuration compared to its base configuration.
	 * @throws IOException
	 *         When the file cannot be written.
	 */
	public static void writeOverlay(File file, ConfigurationOverlay overlay) throws IOException {
		FileUtilities.enforceDirectory(file.getParentFile());
		FileUtilities.writeStringToFile(toXml(APPLICATION_TAG, overlay), file, StringServices.UTF8);
	}

	/**
	 * Serializes the given overlay in the format of a stored file.
	 *
	 * @param rootTag
	 *        The tag name of the root element, {@link #APPLICATION_TAG} for a stored file.
	 * @param overlay
	 *        The changes of a configuration compared to its base configuration.
	 * @return The pretty printed XML.
	 *
	 * @see #writeOverlay(File, ConfigurationOverlay)
	 */
	public static String toXml(String rootTag, ConfigurationOverlay overlay) {
		String raw;
		try (StringWriter buffer = new StringWriter()) {
			try (ConfigurationOverlayWriter writer = new ConfigurationOverlayWriter(buffer)) {
				writer.writeOverlay(rootTag, overlay);
			}
			raw = buffer.toString();
		} catch (IOException | XMLStreamException ex) {
			throw new RuntimeException("Cannot serialize configuration.", ex);
		}
		return TypedConfiguration.prettyPrint(raw, printerConfig());
	}

	/**
	 * The application configuration of the configuration layers without the given stored file.
	 *
	 * <p>
	 * This is the base configuration the stored file is layered onto. A layer whose resource no
	 * longer exists, e.g. a file of the autoconf folder deleted after startup, contributes nothing.
	 * </p>
	 *
	 * @param storedFile
	 *        The stored file to leave out, existing or not.
	 * @return The application configuration of all other configuration layers.
	 * @throws ConfigurationException
	 *         When the configuration layers cannot be read.
	 */
	public static ApplicationConfig.Config readBase(File storedFile) throws ConfigurationException {
		List<BinaryContent> layers = new ArrayList<>();
		for (BinaryContent layer : XMLProperties.Module.INSTANCE.config().getTypedConfigs()) {
			if (exists(layer) && !isFile(layer, storedFile)) {
				layers.add(layer);
			}
		}
		ConfigurationReader reader =
			new ConfigurationReader(new DefaultInstantiationContext(new BufferingProtocol()), descriptors());
		return (ApplicationConfig.Config) reader.setSources(layers)
			.setVariableExpander(AliasManager.getInstance().getExpander())
			.read();
	}

	/**
	 * The application configuration that results from reading the given stored file onto the
	 * given base configuration.
	 *
	 * <p>
	 * This is the configuration in effect once the stored file is applied, see
	 * {@link #readBase(File)} for the base configuration.
	 * </p>
	 *
	 * @param base
	 *        The base configuration of the file. It is not modified.
	 * @param storedFile
	 *        The stored file, existing or not.
	 * @return The configuration of the base configuration and the file, a copy of the base
	 *         configuration when the file does not exist.
	 * @throws ConfigurationException
	 *         When the file cannot be parsed.
	 */
	public static ApplicationConfig.Config readOnto(ApplicationConfig.Config base, File storedFile)
			throws ConfigurationException {
		if (!storedFile.exists()) {
			return ConfigCopier.copy(base);
		}
		InstantiationContext context = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;
		ConfigurationReader reader = new ConfigurationReader(context, descriptors());
		reader.setBaseConfig(base);
		reader.setSource(BinaryDataFactory.createBinaryData(storedFile));
		reader.setVariableExpander(AliasManager.getInstance().getExpander());
		return (ApplicationConfig.Config) reader.read();
	}

	/**
	 * Whether the resource of the given configuration layer exists.
	 *
	 * <p>
	 * The configuration layers are determined at startup. A file of the autoconf folder may be
	 * deleted afterwards, but stays in the list of layers. A layer that is neither a file nor a
	 * {@link FileManager} resource is assumed to exist.
	 * </p>
	 */
	private static boolean exists(BinaryContent layer) {
		if (layer instanceof FileBasedBinaryData data) {
			return data.getFile().exists();
		}
		String name = layer.getName();
		if (isResourceName(name)) {
			return FileManager.getInstance().exists(name);
		}
		return true;
	}

	/**
	 * Whether the given configuration layer is the given file.
	 *
	 * <p>
	 * A layer of the external autoconf folder is a file. A layer of the web application, e.g. a file
	 * of the autoconf folder of the application module, is a {@link FileManager} resource. Such a
	 * resource is the given file when the file is the resource in the
	 * {@link FileManager#getTopLevelWebapp() web application folder of the application module}:
	 * once the file is written, it is the resource the {@link FileManager} resolves, also when a
	 * lower module provides a resource of the same name.
	 * </p>
	 */
	private static boolean isFile(BinaryContent layer, File storedFile) {
		File layerFile;
		if (layer instanceof FileBasedBinaryData data) {
			layerFile = data.getFile();
		} else {
			layerFile = topLevelFile(layer.getName());
			if (layerFile == null) {
				return false;
			}
		}
		try {
			return layerFile.getCanonicalFile().equals(storedFile.getCanonicalFile());
		} catch (IOException ex) {
			return layerFile.getAbsoluteFile().equals(storedFile.getAbsoluteFile());
		}
	}

	/**
	 * The file of the given web application resource in the
	 * {@link FileManager#getTopLevelWebapp() web application folder of the application module},
	 * <code>null</code> when the name is no web application resource.
	 */
	private static File topLevelFile(String resourceName) {
		if (!isResourceName(resourceName)) {
			return null;
		}
		return FileManager.getInstance().getTopLevelWebapp().resolve(resourceName.substring(1)).toFile();
	}

	/**
	 * Whether the given name of a configuration layer is the name of a web application resource.
	 */
	private static boolean isResourceName(String name) {
		return name != null && name.startsWith("/");
	}

	private static Map<String, ConfigurationDescriptor> descriptors() {
		return Collections.singletonMap(APPLICATION_TAG,
			TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class));
	}

	private static XMLPrettyPrinter.Config printerConfig() {
		return ThemeUtil.THEME_PRINTER_CONFIG;
	}

}
