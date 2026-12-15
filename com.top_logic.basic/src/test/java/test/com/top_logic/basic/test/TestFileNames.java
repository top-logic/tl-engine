/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.test;

import static com.top_logic.basic.StringServices.*;
import static com.top_logic.basic.col.filter.FilterFactory.*;
import static java.util.stream.Collectors.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.BasicTestSetup;
import test.com.top_logic.basic.DeactivatedTest;
import test.com.top_logic.basic.util.AbstractBasicTestAll;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.io.file.FileNameConvention;
import com.top_logic.basic.io.file.FileNameRule;

/**
 * Tests all file names against a configurable set of {@link FileNameRule}.
 * 
 * <p>
 * Checks the module directory without the directories that contain only local files, see
 * {@link FileNameConvention#getSkippedDirectories()}.
 * </p>
 */
@DeactivatedTest("Prevent duplicate execution: This is a test that should be run for every project. Such Tests are run via the TestAll, which explizitly calls such tests.")
public class TestFileNames extends TestCase {

	/** To test the whole workspace, set this to true. */
	private static final boolean TEST_COMPLETE_WORKSPACE = false;

	/**
	 * Only that many failures are reported at maximum.
	 * <p>
	 * If more than that many failures are found, something else went probably wrong. For example a
	 * {@link FileNameRule} might be wrong and fail for each file.
	 * </p>
	 */
	private static final long MAX_FAILURES = 1000;

	/** The single test in this {@link TestCase}. */
	public void testAllFilesAndRules() {
		List<String> failures = findViolations(getProjectPath(), getConfig());
		if (!failures.isEmpty()) {
			fail("The following files do not comply with the file name rules for this project: "
				+ String.join(LINE_BREAK, failures)
				+ "\nNote: Only the first " + MAX_FAILURES + " failures will be reported.");
		}
	}

	/**
	 * Checks the names of all files below the given root against the rules of the given
	 * {@link FileNameConvention}.
	 * 
	 * @param root
	 *        The directory to check, typically the module directory. Is not allowed to be null.
	 * @param config
	 *        The rules to check and the directories to skip. Is not allowed to be null.
	 * @return The error messages of the files that do not comply with a rule, at most
	 *         {@link #MAX_FAILURES}. Empty, if all files comply.
	 */
	public static List<String> findViolations(Path root, FileNameConvention config) {
		Collection<FileNameRule> rules = config.getRules().values();
		return listFiles(root, config)
			.parallelStream()
			/* The "relativize" is necessary for two reason: The local file name is not enough,
			 * because the rules or their exceptions might be specific to folders. For example:
			 * Ignore files in "dist". And the absolute path is too much, as the path to the
			 * workspace does not have to comply with the file name rules. */
			.map(root::relativize)
			.flatMap(path -> rules.stream().map(rule -> new FileNameTest(rule, path)))
			.filter(not(FileNameTest::compliesWithRule))
			.filter(not(FileNameTest::isException))
			.limit(MAX_FAILURES)
			.map(FileNameTest::createErrorMessage)
			.collect(toList());
	}

	/**
	 * All files and directories below the given root, without the directories skipped by the given
	 * {@link FileNameConvention} and their contents.
	 * 
	 * <p>
	 * A skipped directory is not descended into at all, so that large local directories such as
	 * <code>node_modules</code> cost nothing. The root itself is never skipped.
	 * </p>
	 * 
	 * @see FileNameConvention#getSkippedDirectories()
	 * @see FileNameConvention#getSkipDotDirectories()
	 */
	public static List<Path> listFiles(Path root, FileNameConvention config) {
		Set<String> skippedNames = new HashSet<>(config.getSkippedDirectories());
		boolean skipDotDirectories = config.getSkipDotDirectories();
		List<Path> result = new ArrayList<>();
		try {
			Files.walkFileTree(root, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
					if (!dir.equals(root)) {
						String name = dir.getFileName().toString();
						if (skippedNames.contains(name) || (skipDotDirectories && name.startsWith("."))) {
							return FileVisitResult.SKIP_SUBTREE;
						}
					}
					result.add(dir);
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
					result.add(file);
					return FileVisitResult.CONTINUE;
				}
			});
		} catch (IOException ex) {
			throw new UncheckedIOException("Failed to list the files below '" + root + "'.", ex);
		}
		return result;
	}

	private FileNameConvention getConfig() {
		return ApplicationConfig.getInstance().getConfig(FileNameConvention.class);
	}

	private Path getProjectPath() {
		Path projectPath = AbstractBasicTestAll.MODULE_LAYOUT.getModuleDir().toPath();
		if (TEST_COMPLETE_WORKSPACE) {
			return projectPath.getParent();
		}
		return projectPath;
	}

	/** Creates a suite with all the tests wrapped in the necessary setups. */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(TestFileNames.class);
	}

}
