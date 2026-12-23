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
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.AuthenticationConfig;
import com.top_logic.basic.credential.BasicCredentials;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.configedit.ConfigPropertyOptions;
import com.top_logic.layout.configedit.ConfigTypeChoice;
import com.top_logic.layout.configedit.ConfigValidation;
import com.top_logic.layout.configedit.PolymorphicOptions;
import com.top_logic.layout.form.values.ImplOptionMapping;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.model.annotate.AccessRightsConfig;
import com.top_logic.model.annotate.security.AccessGrant;
import com.top_logic.model.annotate.security.AccessRevoke;
import com.top_logic.model.security.SecurityConfigurationService.TLClassAccessRights;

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
	 * Suite requiring {@link TypeIndex}: the option resolution looks up specializations.
	 */
	/**
	 * The options of a polymorphic collection whose element type offers its in-app implementations
	 * are these implementations, see
	 * {@link com.top_logic.layout.form.values.edit.AllInAppImplementations}.
	 */
	public void testPolymorphicOptionsAreTheInAppImplementations() {
		TLClassAccessRights config = TypedConfiguration.newConfigItem(TLClassAccessRights.class);
		PropertyDescriptor property = config.descriptor().getProperty(AccessRightsConfig.GRANTS);

		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);

		assertEquals(Set.of(AccessGrant.class, AccessRevoke.class), Set.copyOf(choices.options()));
	}

	/**
	 * The default of a polymorphic collection is the
	 * {@link com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault} of the
	 * collection property, not whichever implementation the type index lists first.
	 */
	public void testNewEntryFollowsTheImplementationClassDefault() {
		AuthenticationConfig config = TypedConfiguration.newConfigItem(AuthenticationConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(AuthenticationConfig.AUTHENTICATION);

		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);

		List<Object> keys = choices.options();
		assertTrue(keys.contains(ApiKey.class));
		assertTrue(keys.contains(HeaderCredentials.class));
		assertEquals(ApiKey.class, choices.validDefault());
	}

	/**
	 * A declared default that is not among the options, e.g. because it is hidden, is no default:
	 * no value is created as a type the user is not offered.
	 */
	public void testDefaultNotAmongTheOptions() {
		List<Class<?>> options = List.of(HeaderCredentials.class, BasicCredentials.class);

		assertNull(PropertyOptions.withDefault(options, ApiKey.class).getDefaultValue());
		assertEquals(BasicCredentials.class, PropertyOptions.withDefault(options, BasicCredentials.class).getDefaultValue());
		assertNull(new PolymorphicOptions.Choices(List.of(HeaderCredentials.class, BasicCredentials.class),
			ImplOptionMapping.INSTANCE, null, ApiKey.class).validDefault());
		assertEquals(BasicCredentials.class,
			new PolymorphicOptions.Choices(List.of(HeaderCredentials.class, BasicCredentials.class),
				ImplOptionMapping.INSTANCE, null, BasicCredentials.class).validDefault());
	}

	/**
	 * The chooser of a new value offers the declared default first, the other options by label.
	 */
	public void testChooserOffersTheDefaultFirst() {
		LabelProvider labels = option -> option == BasicCredentials.class ? "A"
			: option == HeaderCredentials.class ? "B" : "C";
		List<Object> options = List.of(HeaderCredentials.class, ApiKey.class, BasicCredentials.class);

		assertEquals(List.of(ApiKey.class, BasicCredentials.class, HeaderCredentials.class),
			chosen(new PolymorphicOptions.Choices(options, ImplOptionMapping.INSTANCE, labels, ApiKey.class)));
		assertEquals("Without a default, by label only.",
			List.of(BasicCredentials.class, HeaderCredentials.class, ApiKey.class),
			chosen(new PolymorphicOptions.Choices(options, ImplOptionMapping.INSTANCE, labels, null)));
		assertEquals("A default not offered changes nothing.",
			List.of(BasicCredentials.class, HeaderCredentials.class),
			chosen(new PolymorphicOptions.Choices(List.of(HeaderCredentials.class, BasicCredentials.class),
				ImplOptionMapping.INSTANCE, labels, ApiKey.class)));
	}

	private static List<Object> chosen(PolymorphicOptions.Choices choices) {
		return ConfigTypeChoice.of(choices).choices().stream().map(ConfigTypeChoice.Choice::option)
			.collect(Collectors.toList());
	}

	/** Configuration with a mandatory and an optional polymorphic item. */
	public interface SecretHolder extends ConfigurationItem {

		String REQUIRED = "required";

		String OPTIONAL = "optional";

		@Name(REQUIRED)
		@Mandatory
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getRequired();

		@Name(OPTIONAL)
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getOptional();

	}

	/**
	 * A configuration created in the editor gets a value of the declared default type for a
	 * mandatory polymorphic item, and none for an optional one.
	 */
	public void testWithDefaultsFillsMandatoryItems() {
		SecretHolder holder = PolymorphicOptions.withDefaults(TypedConfiguration.newConfigItem(SecretHolder.class));

		assertTrue(holder.getRequired() instanceof NamedSecretSource.Config);
		assertNull(holder.getOptional());
	}

	/**
	 * A new entry of the authentication list is an API key whose secret is created as named secret,
	 * and the still missing name of the secret is reported like any mandatory value.
	 */
	public void testNewApiKeyEntryHasNamedSecret() {
		AuthenticationConfig config = TypedConfiguration.newConfigItem(AuthenticationConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(AuthenticationConfig.AUTHENTICATION);
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);

		ApiKey.Config entry =
			PolymorphicOptions.withDefaults((ApiKey.Config) choices.create(choices.validDefault()));

		assertTrue(entry.getSecret() instanceof NamedSecretSource.Config);
		List<ConfigValidation.Violation> violations = ConfigValidation.check(entry).violations();
		assertEquals(1, violations.size());
		assertEquals(NamedSecretSource.Config.NAME, violations.get(0).property().getPropertyName());
	}

	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConfigPropertyOptions.class, TypeIndex.Module.INSTANCE));
	}
}
