/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.form.values.edit.editor;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.layout.form.values.edit.editor.AcceptedTypesChecker;

/**
 * Test case for {@link AcceptedTypesChecker}.
 */
@SuppressWarnings("javadoc")
public class TestAcceptedTypesChecker extends BasicTestCase {

	public void testConcreteMimetype() {
		AcceptedTypesChecker jpg = new AcceptedTypesChecker(Collections.singleton("image/jpeg"));
		assertNull(jpg.checkFileName("foobar.jpg"));
		assertNull(jpg.checkFileName("foobar.jpeg"));
		assertNull(jpg.checkFileName("foobar.JPG"));
		assertNull(jpg.checkFileName("foobar.JPEG"));
		assertNotNull(jpg.checkFileName("foobar.png"));
		assertNotNull(jpg.checkFileName("foobar.PNG"));
	}

	public void testMimetypePattern() {
		AcceptedTypesChecker jpg = new AcceptedTypesChecker(Collections.singleton("image/*"));
		assertNull(jpg.checkFileName("foobar.jpg"));
		assertNull(jpg.checkFileName("foobar.jpeg"));
		assertNull(jpg.checkFileName("foobar.JPG"));
		assertNull(jpg.checkFileName("foobar.JPEG"));
		assertNull(jpg.checkFileName("foobar.png"));
		assertNull(jpg.checkFileName("foobar.PNG"));
	}

	public void testSimpleExt() {
		AcceptedTypesChecker jpg = new AcceptedTypesChecker(Collections.singleton("*.xml"));
		assertNull(jpg.checkFileName("foo.bar.xml"));
		assertNull(jpg.checkFileName("foo.bar.XML"));
		assertNotNull(jpg.checkFileName("foo.bar.JPG"));
	}

	public void testLongExt() {
		AcceptedTypesChecker jpg = new AcceptedTypesChecker(Collections.singleton("*.bar.xml"));
		assertNull(jpg.checkFileName("foo.bar.xml"));
		assertNull(jpg.checkFileName("foo.BAR.XML"));
		assertNotNull(jpg.checkFileName("foo.other.xml"));
		assertNotNull(jpg.checkFileName("foo.bar.JPG"));
	}

	public void testCustomExt() {
		AcceptedTypesChecker jpg = new AcceptedTypesChecker(Collections.singleton("*.myext"));
		assertNull(jpg.checkFileName("foo.myext"));
		assertNull(jpg.checkFileName("foo.MYEXT"));
		assertNotNull(jpg.checkFileName("foo.ext"));
	}

	public void testTypeNames() throws Exception {
		assertTypeNames(Locale.ENGLISH, List.of("PDF"), "application/pdf");
		assertTypeNames(Locale.GERMAN, List.of("PDF"), "application/pdf");
		assertTypeNames(Locale.ENGLISH, List.of("PNG", "JPEG", "GIF", "WebP", "PDF"),
			"image/png", "image/jpeg", "image/gif", "image/webp", "application/pdf");
	}

	public void testTypeNamesOfMimetypePatterns() throws Exception {
		assertTypeNames(Locale.ENGLISH, List.of("Images", "Texts", "Audio", "Videos"),
			"image/*", "text/*", "audio/*", "video/*");
		assertTypeNames(Locale.GERMAN, List.of("Bilder", "Texte", "Audio", "Videos"),
			"image/*", "text/*", "audio/*", "video/*");
	}

	public void testTypeNamesOfFilePatterns() throws Exception {
		assertTypeNames(Locale.ENGLISH, List.of("ZIP"), "*.zip");
		assertTypeNames(Locale.ENGLISH, List.of("MS Word"), "*.doc");
		// An unknown extension is named by itself, not as binary data.
		assertTypeNames(Locale.ENGLISH, List.of("MYEXT"), "*.myext");
		// A type without a name.
		assertTypeNames(Locale.ENGLISH, List.of("JS"), "*.js");
		// No pattern for an extension.
		assertTypeNames(Locale.ENGLISH, List.of("report.pdf"), "report.pdf");
	}

	public void testTypeNamesWithoutDuplicates() throws Exception {
		assertTypeNames(Locale.ENGLISH, List.of("MS Excel"), "application/vnd.ms-excel",
			"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "*.xls");
	}

	public void testTypeNamesOfUnknownType() throws Exception {
		assertTypeNames(Locale.ENGLISH, List.of("application/x-foo", "PDF"), "application/x-foo", "application/pdf");
	}

	public void testNoTypeNamesIfAllAccepted() throws Exception {
		assertTypeNames(Locale.ENGLISH, List.of(), "*/*");
		assertTypeNames(Locale.ENGLISH, List.of(), "*.*");
		assertTypeNames(Locale.ENGLISH, List.of(), "*");
		assertNull(new AcceptedTypesChecker(Collections.singleton("*")).checkFileName("foo.myext"));
		assertTypeNames(Locale.ENGLISH, List.of(), "application/pdf", "*/*");
		assertTypeNames(Locale.ENGLISH, List.of());
	}

	private static void assertTypeNames(Locale locale, List<String> expected, String... acceptedTypes)
			throws Exception {
		executeInLocale(locale,
			() -> assertEquals(expected, AcceptedTypesChecker.typeNames(Arrays.asList(acceptedTypes))));
	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(
				ServiceTestSetup.createSetup(TestAcceptedTypesChecker.class, MimeTypesModule.Module.INSTANCE));
	}
}
