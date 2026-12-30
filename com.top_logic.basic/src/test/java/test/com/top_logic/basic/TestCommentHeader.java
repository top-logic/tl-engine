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

	private File _file;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = Files.createTempDirectory("TestCommentHeader").toFile();
		File packageDir = new File(_dir, "foo");
		assertTrue(packageDir.mkdir());
		_file = new File(packageDir, "Foo.java");
	}

	@Override
	protected void tearDown() throws Exception {
		_file.delete();
		_file.getParentFile().delete();
		_dir.delete();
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

	/**
	 * An application that defines a pattern inherits the header of the engine from the test
	 * configuration of <code>tl-basic</code>.
	 */
	public void testPatternWithInheritedHeader() throws Exception {
		TestComment.Config config = read(
			"<config><copyright-header>Copyright (c) {year} Engine</copyright-header></config>", PATTERN);
		assertNotNull(config.getCopyrightHeader());

		write(PROPRIETARY_HEADER + SOURCE);
		assertEquals(List.of(), TestComment.check(_dir, config, true));

		String engineSource = "/* Copyright (c) 2021 Engine */\n" + SOURCE;
		write(engineSource);
		assertProblem(WRONG, TestComment.check(_dir, config, true));
		assertEquals(engineSource, readSource());
	}

	public void testNothingConfigured() throws Exception {
		assertAccepted("<config/>", "/* Some comment. */\n" + SOURCE);
		assertUnchanged("<config/>", "package foo;\nclass Foo {}\n", MISSING, true);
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
		return TestComment.check(_dir, options, repair);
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
