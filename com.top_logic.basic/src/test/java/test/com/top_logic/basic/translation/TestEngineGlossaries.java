/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.translation;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

/**
 * Checks the format of the DeepL glossary files of the engine in
 * <code>tl-parent-core/internal/glossaries</code>: two columns separated by a tab in each line, no
 * empty lines, no empty terms, no surrounding white space, and each source term once.
 */
public class TestEngineGlossaries extends TestCase {

	/** The folder of the glossary files, relative to the folder of this module. */
	private static final String GLOSSARY_DIR = "../tl-parent-core/internal/glossaries";

	private static final String EXTENSION = ".tsv";

	private static final String SEPARATOR = "\t";

	private static final List<String> GLOSSARIES = List.of("tl-en-de" + EXTENSION, "tl-de-en" + EXTENSION);

	/**
	 * Checks each glossary file of the engine.
	 */
	public void testFormat() throws IOException {
		File dir = new File(System.getProperty("basedir", "."), GLOSSARY_DIR);
		for (String name : GLOSSARIES) {
			checkFormat(new File(dir, name));
		}
	}

	private static void checkFormat(File file) throws IOException {
		assertTrue("Glossary missing: " + file.getAbsolutePath(), file.isFile());

		List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
		assertFalse("Empty glossary: " + file, lines.isEmpty());

		Set<String> sourceTerms = new HashSet<>();
		for (int n = 0; n < lines.size(); n++) {
			String line = lines.get(n);
			String location = file.getName() + ":" + (n + 1) + ": ";
			assertFalse(location + "Empty line.", line.isBlank());

			String[] columns = line.split(SEPARATOR, -1);
			assertEquals(location + "Not two columns separated by a tab: '" + line + "'", 2, columns.length);
			for (String term : columns) {
				assertFalse(location + "Empty term.", term.isBlank());
				assertEquals(location + "White space around term '" + term + "'.", term.strip(), term);
			}
			assertTrue(location + "Duplicate source term '" + columns[0] + "'.", sourceTerms.add(columns[0]));
		}
	}

}
