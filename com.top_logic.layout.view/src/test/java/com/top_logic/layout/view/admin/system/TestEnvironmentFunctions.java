/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.AliasDefinition;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.AliasSource;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.util.Resources;
import com.top_logic.util.monitor.ProtectedNames;

/**
 * Test of the entries {@link EnvironmentFunctions} creates from the configuration variables and the
 * environment, and of the values they reveal.
 *
 * <p>
 * The environment is given to {@link EnvironmentFunctions#createEntries} explicitly, since
 * environment variables and JNDI values cannot be set from a test. Configuration variables are set
 * through system properties.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestEnvironmentFunctions extends BasicTestCase {

	private static final String BASE = "%TEST_ENVIRONMENT_BASE%";

	private static final String PATH = "%TEST_ENVIRONMENT_PATH%";

	private static final String SECRET = "%TEST_ENVIRONMENT_SECRET%";

	/** Environment name read by {@link #BASE}, set as system property. */
	private static final String BASE_NAME = "test_environment_base";

	/** Environment name read by {@link #SECRET}, protected by its name. */
	private static final String SECRET_NAME = "test_environment_secret";

	/** Environment name no variable reads. */
	private static final String UNREAD_NAME = "test_environment_unread";

	private static final String PROPERTY = "test.environment.property";

	private static final String PROTECTED_PROPERTY = "test_environment_property_secret";

	private static final String DEFINITION_FILE = "test-environment.xml";

	private Map<String, EnvironmentEntry> _entries;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		assertNull(System.getProperty(BASE_NAME));
		System.setProperty(BASE_NAME, "/system");

		Map<String, String> definitions = new LinkedHashMap<>();
		definitions.put(BASE, "${env:" + BASE_NAME + ":/default}");
		definitions.put(PATH, BASE + "/var");
		definitions.put(SECRET, "${env:" + SECRET_NAME + ":secret}");
		BinaryData file = BinaryDataFactory.createBinaryData("<root/>".getBytes(StandardCharsets.UTF_8),
			BinaryData.CONTENT_TYPE_OCTET_STREAM, "/WEB-INF/conf/" + DEFINITION_FILE);
		TestingAliasManager aliases = new TestingAliasManager(definitions, name -> PATH.equals(name) ? file : null);
		aliases.setBaseAliases(Collections.emptyMap());
		aliases.reload();

		Map<String, String> environment = new LinkedHashMap<>();
		environment.put(BASE_NAME, "/environment");
		environment.put(SECRET_NAME, "environment-secret");
		environment.put(UNREAD_NAME, "environment-unread");

		Map<String, String> jndi = new LinkedHashMap<>();
		jndi.put(BASE_NAME, "/jndi");
		jndi.put(UNREAD_NAME, "jndi-unread");

		Map<String, String> systemProperties = new LinkedHashMap<>();
		systemProperties.put(PROPERTY, "property");
		systemProperties.put(PROTECTED_PROPERTY, "property-secret");

		List<String> vmArguments = Arrays.asList("-D" + PROTECTED_PROPERTY + "=argument-secret",
			"-D" + PROPERTY + "=argument", "-Xmx1g");

		List<EnvironmentEntry> entries = EnvironmentFunctions.createEntries(aliases.getDefinitions(), environment,
			jndi, systemProperties, vmArguments, ProtectedNames.protectedNames());

		for (int n = 1; n < entries.size(); n++) {
			assertTrue("Entries not ordered by section: " + entries,
				entries.get(n - 1).getSection().compareTo(entries.get(n).getSection()) <= 0);
		}
		_entries = new LinkedHashMap<>();
		for (EnvironmentEntry entry : entries) {
			assertNull("Duplicate entry: " + entry, _entries.put(key(entry.getSection(), entry.getName()), entry));
		}
	}

	@Override
	protected void tearDown() throws Exception {
		System.clearProperty(BASE_NAME);
		super.tearDown();
	}

	public void testVariableFromSystemProperty() {
		EnvironmentEntry base = entry(EnvironmentSection.CONFIG_VARIABLE, BASE);
		assertEquals("/system", EnvironmentFunctions.value(base));
		assertEquals(text(I18NConstants.CONFIG_VARIABLE_SOURCE_NAME__SOURCE_NAME
			.fill(ResKey.forEnum(AliasSource.SYSTEM_PROPERTY), BASE_NAME)), EnvironmentFunctions.source(base));
		assertSame(base.getVariable(), EnvironmentFunctions.variable(base));
	}

	public void testResolvedValueAndDefinitionFile() {
		EnvironmentEntry path = entry(EnvironmentSection.CONFIG_VARIABLE, PATH);
		assertEquals("References to other variables are expanded.", "/system/var", EnvironmentFunctions.value(path));
		assertEquals(text(I18NConstants.CONFIG_VARIABLE_SOURCE_FILE__SOURCE_FILE
			.fill(ResKey.forEnum(AliasSource.DEFINITION), DEFINITION_FILE)), EnvironmentFunctions.source(path));
		assertEquals(BASE + "/var", ConfigVariableFunctions.definition(path.getVariable()));
	}

	public void testProtectedVariable() {
		EnvironmentEntry secret = entry(EnvironmentSection.CONFIG_VARIABLE, SECRET);
		assertEquals(blocked(), EnvironmentFunctions.value(secret));
		assertEquals(blocked(), ConfigVariableFunctions.definition(secret.getVariable()));
	}

	public void testEnvironmentRevealedOnlyIfRead() {
		assertEquals("/environment", value(EnvironmentSection.ENVIRONMENT_VARIABLE, BASE_NAME));
		assertEquals(blocked(), value(EnvironmentSection.ENVIRONMENT_VARIABLE, UNREAD_NAME));
		assertEquals("Read by a variable, but protected.", blocked(),
			value(EnvironmentSection.ENVIRONMENT_VARIABLE, SECRET_NAME));

		assertEquals("/jndi", value(EnvironmentSection.JNDI, BASE_NAME));
		assertEquals(blocked(), value(EnvironmentSection.JNDI, UNREAD_NAME));

		EnvironmentEntry unread = entry(EnvironmentSection.ENVIRONMENT_VARIABLE, UNREAD_NAME);
		assertNull("Hidden value is not kept.", unread.getValue());
		assertNull(EnvironmentFunctions.source(unread));
		assertNull(EnvironmentFunctions.variable(unread));
	}

	public void testSystemPropertiesAndArguments() {
		assertEquals("property", value(EnvironmentSection.SYSTEM_PROPERTY, PROPERTY));
		assertEquals(blocked(), value(EnvironmentSection.SYSTEM_PROPERTY, PROTECTED_PROPERTY));

		assertEquals("argument", value(EnvironmentSection.VM_ARGUMENT, "-D" + PROPERTY));
		assertEquals(blocked(), value(EnvironmentSection.VM_ARGUMENT, "-D" + PROTECTED_PROPERTY));
		assertNull(value(EnvironmentSection.VM_ARGUMENT, "-Xmx1g"));
	}

	public void testCommandsRequireVariable() {
		EnvironmentEntry property = entry(EnvironmentSection.SYSTEM_PROPERTY, PROPERTY);
		ResKey expected = I18NConstants.ERROR_NO_CONFIG_VARIABLE_ENTRY__NAME_SECTION.fill(PROPERTY,
			ResKey.forEnum(EnvironmentSection.SYSTEM_PROPERTY));
		assertEquals(expected, EnvironmentFunctions.storeProblem(property));
		assertEquals(expected, EnvironmentFunctions.removeProblem(property));

		assertEquals(I18NConstants.ERROR_NO_CONFIG_VARIABLE, EnvironmentFunctions.storeProblem(null));
		assertEquals(I18NConstants.ERROR_NO_CONFIG_VARIABLE, EnvironmentFunctions.removeProblem(null));

		EnvironmentEntry base = entry(EnvironmentSection.CONFIG_VARIABLE, BASE);
		assertEquals(ConfigVariableFunctions.storeProblem(base.getVariable()), EnvironmentFunctions.storeProblem(base));
		assertEquals(ConfigVariableFunctions.removeProblem(base.getVariable()),
			EnvironmentFunctions.removeProblem(base));
	}

	/** The names within a section are ordered in the language of the user. */
	public void testNameOrder() {
		String prefix = "test.name.order.";
		List<String> names = List.of(prefix + "apfel", prefix + "Arzt", prefix + "Ärzte", prefix + "Zoo");
		names.forEach(name -> System.setProperty(name, "x"));
		try {
			assertEquals(names, EnvironmentFunctions.entries().stream()
				.filter(entry -> entry.getSection() == EnvironmentSection.SYSTEM_PROPERTY)
				.map(EnvironmentEntry::getName).filter(name -> name.startsWith(prefix)).toList());
		} finally {
			names.forEach(System::clearProperty);
		}
	}

	public void testSectionOrder() {
		String variables = EnvironmentPage.section(InputValues.NONE, entry(EnvironmentSection.CONFIG_VARIABLE, BASE));
		String arguments = EnvironmentPage.section(InputValues.NONE, entry(EnvironmentSection.VM_ARGUMENT, "-Xmx1g"));
		assertTrue(EnvironmentPage.sectionCompare(InputValues.NONE, variables, arguments) < 0);
		assertTrue(EnvironmentPage.sectionCompare(InputValues.NONE, arguments, variables) > 0);
		assertEquals(0, EnvironmentPage.sectionCompare(InputValues.NONE, arguments, arguments));
		assertTrue("Unknown label after all sections.", EnvironmentPage.sectionCompare(InputValues.NONE, arguments, "unknown") < 0);
	}

	/** Two entries of the same name in different sections have different keys. */
	public void testRowKey() {
		EnvironmentEntry variable = entry(EnvironmentSection.ENVIRONMENT_VARIABLE, BASE_NAME);
		EnvironmentEntry jndi = entry(EnvironmentSection.JNDI, BASE_NAME);
		assertEquals(List.of(EnvironmentPage.section(InputValues.NONE, variable), BASE_NAME),
			EnvironmentPage.rowKey(InputValues.NONE, variable));
		assertFalse(EnvironmentPage.rowKey(InputValues.NONE, variable)
			.equals(EnvironmentPage.rowKey(InputValues.NONE, jndi)));
	}

	/** Editing starts with the value of the variable, the one of a protected variable is not given out. */
	public void testEditValue() {
		assertNotNull(editValue(EnvironmentFunctions.variable(entry(EnvironmentSection.CONFIG_VARIABLE, BASE))));
		assertNull(editValue(EnvironmentFunctions.variable(entry(EnvironmentSection.CONFIG_VARIABLE, SECRET))));
		assertNull(editValue(null));
	}

	private static String editValue(AliasDefinition variable) {
		return EnvironmentPage.editValue(InputValues.of(List.of(EnvironmentPage.VARIABLE), variable));
	}

	private String value(EnvironmentSection section, String name) {
		return EnvironmentFunctions.value(entry(section, name));
	}

	private EnvironmentEntry entry(EnvironmentSection section, String name) {
		EnvironmentEntry result = _entries.get(key(section, name));
		assertNotNull("No entry " + name + " in " + section, result);
		return result;
	}

	private static String key(EnvironmentSection section, String name) {
		return section + ":" + name;
	}

	private static String blocked() {
		return text(com.top_logic.layout.form.I18NConstants.BLOCKED_VALUE_TEXT);
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	/**
	 * {@link AliasManager} with given definitions and their configuration files.
	 */
	private static final class TestingAliasManager extends AliasManager {

		private final Map<String, String> _definitions;

		private final Function<String, ? extends BinaryContent> _sources;

		TestingAliasManager(Map<String, String> definitions, Function<String, ? extends BinaryContent> sources) {
			_definitions = definitions;
			_sources = sources;
		}

		@Override
		public boolean usesXMLProperties() {
			return false;
		}

		@Override
		protected Map<String, String> resolveConfiguredAliases() {
			return resolveDefinitions(_definitions, _sources);
		}

		@Override
		public File getStoredValuesFile() {
			return null;
		}

	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(null, TestEnvironmentFunctions.class, ResourcesModule.Module.INSTANCE));
	}

}
