/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.doc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.MultiFileManager;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.doc.export.TLDocExportImportConstants;
import com.top_logic.doc.model.Page;
import com.top_logic.doc.model.TLDocFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.i18n.I18NStructuredText;

/**
 * Base class of the tests that import documentation files from a directory of their own.
 *
 * <p>
 * The directory {@link #webapp()} takes the place of the web application of the module.
 * </p>
 */
public abstract class DocumentationTestCase extends AbstractSearchExpressionTest {

	/** Name of a page whose content is delivered in a file. */
	protected static final String CHAPTER = "TestDocumentationChapter";

	/** Name of a page below {@link #CHAPTER} that describes a TL-Script function. */
	protected static final String FUNCTION = "filter";

	private FileManager _before;

	private Path _webapp;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_webapp = BasicTestCase.createdCleanTestDir(getClass().getSimpleName()).toPath();
		for (Locale locale : locales()) {
			writeFile(locale, CHAPTER + "/" + TLDocExportImportConstants.PROPERTIES_FILE_NAME,
				"title=Chapter\nuuid=test-documentation-chapter\n");
			writeFile(locale, CHAPTER + "/" + TLDocExportImportConstants.CONTENT_FILE_NAME, "<p>Chapter</p>");
			writeFile(locale, CHAPTER + "/" + FUNCTION + "/" + TLDocExportImportConstants.PROPERTIES_FILE_NAME,
				"title=Filter\nuuid=test-documentation-filter\n");
		}
		_before = FileManager.setInstance(MultiFileManager.createMultiFileManager(_webapp));
	}

	@Override
	protected void tearDown() throws Exception {
		FileManager.setInstance(_before);
		try (Transaction tx = begin()) {
			for (Page page : List.copyOf(root().getChildren())) {
				page.tDelete();
			}
			tx.commit();
		}
		FileUtilities.deleteR(_webapp.toFile());
		super.tearDown();
	}

	/** The languages of the test. */
	protected static List<Locale> locales() {
		return List.of(Locale.ENGLISH, Locale.GERMAN);
	}

	/** The directory providing the files of the documentation. */
	protected Path webapp() {
		return _webapp;
	}

	/** Writes a file of the documentation in the given language. */
	protected Path writeFile(Locale locale, String name, String content) throws IOException {
		Path file = _webapp.resolve(TLDocExportImportConstants.ROOT_PATH).resolve(locale.getLanguage()).resolve(name);
		Files.createDirectories(file.getParent());
		return Files.write(file, content.getBytes(StandardCharsets.UTF_8));
	}

	/** The page {@link #CHAPTER}. */
	protected static Page chapter() {
		return child(root(), CHAPTER);
	}

	/** The page {@link #FUNCTION}. */
	protected static Page functionPage() {
		return child(chapter(), FUNCTION);
	}

	private static Page child(Page parent, String name) {
		return parent.getChildren().stream().filter(page -> name.equals(page.getName())).findFirst().get();
	}

	/** The content of the given page in the given language. */
	protected static String content(Page page, Locale locale) {
		return page.getContent().localizeStrict(locale).getSourceCode();
	}

	/** Changes the content of the given page the way a user edits it in the application. */
	protected static void edit(Page page, Locale locale, String content) {
		try (Transaction tx = begin()) {
			I18NStructuredText before = page.getContent();
			page.setContent(new I18NStructuredText(
				locales().stream().collect(Collectors.toMap(language -> language,
					language -> language.equals(locale) ? new StructuredText(content)
						: before.localizeStrict(language)))));
			tx.commit();
		}
	}

	/** The root of the documentation. */
	protected static Page root() {
		return TLDocFactory.getInstance().getRootSingleton();
	}

	private static Transaction begin() {
		return kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

}
