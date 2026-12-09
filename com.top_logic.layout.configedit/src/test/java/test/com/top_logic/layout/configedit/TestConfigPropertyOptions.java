/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.configedit;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.configedit.ConfigPropertyOptions;
import com.top_logic.layout.configedit.PolymorphicOptions;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.model.annotate.AccessRightsConfig;
import com.top_logic.model.annotate.security.AccessGrant;
import com.top_logic.model.annotate.security.AccessRevoke;
import com.top_logic.model.security.SecurityConfigurationService.TLClassAccessRights;
import com.top_logic.util.Resources;

/**
 * Tests for {@link ConfigPropertyOptions}.
 */
public class TestConfigPropertyOptions extends TestCase {

	/** Options function offering three fixed colours. */
	public static class Colors extends Function0<List<String>> {
		@Override
		public List<String> apply() {
			return Arrays.asList("red", "green", "blue");
		}
	}

	/** Uppercases the option value, to tell its result apart from the default label. */
	public static class UpperCaseLabels implements LabelProvider {
		@Override
		public String getLabel(Object object) {
			return object == null ? null : object.toString().toUpperCase();
		}
	}

	/** Configuration with an annotated option list and a property without options. */
	public interface TestConfig extends ConfigurationItem {

		/** Property name for {@link #getColor()}. */
		String COLOR = "color";

		/** Property name for {@link #getText()}. */
		String TEXT = "text";

		/**
		 * One of the offered colours.
		 */
		@Name(COLOR)
		@Options(fun = Colors.class)
		@OptionLabels(UpperCaseLabels.class)
		String getColor();

		/** @see #getColor() */
		void setColor(String value);

		/**
		 * Free text without options.
		 */
		@Name(TEXT)
		String getText();

		/** @see #getText() */
		void setText(String value);

		/** Property name for {@link #getCustomized()}. */
		String CUSTOMIZED = "customized";

		/**
		 * A colour whose options are given in the application configuration, not in code.
		 */
		@Name(CUSTOMIZED)
		String getCustomized();
	}

	/**
	 * A property annotated with {@link Options} offers the function's values.
	 */
	public void testResolvesAnnotatedOptions() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.COLOR);

		List<?> options = ConfigPropertyOptions.optionsFor(config, property);

		assertEquals(Arrays.asList("red", "green", "blue"), options);
	}

	/**
	 * A property without options offers none, rather than failing.
	 */
	public void testPlainPropertyHasNoOptions() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.TEXT);

		assertTrue("A property without options must offer none.",
			ConfigPropertyOptions.optionsFor(config, property).isEmpty());
	}

	/**
	 * {@link Options} given for a property in the customizations of the application configuration
	 * count as if they were written on the property.
	 */
	public void testResolvesConfiguredOptions() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.CUSTOMIZED);
		assertNull("Test setup: the options must not be declared in code.",
			property.getAnnotation(Options.class));

		Options annotation = ConfigPropertyOptions.optionsAnnotation(property);
		assertNotNull("Options of the application configuration not resolved.", annotation);
		assertEquals(Colors.class, annotation.fun());
		assertEquals(Arrays.asList("red", "green", "blue"), ConfigPropertyOptions.optionsFor(config, property));
	}

	/**
	 * A property annotated with {@link OptionLabels} offers that {@link LabelProvider}.
	 */
	public void testResolvesAnnotatedOptionLabels() {
		PropertyDescriptor property =
			TypedConfiguration.newConfigItem(TestConfig.class).descriptor().getProperty(TestConfig.COLOR);

		LabelProvider labels = ConfigPropertyOptions.optionLabels(property);

		assertNotNull(labels);
		assertEquals("RED", labels.getLabel("red"));
	}

	/**
	 * A property without {@link OptionLabels} offers no dedicated label provider.
	 */
	public void testPlainPropertyHasNoOptionLabels() {
		PropertyDescriptor property =
			TypedConfiguration.newConfigItem(TestConfig.class).descriptor().getProperty(TestConfig.TEXT);

		assertNull(ConfigPropertyOptions.optionLabels(property));
	}

	/**
	 * A new entry of a polymorphic collection is created as the default the option function names:
	 * {@link com.top_logic.layout.form.values.edit.AllInAppImplementations} names the type of the
	 * highest in-app priority, so an access right is created as a grant, not as a revoke.
	 */
	public void testNewEntryFollowsTheDefaultOfTheOptions() {
		TLClassAccessRights config = TypedConfiguration.newConfigItem(TLClassAccessRights.class);
		PropertyDescriptor property = config.descriptor().getProperty(AccessRightsConfig.GRANTS);

		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);

		assertEquals(Set.of(AccessGrant.class.getName(), AccessRevoke.class.getName()),
			choices.options().stream().map(PolymorphicOptions::keyFor).collect(Collectors.toSet()));
		assertEquals(AccessGrant.class.getName(), PolymorphicOptions.keyFor(choices.newOption()));
	}

	/**
	 * A type with a label is offered under that label alone: the name of its class is no part of
	 * what the user reads.
	 */
	public void testTypeOptionIsLabelledWithoutClassName() {
		List<Object> options = List.of(Mail.class, Unlabelled.class);
		LabelProvider labels = PolymorphicOptions.keyLabelProvider(options);

		assertEquals(Resources.getInstance().getString(ResKey.forClass(Mail.class)),
			labels.getLabel(PolymorphicOptions.keyFor(Mail.class)));
		assertEquals("A type without a label is named by its class.", "TestConfigPropertyOptions.Unlabelled",
			labels.getLabel(PolymorphicOptions.keyFor(Unlabelled.class)));
	}

	/**
	 * Two types of the same label stay distinguishable in one list; a type whose label is unique
	 * there keeps the plain label.
	 */
	public void testTypeOptionsOfTheSameLabelAreToldApart() {
		String common = Resources.getInstance().getString(ResKey.forClass(Letter.class));
		assertEquals("The fixture needs two types of one label.", common,
			Resources.getInstance().getString(ResKey.forClass(Postcard.class)));

		LabelProvider labels = PolymorphicOptions.keyLabelProvider(List.of(Letter.class, Mail.class, Postcard.class));
		String letter = labels.getLabel(PolymorphicOptions.keyFor(Letter.class));
		String postcard = labels.getLabel(PolymorphicOptions.keyFor(Postcard.class));

		assertFalse("Options of the same label must differ: " + letter, letter.equals(postcard));
		assertTrue(letter.startsWith(common));
		assertTrue(postcard.startsWith(common));
		assertEquals(Resources.getInstance().getString(ResKey.forClass(Mail.class)),
			labels.getLabel(PolymorphicOptions.keyFor(Mail.class)));

		assertEquals("Alone in its list, the type has the plain label.", common,
			PolymorphicOptions.keyLabelProvider(List.of(Letter.class, Mail.class))
				.getLabel(PolymorphicOptions.keyFor(Letter.class)));
	}

	/** Type with a label of its own in the test resources. */
	public static class Mail {
		// Only its label matters.
	}

	/** Type sharing its label with {@link Postcard} in the test resources. */
	public static class Letter {
		// Only its label matters.
	}

	/** Type sharing its label with {@link Letter} in the test resources. */
	public static class Postcard {
		// Only its label matters.
	}

	/** Type without a label in the test resources. */
	public static class Unlabelled {
		// Only its missing label matters.
	}

	/**
	 * Suite requiring the {@link TypeIndex}, since the option resolution looks up specializations,
	 * and the resources, since types are offered under their labels.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConfigPropertyOptions.class, ThreadContextManager.Module.INSTANCE,
				TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}
}
