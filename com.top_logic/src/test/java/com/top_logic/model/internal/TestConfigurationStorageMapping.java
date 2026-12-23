/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.internal;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.basic.reflect.TypeIndex;

/**
 * Test of {@link ConfigurationStorageMapping}.
 */
@SuppressWarnings("javadoc")
public class TestConfigurationStorageMapping extends TestCase {

	private static final String HEADER = "<?xml version=\"1.0\" ?>";

	private static final String NAMESPACE = " xmlns:config=\"http://www.top-logic.com/ns/config/6.0\"";

	/** Algorithm with a default implementation. */
	public static class Algorithm extends AbstractConfiguredInstance<Algorithm.Config<?>> {

		/** Configuration options for {@link Algorithm}. */
		public interface Config<I extends Algorithm> extends PolymorphicConfiguration<I> {

			@Override
			@ClassDefault(Algorithm.class)
			Class<? extends I> getImplementationClass();

			int getSize();

			void setSize(int value);
		}

		public Algorithm(InstantiationContext context, Config<?> config) {
			super(context, config);
		}
	}

	/** Another implementation with the same configuration. */
	public static class OtherAlgorithm extends Algorithm {
		public OtherAlgorithm(InstantiationContext context, Config<?> config) {
			super(context, config);
		}
	}

	/** Another implementation with additional options. */
	public static class ExtendedAlgorithm extends Algorithm {

		/** Configuration options for {@link ExtendedAlgorithm}. */
		public interface Config<I extends ExtendedAlgorithm> extends Algorithm.Config<I> {

			String getName();

			void setName(String value);
		}

		public ExtendedAlgorithm(InstantiationContext context, Config<?> config) {
			super(context, config);
		}
	}

	/** Value without implementation class. */
	public interface Plain extends ConfigurationItem {

		int getSize();

		void setSize(int value);
	}

	/** Extension of the configured type. */
	public interface ExtendedPlain extends Plain {

		String getName();

		void setName(String value);
	}

	/** The configured type and the default implementation are not part of the stored value. */
	public void testDefaultImplementation() throws ConfigurationException {
		Algorithm.Config<?> value = TypedConfiguration.newConfigItem(Algorithm.Config.class);
		value.setSize(5);
		assertStored(" size=\"5\"", value);

		Algorithm.Config<?> explicit = TypedConfiguration.newConfigItem(Algorithm.Config.class);
		explicit.update(explicit.descriptor().getProperty(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME),
			Algorithm.class);
		explicit.setSize(5);
		assertStored(" size=\"5\"", explicit);
	}

	/** Another implementation or type is part of the stored value. */
	public void testOtherImplementation() throws ConfigurationException {
		Algorithm.Config<?> other = TypedConfiguration.newConfigItem(Algorithm.Config.class);
		other.update(other.descriptor().getProperty(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME),
			OtherAlgorithm.class);
		other.setSize(5);
		assertStored(" class=\"" + OtherAlgorithm.class.getName() + "\" size=\"5\"", other);

		ExtendedAlgorithm.Config<?> extended = (ExtendedAlgorithm.Config<?>) TypedConfiguration
			.createConfigItemForImplementationClass(ExtendedAlgorithm.class);
		extended.setName("x");
		Object stored = mapping(Algorithm.Config.class).getStorageObject(extended);
		assertEqualConfig(extended, mapping(Algorithm.Config.class).getBusinessObject(stored));
	}

	/** Values naming the configured type and the default implementation are readable. */
	public void testExplicitTypes() throws ConfigurationException {
		Algorithm.Config<?> value =
			(Algorithm.Config<?>) mapping(Algorithm.Config.class).getBusinessObject(HEADER + "<config" + NAMESPACE
				+ " config:interface=\"" + Algorithm.Config.class.getName() + "\" class=\"" + Algorithm.class.getName()
				+ "\" size=\"5\"></config>");
		assertEquals(5, value.getSize());
		assertEquals(Algorithm.class, value.getImplementationClass());
		assertStored(" size=\"5\"", value);

		Plain plain = (Plain) mapping(Plain.class).getBusinessObject(
			HEADER + "<config" + NAMESPACE + " config:interface=\"" + Plain.class.getName() + "\" size=\"5\"></config>");
		assertEquals(5, plain.getSize());
	}

	/** Values without implementation class. */
	public void testPlain() throws ConfigurationException {
		Plain plain = TypedConfiguration.newConfigItem(Plain.class);
		plain.setSize(5);
		String stored = (String) mapping(Plain.class).getStorageObject(plain);
		assertEquals(document(" size=\"5\""), stored);
		assertEqualConfig(plain, mapping(Plain.class).getBusinessObject(stored));

		ExtendedPlain extended = TypedConfiguration.newConfigItem(ExtendedPlain.class);
		extended.setName("x");
		stored = (String) mapping(Plain.class).getStorageObject(extended);
		assertTrue(stored, stored.contains(ExtendedPlain.class.getName()));
		assertEqualConfig(extended, mapping(Plain.class).getBusinessObject(stored));
	}

	private static void assertStored(String expectedAttributes, Algorithm.Config<?> value)
			throws ConfigurationException {
		ConfigurationStorageMapping mapping = mapping(Algorithm.Config.class);
		Object stored = mapping.getStorageObject(value);
		assertEquals(document(expectedAttributes), stored);
		Algorithm.Config<?> copy = (Algorithm.Config<?>) mapping.getBusinessObject(stored);
		assertEquals(value.getImplementationClass(), copy.getImplementationClass());
		assertEquals(value.getSize(), copy.getSize());
	}

	private static void assertEqualConfig(ConfigurationItem expected, ConfigurationItem actual) {
		assertTrue(actual.toString(), ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(expected, actual));
	}

	private static String document(String attributes) {
		return HEADER + "<config" + NAMESPACE + attributes + "></config>";
	}

	private static ConfigurationStorageMapping mapping(Class<? extends ConfigurationItem> type)
			throws ConfigurationException {
		ConfigurationStorageMapping.Config config =
			TypedConfiguration.newConfigItem(ConfigurationStorageMapping.Config.class);
		config.update(config.descriptor().getProperty("config-interface"), type);
		return new ConfigurationStorageMapping(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConfigurationStorageMapping.class, TypeIndex.Module.INSTANCE));
	}

}
