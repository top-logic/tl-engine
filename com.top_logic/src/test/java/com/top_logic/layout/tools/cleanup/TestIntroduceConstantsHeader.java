/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.tools.cleanup;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import junit.framework.TestCase;

import com.top_logic.basic.generate.CopyrightHeader;
import com.top_logic.basic.io.FileUtilities;

/**
 * Test for the copyright header of the files {@link IntroduceI18NConstants} and
 * {@link IntroduceIconConstants} create.
 *
 * @see CopyrightHeader#forGeneratedFile(File)
 */
@SuppressWarnings("javadoc")
public class TestIntroduceConstantsHeader extends TestCase {

	private static final String PACKAGE = "package foo;";

	private File _moduleDir;

	private File _packageDir;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_moduleDir = Files.createTempDirectory("TestIntroduceConstantsHeader").toFile();
		_packageDir = new File(_moduleDir, "src/main/java/foo");
		assertTrue(_packageDir.mkdirs());
	}

	@Override
	protected void tearDown() throws Exception {
		FileUtilities.deleteR(_moduleDir);
		super.tearDown();
	}

	public void testModuleOfEngine() throws IOException {
		assertStart("com.top-logic", CopyrightHeader.defaultHeader(new File(".")).toComment());
	}

	public void testOtherModule() throws IOException {
		assertStart("com.example", "");
	}

	private void assertStart(String group, String header) throws IOException {
		Files.writeString(new File(_moduleDir, "pom.xml").toPath(), "<project><modelVersion>4.0.0</modelVersion><groupId>"
			+ group + "</groupId><artifactId>a</artifactId></project>");

		String constants =
			IntroduceI18NConstants.loadI18N(IntroduceI18NConstants.i18nFile(_packageDir)).getContent();
		assertTrue(constants, constants.startsWith(header + PACKAGE));

		String icons =
			IntroduceIconConstants.loadDefinitions(IntroduceIconConstants.definitionFile(_packageDir)).getContent();
		assertTrue(icons, icons.startsWith(header + PACKAGE));
	}

}
