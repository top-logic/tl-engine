/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.document;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.operations.binary.PdfFile;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.error.TopLogicException;

/**
 * The HTML pages and files {@link GeneratedDocuments} makes of the source of a document.
 */
public final class DocumentPages {

	/** The page size of a PDF document, as <code>pdfFile()</code> names it. */
	private static final String PDF_PAGE_SIZE = "A4";

	/**
	 * The script creating a PDF document, a function of the XHTML, the file name and whether the
	 * page is landscape. Offline: the server fetches nothing the content refers to by a URL.
	 */
	private static final String PDF_SCRIPT = "html -> name -> landscape -> pdfFile($html, $name, pageSize: \""
		+ PDF_PAGE_SIZE + "\", landscape: $landscape, offline: true)";

	/**
	 * The most columns a table has on a portrait page. A document with a wider table is printed on
	 * landscape pages, where its columns are wide enough for words and numbers.
	 */
	private static final int PORTRAIT_COLUMNS = 6;

	/**
	 * The style of a page made of a text: readable on screen and on paper.
	 *
	 * <p>
	 * On screen, a table or code block wider than the view scrolls on its own instead of being cut
	 * off. On paper, a table continues across pages with its header row repeated and no row split.
	 * </p>
	 */
	private static final String DOCUMENT_STYLE = "body{font-family:Helvetica,Arial,sans-serif;font-size:11pt;"
		+ "line-height:1.45;color:#1a1a1a;margin:0 auto;max-width:48em;padding:1em}"
		+ "h1,h2,h3{line-height:1.2}"
		+ "img{max-width:100%;height:auto}"
		+ "table{border-collapse:collapse;margin:1em 0}"
		+ "th,td{border:1px solid #999;padding:4px 8px;text-align:left;vertical-align:top}"
		+ "th{background:#f0f0f0}"
		+ "code,pre{font-family:Courier,monospace}"
		+ "pre{background:#f4f4f4;padding:8px}"
		+ "li > input[type=checkbox]{margin:0 .4em 0 0;vertical-align:middle}"
		+ "@media screen{table{display:block;max-width:100%;overflow-x:auto}pre{overflow-x:auto}}"
		+ "@media print{body{max-width:none;padding:0}table{-fs-table-paginate:paginate}"
		+ "thead{display:table-header-group}tr{page-break-inside:avoid}pre{white-space:pre-wrap}"
		+ "h1,h2,h3{page-break-after:avoid}}";

	/**
	 * The style every page gets for its PDF, before its own style: the sectioning elements of HTML5
	 * are blocks, and a table fits the width of the paper.
	 *
	 * <p>
	 * The renderer knows the elements of XHTML 1 only and would lay out a <code>header</code> or a
	 * <code>section</code> as inline text, without its background and its page breaks.
	 * </p>
	 *
	 * <p>
	 * The columns take the widths their content asks for within the width of the page, in a smaller
	 * font. A value breaks within a word only where its column cannot be wider. Without that, the
	 * renderer gives each column the width of its widest word and cuts the columns that end beyond
	 * the right edge of the paper.
	 * </p>
	 *
	 * <p>
	 * A list item is not split across pages: the renderer would draw its marker again on the next
	 * page, so the number of an item of an ordered list would be printed twice.
	 * </p>
	 */
	private static final String PRINT_STYLE = "@media print{"
		+ "article,aside,details,figcaption,figure,footer,header,hgroup,main,nav,section,summary{display:block}"
		+ "table{width:100%;font-size:9pt}"
		+ "table th,table td{word-wrap:break-word;padding:3px 4px}"
		+ "li{page-break-inside:avoid}}";

	/**
	 * The style every page gets for its PDF, after its own style: the text is set in the embedded
	 * {@link PdfFile#UNICODE_FONT_FAMILY}, which keeps characters such as a minus sign or an arrow
	 * that the built-in fonts of a PDF leave out.
	 *
	 * <p>
	 * Only the font of the body is replaced; an element with a font of its own, e.g. a code block,
	 * keeps it. Bold text takes the weight of the bold face of the font.
	 * </p>
	 */
	private static final String PRINT_FONT_STYLE = "@media print{body{font-family:"
		+ PdfFile.UNICODE_FONT_FAMILY + "}b,strong,th,h1,h2,h3,h4,h5,h6{font-weight:600}}";

	private static final String SOFT_HYPHEN = "\u00ad";

	/** The characters a file name must not contain. */
	private static final String NOT_IN_FILE_NAME = "[\\\\/:*?\"<>|\\p{Cntrl}]";

	/** The name of a file whose document has no usable name. */
	private static final String UNNAMED = "document";

	/**
	 * The Content-Security-Policy of a page that is opened as a file. An agent wrote the page from texts
	 * of other people, so it loads nothing from any server and runs no script: either could carry its
	 * content out as soon as the file is opened.
	 */
	static final String FILE_POLICY = "default-src 'none'; img-src data:; style-src 'unsafe-inline'; "
		+ "font-src data:; media-src data:; base-uri 'none'; form-action 'none'";

	private DocumentPages() {
		// Static utility.
	}

	/**
	 * A complete HTML page of the given body, in the style of a document.
	 *
	 * @param title
	 *        The title of the page.
	 * @param body
	 *        The HTML of the body.
	 */
	public static String page(String title, String body) {
		return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>" + Entities.escape(title)
			+ "</title><style>" + DOCUMENT_STYLE + "</style></head><body>" + body + "</body></html>";
	}

	/**
	 * The given page without what a browser follows although nobody clicked and a
	 * Content-Security-Policy does not refuse: a forward to another page and the links that prepare or
	 * load a resource.
	 *
	 * @param html
	 *        A complete HTML page.
	 */
	static String passive(String html) {
		return passiveDocument(html).outerHtml();
	}

	/**
	 * The given page for a file that is opened outside of this application: {@link #passive(String)}, and
	 * with the {@link #FILE_POLICY}.
	 *
	 * @param html
	 *        A complete HTML page.
	 */
	static String standalone(String html) {
		Document document = passiveDocument(html);
		document.head().prependElement("meta")
			.attr("http-equiv", "Content-Security-Policy")
			.attr("content", FILE_POLICY);
		return document.outerHtml();
	}

	private static Document passiveDocument(String html) {
		Document document = Jsoup.parse(html);
		document.select("link, base, meta[http-equiv~=(?i)refresh]").remove();
		document.outputSettings().prettyPrint(false);
		return document;
	}

	/**
	 * Whether the given HTML is a complete page rather than a fragment.
	 */
	static boolean isPage(String html) {
		return html.toLowerCase(Locale.ROOT).contains("<html");
	}

	/**
	 * The given HTML as the well-formed XHTML the PDF conversion reads, without scripts and soft
	 * hyphens and with the {@link #PRINT_STYLE} and the {@link #PRINT_FONT_STYLE}.
	 */
	private static String xhtml(Document document) {
		document.select("script").remove();
		removeSoftHyphens(document);
		document.head().prependElement("style").text(PRINT_STYLE);
		document.head().appendElement("style").text(PRINT_FONT_STYLE);
		document.outputSettings()
			.syntax(Document.OutputSettings.Syntax.xml)
			.escapeMode(Entities.EscapeMode.xhtml)
			.charset(StandardCharsets.UTF_8)
			.prettyPrint(false);
		return document.html();
	}

	/**
	 * Removes the soft hyphens from the text of the given document.
	 *
	 * <p>
	 * A soft hyphen marks where a browser may break a word. The PDF renderer never breaks a word
	 * there but prints the hyphen wherever it stands, in the middle of a line.
	 * </p>
	 */
	private static void removeSoftHyphens(Document document) {
		NodeTraversor.traverse((node, depth) -> {
			if (node instanceof TextNode text && text.getWholeText().indexOf(SOFT_HYPHEN) >= 0) {
				text.text(text.getWholeText().replace(SOFT_HYPHEN, ""));
			}
		}, document);
	}

	/**
	 * The given HTML page as an A4 PDF document, fetching nothing the page refers to by a URL. The
	 * pages are landscape when a table has more than {@link #PORTRAIT_COLUMNS} columns.
	 *
	 * @param name
	 *        The name of the document.
	 * @param html
	 *        A complete HTML page, not necessarily well-formed.
	 */
	public static BinaryData pdf(String name, String html) {
		QueryExecutor script;
		try {
			script = QueryExecutor.compile(ExprFormat.INSTANCE.getValue("pdf", PDF_SCRIPT));
		} catch (ConfigurationException ex) {
			throw new IllegalStateException("The PDF script does not parse: " + PDF_SCRIPT, ex);
		}
		Document document = Jsoup.parse(html);
		boolean landscape = columns(document) > PORTRAIT_COLUMNS;
		Object result;
		try {
			result = script.execute(xhtml(document), fileName(name, DocumentFormat.PDF), landscape);
		} catch (RuntimeException ex) {
			throw new TopLogicException(I18NConstants.ERROR_PDF_FAILED__REASON.fill(ExceptionUtil.reason(ex)), ex);
		}
		if (!(result instanceof BinaryData pdf)) {
			throw new TopLogicException(I18NConstants.ERROR_PDF_FAILED__REASON.fill("empty"));
		}
		return pdf;
	}

	/**
	 * The number of columns of the widest table: the cells of its longest row.
	 */
	private static int columns(Document document) {
		int result = 0;
		for (Element row : document.select("tr")) {
			int cells = 0;
			for (Element cell : row.children()) {
				if (cell.is("td, th")) {
					cells += Math.max(1, parseSpan(cell.attr("colspan")));
				}
			}
			result = Math.max(result, cells);
		}
		return result;
	}

	private static int parseSpan(String span) {
		try {
			return Integer.parseInt(span.strip());
		} catch (NumberFormatException ex) {
			return 1;
		}
	}

	/**
	 * The given text as a file of the given format.
	 */
	public static BinaryData file(String name, String text, DocumentFormat format) {
		return BinaryDataFactory.createBinaryData(text.getBytes(StandardCharsets.UTF_8),
			format.contentType() + ";charset=utf-8", fileName(name, format));
	}

	/**
	 * The name of a file of the given format: the name of the document without the characters a
	 * file system refuses, with the extension of the format.
	 */
	private static String fileName(String name, DocumentFormat format) {
		String cleaned = name == null ? "" : name.replaceAll(NOT_IN_FILE_NAME, " ").strip();
		if (cleaned.isEmpty()) {
			cleaned = UNNAMED;
		}
		String extension = format.extension();
		if (!cleaned.toLowerCase(Locale.ROOT).endsWith(extension)) {
			cleaned += extension;
		}
		return cleaned;
	}

}
