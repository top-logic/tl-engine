/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.generate;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Year;

import junit.framework.TestCase;

import com.top_logic.basic.io.FileUtilities;

/**
 * Test for the copyright header a {@link FileGenerator} writes.
 *
 * @see CopyrightHeader#forGeneratedFile(File)
 */
@SuppressWarnings("javadoc")
public class TestCopyrightHeader extends TestCase {

	private static final String YEAR = Year.now().toString();

	private static final String CONTENTS = "package foo;\n";

	private static final String CONFIG = """
		<application xmlns:config="http://www.top-logic.com/ns/config/6.0">
			<configs>
				<config config:interface="test.com.top_logic.basic.TestComment$Config">
					<copyright-header>
						SPDX-FileCopyrightText: {year} (c) Müller &amp; Söhne

						SPDX-License-Identifier: AGPL-3.0-only
					</copyright-header>
				</config>
			</configs>
		</application>
		""";

	private File _moduleDir;

	private String _headerBefore;

	private String _holderBefore;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_moduleDir = Files.createTempDirectory("TestCopyrightHeader").toFile();
		_headerBefore = System.getProperty(FileGenerator.COPYRIGHT_HEADER_PROPERTY);
		_holderBefore = System.getProperty(FileGenerator.COPYRIGHT_HOLDER_PROPERTY);
		System.clearProperty(FileGenerator.COPYRIGHT_HEADER_PROPERTY);
		System.clearProperty(FileGenerator.COPYRIGHT_HOLDER_PROPERTY);
	}

	@Override
	protected void tearDown() throws Exception {
		restore(FileGenerator.COPYRIGHT_HEADER_PROPERTY, _headerBefore);
		restore(FileGenerator.COPYRIGHT_HOLDER_PROPERTY, _holderBefore);
		FileUtilities.deleteR(_moduleDir);
		super.tearDown();
	}

	private static void restore(String property, String value) {
		if (value == null) {
			System.clearProperty(property);
		} else {
			System.setProperty(property, value);
		}
	}

	public void testConfiguredHeader() throws IOException {
		write("pom.xml", pom("com.example"));
		write("src/test/webapp/WEB-INF/conf/app.test.config.xml", CONFIG);

		assertEquals("/*\n * SPDX-FileCopyrightText: " + YEAR + " (c) Müller & Söhne\n * \n"
			+ " * SPDX-License-Identifier: AGPL-3.0-only\n */\n" + CONTENTS, generate());
	}

	public void testModuleOfEngine() throws IOException {
		write("pom.xml", pom("com.top-logic"));

		assertEquals("/*\n * SPDX-FileCopyrightText: " + YEAR
			+ " (c) Business Operation Systems GmbH <info@top-logic.com>\n * \n"
			+ " * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0\n */\n" + CONTENTS, generate());
	}

	public void testNoHeaderOfEngineInOtherModule() throws IOException {
		write("pom.xml", pom("com.example"));

		assertEquals(CONTENTS, generate());
	}

	public void testHolder() throws IOException {
		write("pom.xml", pom("com.example"));
		write("src/test/webapp/WEB-INF/conf/app.test.config.xml", CONFIG);
		System.setProperty(FileGenerator.COPYRIGHT_HOLDER_PROPERTY, "My Company");

		assertEquals("/*\n * Copyright (c) " + YEAR + " My Company. All Rights Reserved\n */\n" + CONTENTS, generate());
	}

	public void testHeaderProperty() throws IOException {
		write("pom.xml", pom("com.example"));
		System.setProperty(FileGenerator.COPYRIGHT_HOLDER_PROPERTY, "My Company");
		for (String year : new String[] { "{year}", "${year}" }) {
			System.setProperty(FileGenerator.COPYRIGHT_HEADER_PROPERTY, "First " + year + "\nSecond");

			assertEquals("/*\n * First " + YEAR + "\n * Second\n */\n" + CONTENTS, generate());
		}
	}

	public void testFileKeptIfConfigurationIsBroken() throws IOException {
		write("pom.xml", pom("com.example"));
		write("src/test/webapp/WEB-INF/conf/app.test.config.xml", "<application>");
		write("src/main/java/foo/Foo.java", "old");
		try {
			generate();
			fail("Expected failure.");
		} catch (IOException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("app.test.config.xml"));
		}
		assertEquals("old", Files.readString(file("src/main/java/foo/Foo.java").toPath()));
	}

	private String generate() throws IOException {
		File file = file("src/main/java/foo/Foo.java");
		new FileGenerator(JavaFile.INSTANCE) {
			@Override
			public String fileName() {
				return file.getName();
			}

			@Override
			protected void writeContents() {
				line("package foo;");
			}
		}.generate(file);
		return Files.readString(file.toPath()).replace(System.lineSeparator(), "\n");
	}

	private static String pom(String group) {
		return "<project><modelVersion>4.0.0</modelVersion><groupId>" + group
			+ "</groupId><artifactId>a</artifactId></project>";
	}

	private void write(String path, String contents) throws IOException {
		Files.writeString(file(path).toPath(), contents);
	}

	private File file(String path) {
		File file = new File(_moduleDir, path);
		file.getParentFile().mkdirs();
		return file;
	}

}
