/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.docs.DocNode;
import com.top_logic.basic.docs.DocTree;
import com.top_logic.basic.docs.HelpDocs;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;

/**
 * Checks the application help of a module against its views, once per language of the help.
 *
 * <p>
 * The help of a language is read as the application shows it ({@link HelpDocs}): the pages of that
 * language, a page missing there taken from the default language. Each of its chapters and pages
 * must have a description, and each link and image must lead somewhere (see
 * {@link DocTree#check(java.util.Collection)}). Each page a view of the module names with its
 * attribute {@value ViewElement.Config#HELP} must exist.
 * </p>
 *
 * <p>
 * The languages are the folders below {@value #HELP_DIR} of the module the test runs in; a module
 * without a help of its own is checked in the default language, so that its views name no page
 * missing in the help of the modules it uses. A module with views or a help runs this test from its
 * test suite with a class whose {@code suite()} method returns {@link #suite(Class)} for itself.
 * </p>
 */
public class TestHelpPages extends TestCase {

	/**
	 * The directory of the help of the module, relative to the module directory the tests run in.
	 */
	public static final String HELP_DIR = "src/main/webapp" + HelpDocs.HELP_DIR;

	private final String _language;

	/**
	 * Creates a {@link TestHelpPages} for one language.
	 *
	 * @param language
	 *        The language of the help to check, {@code null} for the default language of the
	 *        application.
	 */
	public TestHelpPages(String language) {
		super(language == null ? "default language" : language);
		_language = language;
	}

	@Override
	protected void runTest() throws Throwable {
		Locale defaultLocale = ResourcesModule.getInstance().getDefaultLocale();
		Locale locale = _language == null ? defaultLocale : Locale.forLanguageTag(_language);
		DocTree help = DocTree.load(
			HelpDocs.sources(FileManager.getInstance(), HelpDocs.languages(locale, defaultLocale)));

		List<String> problems = new ArrayList<>(help.check(help.entries()));
		for (String viewRef : TestLoadViews.viewRefs(new File(TestLoadViews.VIEWS_DIR))) {
			String viewPath = ViewLoader.fullPath(viewRef);
			// Loading a class of the view may read session settings (e.g. the time zone).
			ViewElement.Config config =
				ThreadContext.inSystemContext(TestHelpPages.class, () -> ViewLoader.loadConfig(viewPath));
			String page = config.getHelp();
			if (page == null || page.isEmpty()) {
				continue;
			}
			DocNode node = help.find(page);
			if (node == null || node.getText() == null) {
				problems.add(viewRef + ": no help page '" + page + "'.");
			}
		}
		assertEquals("Problems in the help (" + getName() + ").", List.of(), problems);
	}

	/**
	 * The test checking the help of this module.
	 */
	public static Test suite() {
		return suite(TestHelpPages.class);
	}

	/**
	 * The test checking the help of the module the test runs in.
	 *
	 * @param owner
	 *        The test class in the module, naming the suite.
	 */
	public static Test suite(Class<?> owner) {
		TestSuite suite = new TestSuite(owner.getName());
		for (String language : languages()) {
			suite.addTest(new TestHelpPages(language));
		}
		if (suite.testCount() == 0) {
			suite.addTest(new TestHelpPages(null));
		}
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(suite,
			TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

	private static List<String> languages() {
		List<String> result = new ArrayList<>();
		File[] folders = new File(HELP_DIR).listFiles(File::isDirectory);
		if (folders != null) {
			for (File folder : folders) {
				result.add(folder.getName());
			}
		}
		result.sort(null);
		return result;
	}
}
