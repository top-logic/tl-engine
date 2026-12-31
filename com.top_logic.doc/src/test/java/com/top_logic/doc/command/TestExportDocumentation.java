/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.doc.command;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import junit.framework.Test;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.doc.DocumentationTestCase;
import com.top_logic.doc.export.DocumentationImporter;
import com.top_logic.doc.export.TLDocExportImportConstants;
import com.top_logic.doc.model.Page;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.Resources;

/**
 * Test for {@link AbstractExportDocumentationCommand}.
 */
public class TestExportDocumentation extends DocumentationTestCase {

	private Path _target;

	private AbstractExportDocumentationCommand _export;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_target = webapp().resolve("export");
		AbstractExportDocumentationCommand.Config config =
			TypedConfiguration.newConfigItem(AbstractExportDocumentationCommand.Config.class);
		config.setImplementationClass(ExportDocumentationAsZipCommand.class);
		_export = (AbstractExportDocumentationCommand) TypedConfigUtil.createInstance(config);
		doImport();
	}

	/** The generated content of a page is not written, its place in the documentation is. */
	public void testGeneratedContentIsNotWritten() {
		export();
		for (Locale locale : locales()) {
			assertTrue(Files.exists(file(locale, CHAPTER, TLDocExportImportConstants.CONTENT_FILE_NAME)));
			assertTrue(Files.exists(file(locale, FUNCTION, TLDocExportImportConstants.PROPERTIES_FILE_NAME)));
			assertFalse(Files.exists(file(locale, FUNCTION, TLDocExportImportConstants.CONTENT_FILE_NAME)));
		}
	}

	/** A page edited in the application is written, in the edited language only. */
	public void testEditedContentIsWritten() throws IOException {
		String edited = "<p>Edited</p>";
		edit(functionPage(), Locale.GERMAN, edited);
		export();

		Path german = file(Locale.GERMAN, FUNCTION, TLDocExportImportConstants.CONTENT_FILE_NAME);
		assertEquals(edited, Files.readString(german));
		assertFalse(Files.exists(file(Locale.ENGLISH, FUNCTION, TLDocExportImportConstants.CONTENT_FILE_NAME)));

		// The import prefers the exported file.
		writeFile(Locale.GERMAN, CHAPTER + "/" + FUNCTION + "/" + TLDocExportImportConstants.CONTENT_FILE_NAME,
			Files.readString(german));
		doImport();
		assertEquals(edited, content(functionPage(), Locale.GERMAN));
		assertTrue(content(functionPage(), Locale.ENGLISH).contains("Return value"));
	}

	/** The import of an exported part of the documentation does not change the pages above it. */
	public void testImportOfExportedPart() {
		export(functionPage());
		for (Locale locale : locales()) {
			assertFalse(Files.exists(file(locale, CHAPTER, TLDocExportImportConstants.PROPERTIES_FILE_NAME)));
			assertTrue(Files.exists(file(locale, FUNCTION, TLDocExportImportConstants.PROPERTIES_FILE_NAME)));
		}
		doImport(new DocumentationImporter(FileManager.markDirect(_target.toString())));
		for (Locale locale : locales()) {
			assertEquals("Chapter", Resources.getInstance(locale).getString(chapter().getTitle()));
			assertEquals("<p>Chapter</p>", content(chapter(), locale));
		}
	}

	private void export() {
		export(root());
	}

	private void export(Page page) {
		_export.export(_target, page, _export.new ExportArgs().setExportUnknownSource(true));
	}

	private Path file(Locale locale, String page, String name) {
		Path chapter = _target.resolve(locale.getLanguage()).resolve(CHAPTER);
		return (page.equals(CHAPTER) ? chapter : chapter.resolve(page)).resolve(name);
	}

	private static void doImport() {
		doImport(new DocumentationImporter());
	}

	private static void doImport(DocumentationImporter importer) {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			importer.doImport(new LogProtocol(TestExportDocumentation.class));
			tx.commit();
		}
	}

	public static Test suite() {
		return suite(TestExportDocumentation.class);
	}

}
