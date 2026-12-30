/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Year;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;

/**
 * Test for the check and the repair of the copyright header in {@link TestComment}.
 *
 * @see TestComment.Config#getCopyrightHeader()
 * @see TestComment.Config#getCopyrightPattern()
 */
@SuppressWarnings("javadoc")
public class TestCommentHeader extends AbstractTypedConfigurationTestCase {

	private static final String OPEN_SOURCE = """
		<config>
			<copyright-header>
				SPDX-FileCopyrightText: {year} (c) Müller &amp; Söhne &lt;info@example.com&gt;

				SPDX-License-Identifier: AGPL-3.0-only
			</copyright-header>
		</config>
		""";

	private static final String PROPRIETARY = """
		<config>
			<copyright-header>Copyright (c) {year} My Company. All Rights Reserved</copyright-header>
		</config>
		""";

	private static final String PATTERN = """
		<config>
			<copyright-pattern>\\W*Copyright \\(c\\) \\d{4} \\QMy Company\\E\\. All Rights Reserved</copyright-pattern>
		</config>
		""";

	private static final String EMPTY = "<config/>";

	private static final String ENGINE_HEADER = """
		/*
		 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
		 *
		 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
		 */
		""";

	private static final String OPEN_SOURCE_HEADER = """
		/*
		 * SPDX-FileCopyrightText: 2021 (c) Müller & Söhne <info@example.com>
		 *
		 * SPDX-License-Identifier: AGPL-3.0-only
		 */
		""";

	private static final String PROPRIETARY_HEADER = """
		/*
		 * Copyright (c) 2021 My Company. All Rights Reserved
		 */
		""";

	private static final String SOURCE = """
		package foo;

		import java.util.List;

		/**
		 * Some class with an umlaut: ä.
		 */
		public class Foo {
			// Empty.
		}
		""";

	private static final String WRONG = "The copyright comment is wrong.";

	private static final String MISSING = "The copyright comment is missing.";

	private File _dir;

	private File _sourceDir;

	private File _file;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = Files.createTempDirectory("TestCommentHeader").toFile();
		_sourceDir = new File(_dir, "src");
		File packageDir = new File(_sourceDir, "foo");
		assertTrue(packageDir.mkdirs());
		writePom("<groupId>com.example</groupId>");
		_file = new File(packageDir, "Foo.java");
	}

	@Override
	protected void tearDown() throws Exception {
		FileUtilities.deleteR(_dir);
		super.tearDown();
	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		return Collections.singletonMap("config",
			TypedConfiguration.getConfigurationDescriptor(TestComment.Config.class));
	}

	public void testMatchingHeader() throws Exception {
		assertAccepted(OPEN_SOURCE, OPEN_SOURCE_HEADER + SOURCE);
		assertAccepted(PROPRIETARY, PROPRIETARY_HEADER + SOURCE);
	}

	public void testLayoutOfComment() throws Exception {
		assertAccepted(PROPRIETARY, "/* Copyright (c) 2021 My Company. All Rights Reserved */\n" + SOURCE);
		assertAccepted(OPEN_SOURCE, OPEN_SOURCE_HEADER.replace(" *\n", "") + SOURCE);
		assertAccepted(OPEN_SOURCE, (OPEN_SOURCE_HEADER + SOURCE).replace("\n", "\r\n"));
	}

	public void testRangeOfYears() throws Exception {
		assertAccepted(PROPRIETARY, PROPRIETARY_HEADER.replace("2021", "2021-2026") + SOURCE);
		assertAccepted(PROPRIETARY, PROPRIETARY_HEADER.replace("2021", "2021 - 2026") + SOURCE);
		assertRejected(PROPRIETARY, PROPRIETARY_HEADER.replace("2021", "{year}") + SOURCE, WRONG);
	}

	public void testWrongHolder() throws Exception {
		assertRejected(OPEN_SOURCE, OPEN_SOURCE_HEADER.replace("Müller", "Meier") + SOURCE, WRONG);
		assertRejected(PROPRIETARY, PROPRIETARY_HEADER.replace("My Company", "Your Company") + SOURCE, WRONG);
	}

	public void testWrongLicense() throws Exception {
		assertRejected(OPEN_SOURCE, OPEN_SOURCE_HEADER.replace("AGPL-3.0-only", "MIT") + SOURCE, WRONG);
		assertRejected(OPEN_SOURCE, OPEN_SOURCE_HEADER.replace("AGPL-3.0-only", "AGPL-3.0-only OR MIT") + SOURCE,
			WRONG);
		assertRejected(OPEN_SOURCE, PROPRIETARY_HEADER + SOURCE, WRONG);
		assertRejected(PROPRIETARY, OPEN_SOURCE_HEADER + SOURCE, WRONG);
	}

	public void testMissingHeader() throws Exception {
		assertRejected(OPEN_SOURCE, SOURCE, MISSING);
	}

	public void testRepairKeepsYear() throws Exception {
		assertRepaired(OPEN_SOURCE, PROPRIETARY_HEADER + SOURCE, OPEN_SOURCE_HEADER + SOURCE);
		assertRepaired(PROPRIETARY, OPEN_SOURCE_HEADER.replace("2021", "2019-2021") + SOURCE,
			PROPRIETARY_HEADER.replace("2021", "2019-2021") + SOURCE);
	}

	public void testRepairWithoutYear() throws Exception {
		String expected = OPEN_SOURCE_HEADER.replace("2021", Year.now().toString()) + SOURCE;
		assertRepaired(OPEN_SOURCE, "/* No header. */\n" + SOURCE, expected);
		assertRepaired(OPEN_SOURCE, SOURCE, expected);
	}

	public void testNoRepairOfUnknownStart() throws Exception {
		// The first comment documents the class and must not be taken for the header.
		String source = "/** Some class. */\npublic class Foo {}\n";
		write(source);
		assertProblem("Cannot repair file due to unrecognized start text.", check(OPEN_SOURCE, true));
		assertEquals(source, readSource());
	}

	public void testNoRepairOfOtherEncoding() throws Exception {
		byte[] source = SOURCE.getBytes(StandardCharsets.ISO_8859_1);
		Files.write(_file.toPath(), source);
		assertProblem("not encoded in UTF-8", check(OPEN_SOURCE, true));
		assertEquals(new String(source, StandardCharsets.ISO_8859_1), readSource(StandardCharsets.ISO_8859_1));
	}

	public void testPattern() throws Exception {
		assertAccepted(PATTERN, PROPRIETARY_HEADER + SOURCE);
		for (boolean repair : new boolean[] { false, true }) {
			assertUnchanged(PATTERN, OPEN_SOURCE_HEADER + SOURCE, WRONG, repair);
			assertUnchanged(PATTERN, SOURCE, MISSING, repair);
		}
	}

	public void testPatternWinsOverHeader() throws Exception {
		TestComment.Config config = read(
			"<config><copyright-header>Copyright (c) {year} Other</copyright-header></config>", PATTERN);
		assertNotNull(config.getCopyrightHeader());

		write(PROPRIETARY_HEADER + SOURCE);
		assertEquals(List.of(), TestComment.check(_dir, _sourceDir, config, true));

		String otherSource = "/* Copyright (c) 2021 Other */\n" + SOURCE;
		write(otherSource);
		assertProblem(WRONG, TestComment.check(_dir, _sourceDir, config, true));
		assertEquals(otherSource, readSource());
	}

	/**
	 * An application without own setting does not get the header of the engine.
	 */
	public void testNothingConfigured() throws Exception {
		assertAccepted(EMPTY, "/* Some comment. */\n" + SOURCE);
		assertAccepted(EMPTY, SOURCE);
		assertRejected(EMPTY, "package foo;\nclass Foo {}\n", MISSING);

		for (String source : List.of(SOURCE, PROPRIETARY_HEADER + SOURCE, "package foo;\nclass Foo {}\n")) {
			assertUnchanged(EMPTY, source, "Configure the header of the module as <copyright-header>", true);
		}
	}

	public void testGroupInheritedFromParent() throws Exception {
		writePom("<parent><groupId>com.example</groupId><artifactId>p</artifactId><version>1</version></parent>");
		assertAccepted(EMPTY, SOURCE);

		writePom("<parent><groupId>com.top-logic</groupId><artifactId>p</artifactId><version>1</version></parent>");
		assertRejected(EMPTY, SOURCE, MISSING);

		writePom("<parent><groupId>com.top-logic</groupId><artifactId>p</artifactId><version>1</version></parent>"
			+ "<groupId>com.example</groupId>");
		assertAccepted(EMPTY, SOURCE);
	}

	public void testModuleOfEngine() throws Exception {
		writePom("<groupId>com.top-logic</groupId>");
		assertAccepted(EMPTY, ENGINE_HEADER + SOURCE);
		assertRejected(EMPTY, PROPRIETARY_HEADER + SOURCE, WRONG);
		assertRepaired(EMPTY, PROPRIETARY_HEADER + SOURCE, ENGINE_HEADER + SOURCE);

		// An own setting wins.
		assertRejected(PROPRIETARY, ENGINE_HEADER + SOURCE, WRONG);
		assertRepaired(PROPRIETARY, ENGINE_HEADER + SOURCE, PROPRIETARY_HEADER + SOURCE);
	}

	private void writePom(String coordinates) throws IOException {
		Files.writeString(new File(_dir, "pom.xml").toPath(),
			"<project><modelVersion>4.0.0</modelVersion>" + coordinates + "<artifactId>a</artifactId></project>",
			StandardCharsets.UTF_8);
	}

	private void assertAccepted(String config, String source) throws Exception {
		write(source);
		assertEquals(List.of(), check(config, false));
	}

	private void assertRejected(String config, String source, String message) throws Exception {
		assertUnchanged(config, source, message, false);
	}

	private void assertUnchanged(String config, String source, String message, boolean repair) throws Exception {
		write(source);
		assertProblem(message, check(config, repair));
		assertEquals(source, readSource());
	}

	private void assertRepaired(String config, String source, String expected) throws Exception {
		write(source);
		assertEquals(List.of(), check(config, true));
		assertEquals(expected, readSource().replace(System.lineSeparator(), "\n"));
		assertEquals(List.of(), check(config, false));
	}

	/**
	 * Checks that the only problem of the copyright header is the given one.
	 */
	private void assertProblem(String message, List<String> problems) {
		assertFalse("Expected: " + message, problems.isEmpty());
		assertTrue("Expected: " + message + ", found: " + problems, problems.get(0).contains(message));
	}

	private List<String> check(String config, boolean repair) throws ConfigurationException {
		TestComment.Config options = read(config);
		return TestComment.check(_dir, _sourceDir, options, repair);
	}

	private void write(String source) throws IOException {
		Files.writeString(_file.toPath(), source, StandardCharsets.UTF_8);
	}

	private String readSource() throws IOException {
		return readSource(StandardCharsets.UTF_8);
	}

	private String readSource(Charset encoding) throws IOException {
		return Files.readString(_file.toPath(), encoding);
	}

	/**
	 * The suite of this test.
	 */
	public static Test suite() {
		return suite(TestCommentHeader.class);
	}

}
