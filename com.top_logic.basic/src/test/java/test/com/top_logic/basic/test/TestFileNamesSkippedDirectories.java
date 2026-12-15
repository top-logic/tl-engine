/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import org.junit.Assume;

import test.com.top_logic.basic.BasicTestSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.file.FileNameConvention;

/**
 * Test of the directories {@link TestFileNames} skips, based on the {@link FileNameConvention} of
 * the application configuration.
 */
public class TestFileNamesSkippedDirectories extends TestCase {

	/** A file name violating the rule against non-cross-platform compatible characters. */
	private static final String INVALID_NAME = "Währungen.xlsx";

	private Path _root;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_root = Files.createTempDirectory("TestFileNamesSkippedDirectories");
		try {
			_root.resolve(INVALID_NAME);
		} catch (InvalidPathException ex) {
			Assume.assumeNoException("The file system cannot represent the test file name.", ex);
		}
	}

	@Override
	protected void tearDown() throws Exception {
		FileUtilities.deleteR(_root.toFile());
		super.tearDown();
	}

	/**
	 * Files in the directories skipped by default are not checked, in any depth.
	 */
	public void testDefaultSkippedDirectories() throws IOException {
		createInvalidFile(".playwright-mcp");
		createInvalidFile("target");
		createInvalidFile("node_modules");
		createInvalidFile("node");
		createInvalidFile("tmp");
		createInvalidFile("src/main/frontend/node_modules/some-package");
		createInvalidFile("sub-module/target/classes");

		assertEquals(List.of(), TestFileNames.findViolations(_root, defaultConfig()));
	}

	/**
	 * Files in a source folder are checked.
	 */
	public void testSourceFoldersChecked() throws IOException {
		assertViolation(defaultConfig(), "src/main/webapp");
		assertViolation(defaultConfig(), "react-src");
		assertViolation(defaultConfig(), "deploy");
	}

	/**
	 * A directory name added in the configuration is skipped.
	 */
	public void testAdditionalSkippedDirectory() throws IOException {
		createInvalidFile("downloads");
		assertEquals(1, TestFileNames.findViolations(_root, defaultConfig()).size());

		FileNameConvention config = defaultConfig();
		List<String> skipped = new ArrayList<>(config.getSkippedDirectories());
		skipped.add("downloads");
		config.update(config.descriptor().getProperty(FileNameConvention.SKIPPED_DIRECTORIES), skipped);

		assertEquals(List.of(), TestFileNames.findViolations(_root, config));
	}

	/**
	 * With {@link FileNameConvention#getSkipDotDirectories()} switched off, a directory whose name
	 * starts with a dot is checked.
	 */
	public void testDotDirectoriesCheckedWhenSwitchedOff() throws IOException {
		FileNameConvention config = defaultConfig();
		config.update(config.descriptor().getProperty(FileNameConvention.SKIP_DOT_DIRECTORIES), false);

		assertViolation(config, ".playwright-mcp");
	}

	private void assertViolation(FileNameConvention config, String dir) throws IOException {
		Path file = createInvalidFile(dir);
		List<String> violations = TestFileNames.findViolations(_root, config);
		assertEquals(violations.toString(), 1, violations.size());
		assertTrue(violations.get(0), violations.get(0).endsWith("Path: " + _root.relativize(file)));
		Files.delete(file);
	}

	private Path createInvalidFile(String dir) throws IOException {
		Path parent = _root.resolve(dir);
		Files.createDirectories(parent);
		return Files.createFile(parent.resolve(INVALID_NAME));
	}

	private static FileNameConvention defaultConfig() {
		return TypedConfiguration.copy(ApplicationConfig.getInstance().getConfig(FileNameConvention.class));
	}

	/** Creates a suite with all the tests wrapped in the necessary setups. */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(TestFileNamesSkippedDirectories.class);
	}

}
