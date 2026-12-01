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
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.stream.XMLStreamException;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationOverlay;
import com.top_logic.basic.config.ConfigurationOverlayWriter;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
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
 * so that the settings they do not change keep following the base configuration. An entry written
 * as an override (see {@link #OVERRIDE_SERVICE}) replaces the whole service configuration of the
 * base configuration instead.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class InAppServiceConfigStore {

	/** Root tag of an application configuration. */
	public static final String APPLICATION_TAG = "application";

	/** Suffix of the file holding the configuration of a single service. */
	public static final String FILE_SUFFIX = ".config.xml";

	/**
	 * The configuration types written completely and marked with the override attribute when a
	 * service entry replaces the configuration of the underlying layers.
	 */
	public static final Set<Class<?>> OVERRIDE_SERVICE = Collections.singleton(ModuleConfiguration.class);

	/** No configuration type is replaced, every item is layered onto the underlying layers. */
	public static final Set<Class<?>> LAYER_ONTO_BASE = Collections.emptySet();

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
	 * Serializes the given configuration.
	 *
	 * @param rootTag
	 *        The tag name of the root element.
	 * @param config
	 *        The configuration to serialize.
	 * @param overrideTypes
	 *        The configuration types to mark with the override attribute, see
	 *        {@link #OVERRIDE_SERVICE} and {@link #LAYER_ONTO_BASE}.
	 * @return The pretty printed XML.
	 */
	public static String toXml(String rootTag, ConfigurationItem config, Set<Class<?>> overrideTypes) {
		return toXml(rootTag, config, overrideTypes, Collections.emptySet());
	}

	/**
	 * Serializes the given configuration, marking the entries of the given types as replacing the
	 * entry of the same key of the underlying configuration layers.
	 *
	 * @param rootTag
	 *        The tag name of the root element.
	 * @param config
	 *        The configuration to serialize.
	 * @param overrideTypes
	 *        The configuration types to mark with the override attribute, see
	 *        {@link #OVERRIDE_SERVICE} and {@link #LAYER_ONTO_BASE}.
	 * @param replacedEntryTypes
	 *        The configuration types whose entries replace the entry of the same key of the
	 *        underlying configuration layers instead of being merged into it, see
	 *        {@link ConfigurationOverlayWriter#setReplacedTypes(Collection)}.
	 * @return The pretty printed XML.
	 */
	public static String toXml(String rootTag, ConfigurationItem config, Set<Class<?>> overrideTypes,
			Set<Class<?>> replacedEntryTypes) {
		return toXml(rootTag, config, overrideTypes, replacedEntryTypes, Collections.emptyMap());
	}

	/**
	 * Serializes the given configuration, marking the entries of the given types as replacing the
	 * entry of the same key of the underlying configuration layers and removing the entries of the
	 * given keys from them.
	 *
	 * @param rootTag
	 *        The tag name of the root element.
	 * @param config
	 *        The configuration to serialize.
	 * @param overrideTypes
	 *        The configuration types to mark with the override attribute, see
	 *        {@link #OVERRIDE_SERVICE} and {@link #LAYER_ONTO_BASE}.
	 * @param replacedEntryTypes
	 *        The configuration types whose entries replace the entry of the same key of the
	 *        underlying configuration layers, see
	 *        {@link #toXml(String, ConfigurationItem, Set, Set)}.
	 * @param removedEntries
	 *        The keys of the entries to remove from the underlying configuration layers, by the
	 *        keyed list they are removed from, see
	 *        {@link ConfigurationOverlayWriter#setRemovedEntries(Map)}.
	 * @return The pretty printed XML.
	 */
	public static String toXml(String rootTag, ConfigurationItem config, Set<Class<?>> overrideTypes,
			Set<Class<?>> replacedEntryTypes, Map<PropertyDescriptor, ? extends Collection<?>> removedEntries) {
		String raw;
		try (StringWriter buffer = new StringWriter()) {
			try (ConfigurationOverlayWriter writer = new ConfigurationOverlayWriter(buffer)) {
				writer.setReplacedTypes(union(overrideTypes, replacedEntryTypes));
				writer.setRemovedEntries(removedEntries);
				TypedConfiguration.serialize(rootTag, config, writer);
			}
			raw = buffer.toString();
		} catch (IOException | XMLStreamException ex) {
			throw new RuntimeException("Cannot serialize configuration.", ex);
		}
		return TypedConfiguration.prettyPrint(raw, printerConfig());
	}

	/**
	 * Writes the given application configuration to the given file, creating the folder of the file
	 * when it does not exist.
	 *
	 * @param file
	 *        The file to write.
	 * @param config
	 *        The configuration to store.
	 * @param overrideTypes
	 *        The configuration types to mark with the override attribute, see
	 *        {@link #OVERRIDE_SERVICE} and {@link #LAYER_ONTO_BASE}.
	 * @throws IOException
	 *         When the file cannot be written.
	 */
	public static void write(File file, ApplicationConfig.Config config, Set<Class<?>> overrideTypes)
			throws IOException {
		write(file, config, overrideTypes, Collections.emptySet());
	}

	/**
	 * Writes the given application configuration to the given file, creating the folder of the file
	 * when it does not exist, and marking the entries of the given types as replacing the entry of
	 * the same key of the underlying configuration layers.
	 *
	 * @param file
	 *        The file to write.
	 * @param config
	 *        The configuration to store.
	 * @param overrideTypes
	 *        The configuration types to mark with the override attribute, see
	 *        {@link #OVERRIDE_SERVICE} and {@link #LAYER_ONTO_BASE}.
	 * @param replacedEntryTypes
	 *        The configuration types whose entries replace the entry of the same key of the
	 *        underlying configuration layers, see
	 *        {@link #toXml(String, ConfigurationItem, Set, Set)}.
	 * @throws IOException
	 *         When the file cannot be written.
	 */
	public static void write(File file, ApplicationConfig.Config config, Set<Class<?>> overrideTypes,
			Set<Class<?>> replacedEntryTypes) throws IOException {
		write(file, config, overrideTypes, replacedEntryTypes, Collections.emptyMap());
	}

	/**
	 * Writes the given application configuration to the given file, creating the folder of the file
	 * when it does not exist, marking the entries of the given types as replacing the entry of the
	 * same key of the underlying configuration layers and removing the entries of the given keys
	 * from them.
	 *
	 * @param file
	 *        The file to write.
	 * @param config
	 *        The configuration to store.
	 * @param overrideTypes
	 *        The configuration types to mark with the override attribute, see
	 *        {@link #OVERRIDE_SERVICE} and {@link #LAYER_ONTO_BASE}.
	 * @param replacedEntryTypes
	 *        The configuration types whose entries replace the entry of the same key of the
	 *        underlying configuration layers, see
	 *        {@link #toXml(String, ConfigurationItem, Set, Set)}.
	 * @param removedEntries
	 *        The keys of the entries to remove from the underlying configuration layers, by the
	 *        keyed list they are removed from, see
	 *        {@link #toXml(String, ConfigurationItem, Set, Set, Map)}.
	 * @throws IOException
	 *         When the file cannot be written.
	 */
	public static void write(File file, ApplicationConfig.Config config, Set<Class<?>> overrideTypes,
			Set<Class<?>> replacedEntryTypes, Map<PropertyDescriptor, ? extends Collection<?>> removedEntries)
			throws IOException {
		FileUtilities.enforceDirectory(file.getParentFile());
		FileUtilities.writeStringToFile(
			toXml(APPLICATION_TAG, config, overrideTypes, replacedEntryTypes, removedEntries), file,
			StringServices.UTF8);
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
		Class<? extends ManagedClass> serviceClass = module.getImplementation();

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
		return file;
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
		String raw;
		try (StringWriter buffer = new StringWriter()) {
			try (ConfigurationOverlayWriter writer = new ConfigurationOverlayWriter(buffer)) {
				writer.writeOverlay(APPLICATION_TAG, overlay);
			}
			raw = buffer.toString();
		} catch (XMLStreamException ex) {
			throw new RuntimeException("Cannot serialize configuration.", ex);
		}
		FileUtilities.enforceDirectory(file.getParentFile());
		FileUtilities.writeStringToFile(TypedConfiguration.prettyPrint(raw, printerConfig()), file,
			StringServices.UTF8);
	}

	/**
	 * The application configuration of the configuration layers without the given stored file.
	 *
	 * <p>
	 * This is the base configuration the stored file is layered onto.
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
			if (!isFile(layer, storedFile)) {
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
	 * Whether the given configuration layer is the given file.
	 */
	private static boolean isFile(BinaryContent layer, File storedFile) {
		if (!(layer instanceof FileBasedBinaryData data)) {
			return false;
		}
		try {
			return data.getFile().getCanonicalFile().equals(storedFile.getCanonicalFile());
		} catch (IOException ex) {
			return data.getFile().getAbsoluteFile().equals(storedFile.getAbsoluteFile());
		}
	}

	private static Map<String, ConfigurationDescriptor> descriptors() {
		return Collections.singletonMap(APPLICATION_TAG,
			TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class));
	}

	private static Set<Class<?>> union(Set<Class<?>> types1, Set<Class<?>> types2) {
		if (types1.isEmpty()) {
			return types2;
		}
		if (types2.isEmpty()) {
			return types1;
		}
		Set<Class<?>> result = new HashSet<>(types1);
		result.addAll(types2);
		return result;
	}

	private static XMLPrettyPrinter.Config printerConfig() {
		return ThemeUtil.THEME_PRINTER_CONFIG;
	}

}
