/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.pdf;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import com.top_logic.ai.core.cache.BoundedCache;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.provider.DataUris;

/**
 * Converts a {@link PdfContent} into content parts a model without PDF support can read: per page,
 * its text and an image of it.
 *
 * <p>
 * Each page becomes one {@link TextContent} that starts with the
 * {@link PdfPageText#pageMarker(int, int) page marker} followed by the page's text with its columns
 * (see {@link PdfPageText}), and one {@link ImageContent} with the page rendered as a PNG
 * {@code data:} URI. A page with little text is taken for a scan and rendered at a higher
 * resolution, so that the model can read it from the image. A PDF with more pages than
 * {@link Options#maxPages()} is cut with a closing note, and a PDF that cannot be read becomes a
 * single note saying why - {@link #convert(PdfContent, Options)} never fails.
 * </p>
 *
 * <p>
 * The result is deterministic: the same PDF and options always give equal parts, so that a request
 * built from them is byte-identical and the provider's prompt cache applies. Every turn sends the
 * history again, so conversions are kept in a cache bounded by the number of conversions and their
 * size, keyed by a hash of the PDF data and the options.
 * </p>
 */
public final class PdfPages {

	/** The default of the number of conversions the cache keeps. */
	public static final int DEFAULT_MAX_CACHE_ENTRIES = 32;

	/** The default of the characters of all conversions the cache keeps together. */
	public static final long DEFAULT_MAX_CACHE_CHARS = 64L * 1024 * 1024;

	/** The media type of a page image. */
	private static final String IMAGE_TYPE = "image/png";

	/** The format name {@link ImageIO} writes a page image in. */
	private static final String IMAGE_FORMAT = "png";

	/** The resolution of a PDF's own coordinates: one point is 1/72 inch. */
	private static final float POINTS_PER_INCH = 72f;

	/**
	 * How a PDF is converted.
	 *
	 * @param maxPages
	 *        The most pages that are converted; a closing note says that the rest is missing.
	 * @param textDpi
	 *        The resolution of the image of a page with text.
	 * @param scanDpi
	 *        The resolution of the image of a page with fewer than {@code scanTextThreshold}
	 *        characters of text, which is taken for a scan.
	 * @param scanTextThreshold
	 *        The number of characters, not counting white space, below which a page counts as a
	 *        scan.
	 * @param maxImageEdge
	 *        The most pixels of the longest edge of a page image; a larger page is rendered at a
	 *        lower resolution.
	 * @param includeImages
	 *        Whether the page images are part of the result; without them, only the text is.
	 */
	public record Options(int maxPages, int textDpi, int scanDpi, int scanTextThreshold, int maxImageEdge,
			boolean includeImages) {

		/** The default of {@link #maxPages()}. */
		public static final int DEFAULT_MAX_PAGES = 20;

		/** The default of {@link #textDpi()}. */
		public static final int DEFAULT_TEXT_DPI = 110;

		/** The default of {@link #scanDpi()}. */
		public static final int DEFAULT_SCAN_DPI = 170;

		/** The default of {@link #scanTextThreshold()}. */
		public static final int DEFAULT_SCAN_TEXT_THRESHOLD = 50;

		/** The default of {@link #maxImageEdge()}. */
		public static final int DEFAULT_MAX_IMAGE_EDGE = 2000;

		/** The options with all defaults, images included. */
		public static final Options DEFAULT = new Options(DEFAULT_MAX_PAGES, DEFAULT_TEXT_DPI, DEFAULT_SCAN_DPI,
			DEFAULT_SCAN_TEXT_THRESHOLD, DEFAULT_MAX_IMAGE_EDGE, true);

		/**
		 * Creates {@link Options}.
		 */
		public Options {
			requirePositive(maxPages, "maxPages");
			requirePositive(textDpi, "textDpi");
			requirePositive(scanDpi, "scanDpi");
			requirePositive(maxImageEdge, "maxImageEdge");
			if (scanTextThreshold < 0) {
				throw new IllegalArgumentException("scanTextThreshold must not be negative: " + scanTextThreshold);
			}
		}

		private static void requirePositive(int value, String name) {
			if (value < 1) {
				throw new IllegalArgumentException(name + " must be positive: " + value);
			}
		}
	}

	/** What a conversion is kept under: the PDF data by its hash, and the options. */
	private record Key(String dataHash, Options options) {
		// Value type only.
	}

	private final BoundedCache<Key, List<ContentPart>> _cache;

	/**
	 * Creates a {@link PdfPages} with a cache of {@link #DEFAULT_MAX_CACHE_ENTRIES} conversions and
	 * {@link #DEFAULT_MAX_CACHE_CHARS} characters.
	 */
	public PdfPages() {
		this(DEFAULT_MAX_CACHE_ENTRIES, DEFAULT_MAX_CACHE_CHARS);
	}

	/**
	 * Creates a {@link PdfPages} with a cache of the given bounds.
	 *
	 * @param maxCacheEntries
	 *        The most conversions the cache keeps.
	 * @param maxCacheChars
	 *        The most characters of text and image data all kept conversions have together.
	 */
	public PdfPages(int maxCacheEntries, long maxCacheChars) {
		_cache = new BoundedCache<>(maxCacheEntries, maxCacheChars, PdfPages::chars);
	}

	/**
	 * The content parts of a PDF.
	 *
	 * <p>
	 * Equal PDF data and options give the very list returned before, as long as the cache keeps it.
	 * </p>
	 *
	 * @param pdf
	 *        The PDF to convert.
	 * @param options
	 *        How to convert it.
	 * @return The unmodifiable list of parts; never empty.
	 */
	public List<ContentPart> convert(PdfContent pdf, Options options) {
		Key key = new Key(sha256(pdf.data()), options);
		return _cache.computeIfAbsent(key, k -> List.copyOf(convertUncached(pdf.data(), options)));
	}

	/** The number of conversions the cache keeps. */
	public int cacheSize() {
		return _cache.size();
	}

	/** The characters of all conversions the cache keeps. */
	public long cacheChars() {
		return _cache.weight();
	}

	private static List<ContentPart> convertUncached(String data, Options options) {
		byte[] body;
		try {
			body = Base64.getMimeDecoder().decode(DataUris.base64Payload(data));
		} catch (IllegalArgumentException ex) {
			return cannotRead(PdfException.unreadable(ex));
		}
		try (PDDocument document = PdfDocuments.load(body)) {
			return convert(document, options);
		} catch (PdfException ex) {
			return cannotRead(ex);
		} catch (IOException | RuntimeException ex) {
			// A broken file can fail anywhere in the parser and the renderer.
			return cannotRead(PdfException.unreadable(ex));
		}
	}

	private static List<ContentPart> convert(PDDocument document, Options options)
			throws IOException, PdfException {
		int pageCount = document.getNumberOfPages();
		if (pageCount == 0) {
			throw PdfException.unreadable("it has no pages");
		}
		int shown = Math.min(pageCount, options.maxPages());
		List<String> texts = PdfPageText.read(document, shown, Long.MAX_VALUE);
		PDFRenderer renderer = options.includeImages() ? new PDFRenderer(document) : null;
		List<ContentPart> parts = new ArrayList<>();
		for (int index = 0; index < shown; index++) {
			String text = texts.get(index);
			String marker = PdfPageText.pageMarker(index + 1, pageCount);
			parts.add(new TextContent(text.isEmpty() ? marker : marker + "\n\n" + text));
			if (renderer != null) {
				parts.add(image(renderer, index, dpi(document.getPage(index), text, options)));
			}
		}
		if (shown < pageCount) {
			parts.add(new TextContent("[This PDF has " + pageCount + " pages. Only "
				+ (shown == 1 ? "page 1 is" : "pages 1 to " + shown + " are") + " shown.]"));
		}
		return parts;
	}

	/**
	 * The resolution a page is rendered at: {@link Options#scanDpi()} for a page with fewer than
	 * {@link Options#scanTextThreshold()} characters of text, otherwise {@link Options#textDpi()}, but
	 * at most the resolution at which its longest edge has {@link Options#maxImageEdge()} pixels.
	 */
	private static float dpi(PDPage page, String text, Options options) {
		boolean scan = text.codePoints().filter(c -> !Character.isWhitespace(c)).count() < options.scanTextThreshold();
		float dpi = scan ? options.scanDpi() : options.textDpi();
		PDRectangle box = page.getCropBox();
		float longestEdge = Math.max(box.getWidth(), box.getHeight());
		if (longestEdge * dpi / POINTS_PER_INCH > options.maxImageEdge()) {
			dpi = options.maxImageEdge() * POINTS_PER_INCH / longestEdge;
		}
		return dpi;
	}

	private static ImageContent image(PDFRenderer renderer, int index, float dpi) throws IOException {
		BufferedImage image = renderer.renderImageWithDPI(index, dpi, ImageType.RGB);
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(image, IMAGE_FORMAT, png);
		String payload = Base64.getEncoder().encodeToString(png.toByteArray());
		return new ImageContent(DataUris.base64DataUri(IMAGE_TYPE, payload), IMAGE_TYPE);
	}

	private static List<ContentPart> cannotRead(PdfException ex) {
		return List.of(new TextContent("[A PDF document was attached but cannot be read: " + ex.getMessage() + ".]"));
	}

	private static long chars(List<ContentPart> parts) {
		long result = 0;
		for (ContentPart part : parts) {
			if (part instanceof TextContent text) {
				result += text.text().length();
			} else if (part instanceof ImageContent image) {
				result += image.url().length();
			}
		}
		return result;
	}

	private static String sha256(String data) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(data.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("Every Java platform supports SHA-256.", ex);
		}
	}
}
