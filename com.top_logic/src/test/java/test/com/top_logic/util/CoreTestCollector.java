/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.util;

import java.io.File;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.util.TestCollector;

/**
 * {@link TestCollector} for tests depending on the "com.top_logic" module.
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public class CoreTestCollector implements TestCollector {

	@Override
	public void addModuleIndependentTests(TestSuite suite) {
		suite.addTest(TestResourceTemplates.suite());
		suite.addTest(TestConsistentMigrationScripts.suite());
		suite.addTest(TestClassicConfiguration.suite());
	}

	@Override
	public void addTestForDirectory(TestSuite suite, File testDir, boolean recursive) {
		// No tests are derived from a directory.
	}

	@Override
	public Test getTestsForFile(File targetFile) {
		return null;
	}

}
