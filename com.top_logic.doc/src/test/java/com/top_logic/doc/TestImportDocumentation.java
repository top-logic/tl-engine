/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.doc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import junit.framework.Test;

import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.doc.export.DocumentationImporter;
import com.top_logic.doc.export.TLDocExportImportConstants;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.Transaction;

/**
 * Test for {@link ImportDocumentation}.
 *
 * <p>
 * An import overwrites the content of all pages, so an edited page shows whether an import happened.
 * </p>
 */
public class TestImportDocumentation extends DocumentationTestCase {

	private static final String EDITED = "<p>Edited</p>";

	/** Help texts replacing those of the functions, by language. */
	private final Map<Locale, String> _helpTexts = new HashMap<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		setProperty(ImportDocumentation.LAST_IMPORT_TIME_PROPERTY, null);
		setProperty(ImportDocumentation.GENERATED_CONTENT_HASH_PROPERTY, null);
	}

	/** The help texts of the functions are generated in the language of the page. */
	public void testFirstImport() {
		performImport();
		assertEquals("<p>Chapter</p>", content(chapter(), Locale.ENGLISH));
		assertTrue(content(functionPage(), Locale.ENGLISH).contains("Return value"));
		assertTrue(content(functionPage(), Locale.GERMAN).contains("Rückgabewert"));
	}

	/** Nothing is imported, if neither a file nor a help text has changed. */
	public void testUnchanged() {
		performImport();
		assertImported(false);
	}

	/** A newer file is imported. */
	public void testChangedFile() throws IOException {
		performImport();
		Path file = writeFile(Locale.ENGLISH, CHAPTER + "/" + TLDocExportImportConstants.CONTENT_FILE_NAME, "<p>New</p>");
		Files.setLastModifiedTime(file,
			FileTime.from(Files.getLastModifiedTime(file).toInstant().plus(Duration.ofMinutes(1))));

		assertImported(true);
		assertEquals("<p>New</p>", content(chapter(), Locale.ENGLISH));
		assertImported(false);
	}

	/** A changed help text is imported, in whichever language it has changed. */
	public void testChangedHelpText() {
		performImport();
		for (Locale locale : locales()) {
			_helpTexts.put(locale, "<p>New " + locale.getLanguage() + "</p>");
			assertImported(true);
			assertEquals(_helpTexts.get(locale), content(functionPage(), locale));
			assertImported(false);
		}
	}

	/** An installation without a stored digest imports once. */
	public void testMissingHash() throws SQLException {
		performImport();
		setProperty(ImportDocumentation.GENERATED_CONTENT_HASH_PROPERTY, null);
		assertImported(true);
		assertImported(false);
	}

	/** The content of a file is no generated content, also for a page with the name of a function. */
	public void testHashIgnoresFiles() throws IOException {
		String before = importer().getGeneratedContentHash();
		assertEquals(before, importer().getGeneratedContentHash());

		for (Locale locale : locales()) {
			writeFile(locale, CHAPTER + "/" + FUNCTION + "/" + TLDocExportImportConstants.CONTENT_FILE_NAME, "<p>File</p>");
		}
		String withFile = importer().getGeneratedContentHash();
		assertFalse(before.equals(withFile));
		_helpTexts.put(Locale.ENGLISH, "<p>New</p>");
		assertEquals(withFile, importer().getGeneratedContentHash());
	}

	/** A language without documentation does not prevent the import of the following ones. */
	public void testLanguageWithoutDocumentation() {
		DocumentationImporter importer = importer();
		List<Locale> missing = new ArrayList<>();
		importer.setMissingDocumentationHandler(missing::add);
		importer.setImportLocales(Locale.FRENCH, Locale.GERMAN);
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			importer.doImport(new LogProtocol(TestImportDocumentation.class));
			tx.commit();
		}
		assertEquals(List.of(Locale.FRENCH), missing);
		assertEquals("<p>Chapter</p>", content(chapter(), Locale.GERMAN));
	}

	private void assertImported(boolean expected) {
		edit(chapter(), Locale.GERMAN, EDITED);
		performImport();
		assertEquals(expected ? "<p>Chapter</p>" : EDITED, content(chapter(), Locale.GERMAN));
	}

	private void performImport() {
		new ImportDocumentation() {
			@Override
			protected DocumentationImporter createImporter(String rootPath) {
				return importer();
			}
		}.perform();
	}

	private DocumentationImporter importer() {
		return new DocumentationImporter() {
			@Override
			protected Optional<String> generateContent(Locale locale, String pageName) {
				return super.generateContent(locale, pageName)
					.map(content -> _helpTexts.getOrDefault(locale, content));
			}
		};
	}

	private static void setProperty(String property, String value) throws SQLException {
		ConnectionPool pool = KBUtils.getConnectionPool(kb());
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, property, value);
			connection.commit();
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	public static Test suite() {
		return suite(TestImportDocumentation.class);
	}

}
