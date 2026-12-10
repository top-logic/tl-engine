/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.browser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.annotation.Annotation;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.customization.NoCustomizations;
import com.top_logic.basic.config.order.DefaultOrderStrategy;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.layout.form.values.edit.annotation.PropertyGroup;

/**
 * Tests the form of the {@link BrowserToolsService}: it displays every setting, each setting is in
 * a group, and each help text is there in both languages and short.
 *
 * <p>
 * The help texts are checked in the generated resource files, because those are what the running
 * application reads.
 * </p>
 */
public class TestBrowserToolsForm extends TestCase {

	/** The classpath location the doclet writes and the application reads. */
	private static final String BUNDLE = "META-INF/messages_";

	/** The resource keys of the service, its configuration, its groups and its sandbox modes. */
	private static final String SERVICE_PREFIX = BrowserToolsService.class.getName();

	/** The suffix of the resource key of a help text. */
	private static final String TOOLTIP_SUFFIX = ".tooltip";

	/** The languages the module ships. */
	private static final List<String> LANGUAGES = List.of("en", "de");

	/**
	 * The length up to which a help text says what to enter and what it does. A longer text
	 * explains the implementation, which belongs in an implementation note or in the article.
	 */
	private static final int MAX_HELP_LENGTH = 300;

	/**
	 * The form displays every setting. The order of the form names its properties, and a property
	 * that it does not name would not be displayed, without a message.
	 */
	public void testTheFormDisplaysEverySetting() {
		List<PropertyDescriptor> displayed =
			new DefaultOrderStrategy.Collector(NoCustomizations.INSTANCE, descriptor()).collect();

		for (PropertyDescriptor property : ownProperties()) {
			assertTrue("Not displayed: " + property.getPropertyName(), displayed.contains(property));
		}
	}

	/**
	 * Each setting is in one of the groups of the form or in the closed group of the advanced
	 * settings. A setting without a group would be displayed above the groups, where an
	 * administrator takes it for the most important one.
	 */
	public void testEverySettingIsInAGroup() {
		for (PropertyDescriptor property : ownProperties()) {
			boolean grouped = property.getAnnotation(Advanced.class) != null;
			for (Annotation annotation : property.getLocalAnnotations()) {
				grouped |= annotation.annotationType().isAnnotationPresent(PropertyGroup.class);
			}

			assertTrue("In no group: " + property.getPropertyName(), grouped);
		}
	}

	/**
	 * Each setting has a help text in both languages. The build only warns about a missing German
	 * text, and the form then displays the setting without help.
	 */
	public void testEverySettingHasAHelpText() throws IOException {
		for (String language : LANGUAGES) {
			Map<String, String> helpTexts = helpTexts(language);
			for (PropertyDescriptor property : ownProperties()) {
				String key = BrowserToolsService.Config.class.getName().replace('$', '.') + "."
					+ property.getPropertyName() + TOOLTIP_SUFFIX;

				assertTrue("No help text for '" + language + "': " + key, helpTexts.containsKey(key));
			}
		}
	}

	/**
	 * A help text of the form says what to enter and what it does, in at most
	 * {@value #MAX_HELP_LENGTH} characters.
	 */
	public void testHelpTextsStayShort() throws IOException {
		List<String> tooLong = new ArrayList<>();
		for (String language : LANGUAGES) {
			for (Map.Entry<String, String> helpText : helpTexts(language).entrySet()) {
				if (helpText.getValue().length() > MAX_HELP_LENGTH) {
					tooLong.add(language + ": " + helpText.getKey()
						+ " (" + helpText.getValue().length() + " characters)");
				}
			}
		}

		assertEquals("Longer than " + MAX_HELP_LENGTH + " characters. Move what explains the"
			+ " implementation into an implementation note or into the article ai/browser:\n  "
			+ String.join("\n  ", tooLong), List.of(), tooLong);
	}

	private static ConfigurationDescriptor descriptor() {
		return TypedConfiguration.getConfigurationDescriptor(BrowserToolsService.Config.class);
	}

	/** The properties the configuration of the service declares itself. */
	private static List<PropertyDescriptor> ownProperties() {
		List<PropertyDescriptor> result = new ArrayList<>();
		for (PropertyDescriptor property : descriptor().getPropertiesOrdered()) {
			if (!property.isInherited()) {
				result.add(property);
			}
		}
		assertFalse("The configuration declares no property; this test would check nothing.", result.isEmpty());
		return result;
	}

	/**
	 * The help texts of the service, its settings, its groups and its sandbox modes, as the
	 * application reads them.
	 *
	 * @param language
	 *        The language suffix of the resource bundle.
	 */
	private static Map<String, String> helpTexts(String language) throws IOException {
		Map<String, String> result = new TreeMap<>();
		Enumeration<URL> bundles =
			TestBrowserToolsForm.class.getClassLoader().getResources(BUNDLE + language + ".properties");
		while (bundles.hasMoreElements()) {
			Properties properties = new Properties();
			try (InputStream in = bundles.nextElement().openStream();
					Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				properties.load(reader);
			}
			for (String key : properties.stringPropertyNames()) {
				if (key.startsWith(SERVICE_PREFIX) && key.endsWith(TOOLTIP_SUFFIX)) {
					result.put(key, properties.getProperty(key));
				}
			}
		}
		return result;
	}

	/**
	 * The suite of this test, with the services reading a configuration type needs.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestBrowserToolsForm.class)));
	}

}
