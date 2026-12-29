/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.build.doclet;

import java.io.ByteArrayOutputStream;
import java.io.File;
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
 * Test for the labels of configuration properties that are declared in another module.
 *
 * <p>
 * Compiles the fixtures in <code>src/test/fixtures/label/library</code> and runs the
 * {@link TLDoclet} on <code>src/test/fixtures/label/module</code> with the compiled classes on the
 * class path.
 * </p>
 */
public class TestInheritedLabel extends TestCase {

	private static final String FIXTURES = "src/test/fixtures/label";

	private static final String CONFIG_FIXTURES = "src/test/fixtures/scriptable";

	private static final String LIBRARY = "/test/label/library/";

	private static final String PACKAGE = "test.label.module";

	private Properties _messages;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		File outDir = new File("target/test-inherited-label");
		File classesDir = new File(outDir, "classes");
		classesDir.mkdirs();
		File messagesFile = new File(outDir, "messages_en.properties");
		Files.deleteIfExists(messagesFile.toPath());

		run("javac",
			"-sourcepath", CONFIG_FIXTURES,
			"-d", classesDir.getPath(),
			FIXTURES + "/library" + LIBRARY + "PlainNamed.java",
			FIXTURES + "/library" + LIBRARY + "NamedConfig.java");

		run("javadoc",
			"-sourcepath", FIXTURES + "/module",
			"-classpath", classesDir.getPath(),
			"-docletpath", System.getProperty("java.class.path"),
			"-doclet", TLDoclet.class.getName(),
			"-d", outDir.getPath(),
			"-targetMessages", messagesFile.getPath(),
			PACKAGE);

		_messages = new Properties();
		try (InputStream in = Files.newInputStream(messagesFile.toPath())) {
			_messages.load(new InputStreamReader(in, StandardCharsets.UTF_8));
		}
	}

	private static void run(String tool, String... args) {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
			int result = ToolProvider.findFirst(tool).get().run(out, out, args);
			assertEquals(buffer.toString(StandardCharsets.UTF_8), 0, result);
		}
	}

	/**
	 * A redeclared property has no label of its own, which would hide a customized label of the
	 * declaring configuration.
	 */
	public void testRedeclaredProperty() {
		assertEquals("Own value", _messages.getProperty(PACKAGE + ".RedeclaringConfig.own-value"));
		assertNull(_messages.getProperty(PACKAGE + ".RedeclaringConfig.name"));
	}

	/**
	 * A property has a label in the first configuration declaring it, if the method is inherited
	 * from an interface that is no configuration.
	 */
	public void testMethodOfPlainInterface() {
		assertEquals("Name", _messages.getProperty(PACKAGE + ".DeclaringConfig.name"));
	}

}
