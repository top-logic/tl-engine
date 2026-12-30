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
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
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

	public void testHtmlExtension() {
		AcceptedTypesChecker pdf = new AcceptedTypesChecker(Collections.singleton(".pdf"));
		assertNull(pdf.checkFileName("foo.pdf"));
		assertNull(pdf.checkFileName("foo.bar.PDF"));
		assertNotNull(pdf.checkFileName("foo.xml"));
		assertNotNull(pdf.checkFileName("foopdf"));
		assertNotNull(pdf.checkFileName("foo.pdf.exe"));
		assertNull(new AcceptedTypesChecker(Collections.singleton(".PDF")).checkFileName("foo.pdf"));
	}

	public void testCompleteFileName() {
		AcceptedTypesChecker report = new AcceptedTypesChecker(Collections.singleton("report.pdf"));
		assertNull(report.checkFileName("Report.PDF"));
		assertNotNull(report.checkFileName("other-report.pdf"));
	}

	public void testMimetypeIgnoresCase() {
		assertNull(new AcceptedTypesChecker(Collections.singleton("Image/JPEG")).checkFileName("foo.jpg"));
		assertNull(new AcceptedTypesChecker(Collections.singleton("IMAGE/*")).checkFileName("foo.jpg"));
		assertNotNull(new AcceptedTypesChecker(Collections.singleton("IMAGE/*")).checkFileName("foo.pdf"));
	}

	public void testFileAcceptedByName() {
		AcceptedTypesChecker pdf = new AcceptedTypesChecker(Collections.singleton(".pdf"));
		assertTrue(pdf.acceptsFile(file("foo.PDF", BinaryData.CONTENT_TYPE_OCTET_STREAM)));
		assertTrue(pdf.acceptsFile(file("foo.pdf", "text/plain")));
		// An extension says nothing about content types.
		assertFalse(pdf.acceptsFile(file("foo", "application/pdf")));
	}

	public void testFileAcceptedByDeclaredType() {
		AcceptedTypesChecker images = new AcceptedTypesChecker(Collections.singleton("image/*"));
		assertTrue(images.acceptsFile(file("scan", "image/png")));
		assertTrue(images.acceptsFile(file("scan", "IMAGE/PNG")));
		assertFalse(images.acceptsFile(file("scan", "application/pdf")));
		assertFalse(images.acceptsFile(file("scan", "image")));

		AcceptedTypesChecker html = new AcceptedTypesChecker(Collections.singleton("text/html"));
		assertTrue(html.acceptsFile(file("page", "text/html; charset=utf-8")));
		assertFalse(html.acceptsFile(file("page", "text/plain")));
	}

	public void testGenericDeclaredTypeProvesNothing() {
		String octetStream = BinaryData.CONTENT_TYPE_OCTET_STREAM;
		assertFalse(new AcceptedTypesChecker(Collections.singleton("image/*")).acceptsFile(file("scan", octetStream)));
		assertFalse(
			new AcceptedTypesChecker(Collections.singleton("application/*")).acceptsFile(file("foo.png", octetStream)));
		assertFalse(
			new AcceptedTypesChecker(Collections.singleton(octetStream)).acceptsFile(file("foo.png", octetStream)));
	}

	public void testContentTypeThatMayBeAccepted() {
		AcceptedTypesChecker mixed = new AcceptedTypesChecker(Set.of("image/*", ".pdf"));
		assertTrue(mixed.mayAcceptContentType("image/png"));
		assertTrue(mixed.mayAcceptContentType("application/pdf"));
		assertFalse(mixed.mayAcceptContentType("text/plain"));
		assertTrue(mixed.mayAcceptContentType(""));
		assertTrue(mixed.mayAcceptContentType(null));
		assertTrue(mixed.mayAcceptContentType(BinaryData.CONTENT_TYPE_OCTET_STREAM));

		assertTrue("An unknown extension may be that of any file.",
			new AcceptedTypesChecker(Set.of(".myext")).mayAcceptContentType("text/plain"));
		assertTrue("A client may take a CSV file for an Excel file.",
			new AcceptedTypesChecker(Set.of(".csv")).mayAcceptContentType("application/vnd.ms-excel"));
		assertTrue(new AcceptedTypesChecker(Set.of("*")).mayAcceptContentType("text/plain"));
	}

	public void testOtherNamesOfContentType() {
		assertTrue(new AcceptedTypesChecker(Set.of(".wav")).mayAcceptContentType("audio/wav"));
		assertTrue(new AcceptedTypesChecker(Set.of("audio/x-wav")).mayAcceptContentType("audio/wav"));
		assertTrue(new AcceptedTypesChecker(Set.of(".mp3")).mayAcceptContentType("audio/mp3"));
		assertTrue(new AcceptedTypesChecker(Set.of("text/xml")).mayAcceptContentType("application/xml"));
		assertTrue(new AcceptedTypesChecker(Set.of("application/rtf")).mayAcceptContentType("text/rtf"));

		assertFalse(new AcceptedTypesChecker(Set.of(".png")).mayAcceptContentType("image/jpeg"));
		assertFalse(new AcceptedTypesChecker(Set.of(".xml")).mayAcceptContentType("application/pdf"));
		assertFalse(new AcceptedTypesChecker(Set.of("audio/*")).mayAcceptContentType("video/mp4"));
	}

	private static BinaryData file(String name, String contentType) {
		return BinaryDataFactory.createBinaryData(new byte[0], contentType, name);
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
		assertTypeNames(Locale.ENGLISH, List.of("ZIP", "MS Word", "MYEXT"), ".zip", ".doc", ".myext");
		assertTypeNames(Locale.ENGLISH, List.of("PDF"), ".pdf", "*.pdf", "application/pdf");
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
