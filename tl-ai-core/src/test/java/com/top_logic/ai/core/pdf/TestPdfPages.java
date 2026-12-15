/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.pdf;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.pdfbox.pdmodel.common.PDRectangle;

import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.provider.DataUris;
import com.top_logic.ai.core.pdf.PdfPages.Options;

import junit.framework.TestCase;

/**
 * Tests for {@link PdfPages}: a PDF becomes per page its text and an image, within the bounds of
 * the {@link Options}, and a PDF that cannot be read becomes a note.
 */
public class TestPdfPages extends TestCase {

	private static final String TEXT = "Finding 1 of the report: the measured output of the plant was 1007 MWh.";

	private static final String CANNOT_READ = "[A PDF document was attached but cannot be read: ";

	/** The width of a letter-size page, in points. */
	private static final float LETTER_WIDTH = PDRectangle.LETTER.getWidth();

	/** The height of a letter-size page, in points. */
	private static final float LETTER_HEIGHT = PDRectangle.LETTER.getHeight();

	/** A page with text becomes its marker with its text, then its image at the text resolution. */
	public void testATextPageBecomesTextAndImage() throws Exception {
		List<ContentPart> parts = convert(FixturePdf.of(1, page -> TEXT), Options.DEFAULT);

		assertEquals(2, parts.size());
		assertEquals("--- Page 1 of 1 ---\n\n" + TEXT, text(parts.get(0)));
		ImageContent image = (ImageContent) parts.get(1);
		assertEquals("image/png", image.mediaType());
		assertTrue(image.url().startsWith("data:image/png;base64,"));
		BufferedImage rendered = decode(image);
		assertEquals(LETTER_WIDTH * Options.DEFAULT_TEXT_DPI / 72, rendered.getWidth(), 1);
		assertEquals(LETTER_HEIGHT * Options.DEFAULT_TEXT_DPI / 72, rendered.getHeight(), 1);
	}

	/**
	 * A page without text is taken for a scan: its image is larger than that of a text page of the
	 * same size, by the ratio of the resolutions.
	 */
	public void testAPageWithoutTextIsRenderedAsAScan() throws Exception {
		List<ContentPart> scan = convert(FixturePdf.drawing(PDRectangle.LETTER), Options.DEFAULT);
		List<ContentPart> textPage = convert(FixturePdf.of(1, page -> TEXT), Options.DEFAULT);

		assertEquals("--- Page 1 of 1 ---", text(scan.get(0)));
		BufferedImage scanImage = decode((ImageContent) scan.get(1));
		BufferedImage textImage = decode((ImageContent) textPage.get(1));
		double ratio = (double) Options.DEFAULT_SCAN_DPI / Options.DEFAULT_TEXT_DPI;
		assertEquals(ratio, (double) scanImage.getWidth() / textImage.getWidth(), 0.01);
		assertEquals(ratio, (double) scanImage.getHeight() / textImage.getHeight(), 0.01);
		assertEquals(LETTER_HEIGHT * Options.DEFAULT_SCAN_DPI / 72, scanImage.getHeight(), 1);
	}

	/** A page whose image would be larger than the edge bound is rendered at a lower resolution. */
	public void testTheLongestImageEdgeIsBounded() throws Exception {
		Options options = new Options(20, 110, 170, 50, 500, true);

		BufferedImage image = decode((ImageContent) convert(FixturePdf.of(1, page -> TEXT), options).get(1));

		assertTrue("height " + image.getHeight(), image.getHeight() <= 500 && image.getHeight() >= 499);
		assertEquals(500 * LETTER_WIDTH / LETTER_HEIGHT, image.getWidth(), 1);
	}

	/** Of a PDF with more pages than the bound, the first pages are converted, with a closing note. */
	public void testMorePagesThanTheBoundEndWithANote() throws Exception {
		Options options = new Options(2, 110, 170, 50, 2000, true);

		List<ContentPart> parts = convert(FixturePdf.of(3, page -> "Page " + page + ". " + TEXT), options);

		assertEquals(5, parts.size());
		assertTrue(text(parts.get(0)).startsWith("--- Page 1 of 3 ---\n\nPage 1. "));
		assertTrue(parts.get(1) instanceof ImageContent);
		assertTrue(text(parts.get(2)).startsWith("--- Page 2 of 3 ---\n\nPage 2. "));
		assertTrue(parts.get(3) instanceof ImageContent);
		assertEquals("[This PDF has 3 pages. Only pages 1 to 2 are shown.]", text(parts.get(4)));
	}

	/** A PDF within the page bound has no closing note. */
	public void testNoNoteWithinTheBound() throws Exception {
		Options options = new Options(3, 110, 170, 50, 2000, true);

		List<ContentPart> parts = convert(FixturePdf.of(3, page -> "Page " + page + ". " + TEXT), options);

		assertEquals(6, parts.size());
		assertTrue(parts.get(5) instanceof ImageContent);
	}

	/** Without images, every page is its text only. */
	public void testWithoutImagesOnlyTextRemains() throws Exception {
		Options options = new Options(20, 110, 170, 50, 2000, false);

		List<ContentPart> parts = convert(FixturePdf.of(3, page -> "Page " + page + ". " + TEXT), options);

		assertEquals(3, parts.size());
		for (ContentPart part : parts) {
			assertTrue(part instanceof TextContent);
		}
		assertEquals("--- Page 3 of 3 ---\n\nPage 3. " + TEXT, text(parts.get(2)));
	}

	/** Broken bytes become a single note, not an exception. */
	public void testBrokenBytesBecomeANote() {
		List<ContentPart> parts = convert("%PDF-1.7 this is not a PDF".getBytes(StandardCharsets.US_ASCII),
			Options.DEFAULT);

		assertEquals(1, parts.size());
		assertTrue(text(parts.get(0)), text(parts.get(0)).startsWith(CANNOT_READ + "it is not a readable PDF"));
		assertTrue(text(parts.get(0)).endsWith(".]"));
	}

	/** Data that is not base64 becomes a single note, not an exception. */
	public void testDataThatIsNotBase64BecomesANote() {
		List<ContentPart> parts = new PdfPages().convert(new PdfContent("not*base64!", null), Options.DEFAULT);

		assertEquals(1, parts.size());
		assertTrue(text(parts.get(0)), text(parts.get(0)).startsWith(CANNOT_READ + "it is not a readable PDF"));
	}

	/** A PDF that needs a password becomes a single note that says so. */
	public void testAPasswordProtectedPdfBecomesANote() throws Exception {
		List<ContentPart> parts = convert(FixturePdf.encrypted(TEXT, "secret"), Options.DEFAULT);

		assertEquals(List.of(new TextContent(CANNOT_READ + "it needs a password.]")), parts);
	}

	/**
	 * The same PDF and options give equal parts, and a second conversion is answered from the cache
	 * with the very list of the first one.
	 */
	public void testConversionsAreDeterministicAndCached() throws Exception {
		PdfContent pdf = content(FixturePdf.of(2, page -> "Page " + page + ". " + TEXT));
		PdfPages pages = new PdfPages();

		List<ContentPart> first = pages.convert(pdf, Options.DEFAULT);
		List<ContentPart> second = pages.convert(new PdfContent(pdf.data(), null), Options.DEFAULT);
		List<ContentPart> fresh = new PdfPages().convert(pdf, Options.DEFAULT);

		assertSame("from the cache", first, second);
		assertNotSame(first, fresh);
		assertEquals("deterministic", first, fresh);
		assertEquals(1, pages.cacheSize());

		Options textOnly = new Options(20, 110, 170, 50, 2000, false);
		assertEquals(2, pages.convert(pdf, textOnly).size());
		assertEquals("other options are another entry", 2, pages.cacheSize());
	}

	/** The cache keeps no more conversions and no more characters than its bounds allow. */
	public void testTheCacheRespectsItsBounds() throws Exception {
		PdfContent a = content(FixturePdf.of(1, page -> "A. " + TEXT));
		PdfContent b = content(FixturePdf.of(1, page -> "B. " + TEXT));

		PdfPages oneEntry = new PdfPages(1, Long.MAX_VALUE);
		List<ContentPart> firstA = oneEntry.convert(a, Options.DEFAULT);
		oneEntry.convert(b, Options.DEFAULT);
		assertEquals(1, oneEntry.cacheSize());
		assertNotSame("a was dropped", firstA, oneEntry.convert(a, Options.DEFAULT));

		PdfPages tiny = new PdfPages(10, 100);
		List<ContentPart> heavy = tiny.convert(a, Options.DEFAULT);
		assertEquals("a conversion larger than the cache is not kept", 0, tiny.cacheSize());
		assertEquals(0, tiny.cacheChars());
		assertNotSame(heavy, tiny.convert(a, Options.DEFAULT));
	}

	private static List<ContentPart> convert(byte[] pdf, Options options) {
		return new PdfPages().convert(content(pdf), options);
	}

	private static PdfContent content(byte[] pdf) {
		return new PdfContent(Base64.getEncoder().encodeToString(pdf), null);
	}

	private static String text(ContentPart part) {
		return ((TextContent) part).text();
	}

	private static BufferedImage decode(ImageContent image) throws Exception {
		byte[] png = Base64.getDecoder().decode(DataUris.base64Payload(image.url()));
		return ImageIO.read(new ByteArrayInputStream(png));
	}
}
