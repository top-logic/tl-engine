/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.io.file;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.ListBinding;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;

/**
 * The conventions for file names in <i>TopLogic</i> based projects.
 * <p>
 * These conventions are tested by <code>TestFileNames</code>. But as that is a test class, it
 * cannot be linked here. And this configuration cannot be moved to the test package, as the test
 * configurations are not inherited: The same configuration had to be copied to each single project.
 * </p>
 * <p>
 * The test checks every file of the module directory except those in
 * {@link #getSkippedDirectories() skipped directories} and, if
 * {@link #getSkipDotDirectories()} is set, in directories whose name starts with a dot. These
 * directories contain local files that are not part of the sources, e.g. build output, downloads
 * of tools or local databases.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public interface FileNameConvention extends ConfigurationItem {

	/** Property name of {@link #getRules()}. */
	String RULES = "rules";

	/** Property name of {@link #getSkippedDirectories()}. */
	String SKIPPED_DIRECTORIES = "skipped-directories";

	/** Element name of an entry of {@link #getSkippedDirectories()}. */
	String DIRECTORY = "directory";

	/** Attribute name of the directory name in an entry of {@link #getSkippedDirectories()}. */
	String DIRECTORY_NAME = "name";

	/** Property name of {@link #getSkipDotDirectories()}. */
	String SKIP_DOT_DIRECTORIES = "skip-dot-directories";

	/** The rules that this test checks. */
	@Name(RULES)
	@DefaultContainer
	@Key(FileNameRule.NAME_ATTRIBUTE)
	Map<String, FileNameRule> getRules();

	/**
	 * Names of directories whose contents are not checked.
	 * <p>
	 * A directory with one of these names is skipped in any depth below the module directory,
	 * together with everything it contains. Such directories contain local files that are not part
	 * of the sources, e.g. build output.
	 * </p>
	 */
	@Name(SKIPPED_DIRECTORIES)
	@ListBinding(tag = DIRECTORY, attribute = DIRECTORY_NAME)
	List<String> getSkippedDirectories();

	/**
	 * Whether directories whose name starts with a dot are skipped together with everything they
	 * contain.
	 * <p>
	 * Such directories contain tool settings and local files, e.g. a workspace Maven repository or
	 * downloads of tools.
	 * </p>
	 */
	@Name(SKIP_DOT_DIRECTORIES)
	@BooleanDefault(true)
	boolean getSkipDotDirectories();

}
