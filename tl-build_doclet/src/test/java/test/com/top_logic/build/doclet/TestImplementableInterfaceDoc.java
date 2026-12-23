/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.build.doclet;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import java.util.spi.ToolProvider;

import junit.framework.TestCase;

import com.top_logic.build.doclet.TLDoclet;

/**
 * Test for the export of the method documentation of interfaces that a TL-Script can implement in
 * a configuration property.
 *
 * <p>
 * Runs the {@link TLDoclet} on the fixtures in <code>src/test/fixtures/scriptable</code>.
 * </p>
 */
public class TestImplementableInterfaceDoc extends TestCase {

	private static final String FIXTURES = "src/test/fixtures/scriptable";

	private static final String PACKAGE = "test.scriptable";

	private Properties _messages;

	private String _output;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		File outDir = new File("target/test-implementable-interface-doc");
		outDir.mkdirs();
		File messagesFile = new File(outDir, "messages_en.properties");
		Files.deleteIfExists(messagesFile.toPath());

		String cp = System.getProperty("java.class.path");
		String[] docArgs = {
			"-sourcepath", FIXTURES,
			"-docletpath", cp,
			"-doclet", TLDoclet.class.getName(),
			"-d", outDir.getPath(),
			"-targetMessages", messagesFile.getPath(),
			PACKAGE,
		};

		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
			int result = ToolProvider.findFirst("javadoc").get().run(out, out, docArgs);
			_output = buffer.toString(StandardCharsets.UTF_8);
			assertEquals(_output, 0, result);
		}

		_messages = new Properties();
		try (InputStream in = Files.newInputStream(messagesFile.toPath())) {
			_messages.load(new InputStreamReader(in, StandardCharsets.UTF_8));
		} catch (IOException ex) {
			fail("No messages written: " + _output);
		}
	}

	/**
	 * An interface bound directly by a property is exported with its implementable methods.
	 */
	public void testDirectBinding() {
		String key = PACKAGE + ".Provider.create";
		assertEquals("Create", _messages.getProperty(key));
		assertEquals("Creates a value for the given context, see <i>Is transient</i>.",
			_messages.getProperty(key + ".tooltip"));
		assertEquals("The context of the new value.", _messages.getProperty(key + ".param.context.tooltip"));
		assertEquals("The number of values.", _messages.getProperty(key + ".param.count.tooltip"));
		assertEquals("The created value, a <i>callback</i>.", _messages.getProperty(key + ".return"));

		// Default methods can be implemented, static methods not.
		assertEquals("Whether the value of <i>Create</i> is not stored.",
			_messages.getProperty(PACKAGE + ".Provider.isTransient.return"));
		assertNull(_messages.getProperty(PACKAGE + ".Provider.none"));
	}

	/**
	 * Methods of a super interface in the run are keyed with the super interface.
	 */
	public void testSuperInterface() {
		String key = PACKAGE + ".BaseProvider.init";
		assertEquals("Initializes the provider.", _messages.getProperty(key + ".tooltip"));
		assertEquals("The name of the provider.", _messages.getProperty(key + ".param.name.tooltip"));
		assertNull(_messages.getProperty(PACKAGE + ".Provider.init"));
	}

	/**
	 * A list, array, or list with a format of its own whose entries are polymorphic
	 * configurations of an interface exports the interface.
	 */
	public void testMultipleValues() {
		assertExported("Listed");
		assertExported("ArrayEntry");
		assertExported("FormattedListed");
	}

	/**
	 * An instance-valued property or list exports its interface.
	 */
	public void testInstanceValued() {
		assertExported("Instance");
		assertExported("InstanceListed");
	}

	/**
	 * A redeclared method of {@link Object} and an overloaded default method do not prevent the
	 * export of an interface with a single abstract method.
	 */
	public void testObjectMethod() {
		assertExported("WithObjectMethod");
	}

	/**
	 * Only the methods a script implements are exported: abstract methods (also the abstract one
	 * of overloaded methods) and default methods, but no methods of {@link Object}, no methods
	 * hidden from scripts, no generic and no overloaded default methods.
	 */
	public void testImplementedMethods() {
		assertExported("MethodRule");
		assertEquals("Default method of MethodRule.",
			_messages.getProperty(PACKAGE + ".MethodRule.plainDefault.tooltip"));

		assertNoMethodKeys(PACKAGE + ".WithObjectMethod.equals");
		assertNoMethodKeys(PACKAGE + ".MethodRule.hiddenDefault");
		assertNoMethodKeys(PACKAGE + ".MethodRule.genericDefault");
		assertNoMethodKeys(PACKAGE + ".MethodRule.overloadedDefault");

		// The overloaded default method does not override the documentation of the abstract one.
		String overloaded = PACKAGE + ".WithObjectMethod.runWithObjectMethod";
		assertEquals("Operation of WithObjectMethod.", _messages.getProperty(overloaded + ".tooltip"));
		assertNull(_messages.getProperty(overloaded + ".param.other.tooltip"));
	}

	private void assertNoMethodKeys(String key) {
		for (String suffix : new String[] { "", ".tooltip", ".return", ".param.input.tooltip" }) {
			assertNull(key + suffix, _messages.getProperty(key + suffix));
		}
	}

	/**
	 * Properties that accept no script at runtime do not export their interface.
	 */
	public void testPropertyNotScriptable() {
		// Sub-interface of the polymorphic configuration.
		assertNotExported("Callback");
		// Map, list with key property.
		assertNotExported("Mapped");
		assertNotExported("Keyed");
		// Format of its own: single valued, list of instances.
		assertNotExported("Formatted");
		assertNotExported("FormattedInstance");
		// Value binding, derived property.
		assertNotExported("Bound");
		assertNotExported("DerivedValue");
		// Property annotated to accept no script.
		assertNotExported("PropertyExcluded");
		// Instance of a configured instance, interface property without instance format.
		assertNotExported("ConfiguredThing");
		assertNotExported("Plain");
	}

	/**
	 * Interfaces that cannot be implemented by a script are not exported.
	 */
	public void testInterfaceNotScriptable() {
		assertNotExported("Excluded");
		assertNull(_messages.getProperty(PACKAGE + ".ExcludedSub.runExcludedSub.return"));
		assertNotExported("Overloaded");
		assertNotExported("GenericMethod");
	}

	/**
	 * Interfaces with type parameters, interfaces without source and interfaces not referenced
	 * from a configuration property are not exported.
	 */
	public void testNotExported() {
		assertNull(_messages.getProperty(PACKAGE + ".Generic.runGeneric"));
		assertNull(_messages.getProperty(PACKAGE + ".Unused.runUnused"));
	}

	/**
	 * An interface that is configured in other modules only is exported, if it is marked.
	 */
	public void testMarkedInterface() {
		assertExported("MarkedInApp");
		assertNull(_messages.getProperty(PACKAGE + ".MarkedInApp"));
	}

	private void assertExported(String name) {
		assertEquals("The result of " + name + ".",
			_messages.getProperty(PACKAGE + "." + name + ".run" + name + ".return"));
	}

	private void assertNotExported(String name) {
		String key = PACKAGE + "." + name + ".run" + name;
		assertNull(key, _messages.getProperty(key));
		assertNull(key, _messages.getProperty(key + ".tooltip"));
		assertNull(key, _messages.getProperty(key + ".return"));
	}

	/**
	 * Only abstract getters of a configuration interface are properties: default methods and
	 * methods annotated with <code>@Factory</code> or <code>@External</code> get no label and
	 * tooltip keys, neither in the declaring nor in an inheriting interface.
	 */
	public void testPropertyGetters() {
		String type = PACKAGE + ".PropertyRule";
		assertEquals("Plain value", _messages.getProperty(type + ".plain-value"));
		assertEquals("The value of a property.", _messages.getProperty(type + ".plain-value.tooltip"));

		for (String owner : new String[] { type, PACKAGE + ".PropertyRuleSub" }) {
			for (String property : new String[] { "computed-value", "created", "external-value" }) {
				String key = owner + "." + property;
				assertNull(key, _messages.getProperty(key));
				assertNull(key, _messages.getProperty(key + ".tooltip"));
			}
		}
		assertEquals("Sub value", _messages.getProperty(PACKAGE + ".PropertyRuleSub.sub-value"));
	}

	/**
	 * Missing documentation of an implementable method is not reported.
	 */
	public void testNoWarnings() {
		assertFalse(_output, _output.contains("Missing description"));
		assertFalse(_output, _output.contains("Invalid configuration reference"));
		assertEquals("Undocumented", _messages.getProperty(PACKAGE + ".Provider.undocumented"));
	}

}
