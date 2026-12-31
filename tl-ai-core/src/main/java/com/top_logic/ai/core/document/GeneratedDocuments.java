/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.document;

import java.util.List;
import java.util.Locale;

import org.jsoup.nodes.Entities;

import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.layout.form.format.CommonMark;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.search.readonly.ReadOnlyScripts;
import com.top_logic.model.search.readonly.ReadOnlyScripts.ChangingScript;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * How a {@link GeneratedDocument} is written, shown and exported, by its {@link DocumentKind}.
 *
 * <ul>
 * <li><code>markdown</code>: shown rendered, with HTML in the text escaped so that the text cannot
 * bring markup of its own into the page ({@link CommonMark#toHtml(String)}); exported as Markdown,
 * HTML and PDF.</li>
 * <li><code>html</code>: a complete page or a fragment, which is made a page in the style of a
 * document; exported as HTML and PDF. The HTML keeps what was written, scripts and external
 * references included: showing it is the business of the frame, which runs no script and loads
 * nothing from another origin. The PDF is made without scripts and fetches nothing.</li>
 * <li><code>script</code>: the source is a TL-Script, the recipe of a file, e.g. a presentation of
 * <code>pptDeck()</code>. Each write of the source runs it read-only with the rights of the writer
 * ({@link ReadOnlyScripts}); its result must be a file, which is stored with the document. Showing
 * and exporting read the stored file and never run the script. The file is the only export.</li>
 * </ul>
 *
 * <h2>Writing the source</h2>
 *
 * <p>
 * The source is written by a user or an agent and is therefore untrusted. Every write of the source
 * goes through {@link #prepare(TLClassifier, String)} and {@link #store(GeneratedDocument, DocumentContent)},
 * together {@link #writeSource(GeneratedDocument, String)}. The first runs the script of a
 * <code>script</code> document with the rights of the current user, the second stores source and file
 * in the transaction of the caller. A script that makes no file is refused in the first and stored
 * nowhere.
 * </p>
 */
public final class GeneratedDocuments {

	private static final List<DocumentFormat> MARKDOWN_FORMATS =
		List.of(DocumentFormat.MARKDOWN, DocumentFormat.HTML, DocumentFormat.PDF);

	private static final List<DocumentFormat> HTML_FORMATS = List.of(DocumentFormat.HTML, DocumentFormat.PDF);

	/** The style of the card of a stored file. */
	private static final String CARD_STYLE = "body{font-family:Helvetica,Arial,sans-serif;margin:0;padding:24px;"
		+ "background:#f4f4f4;color:#1a1a1a}"
		+ ".card{max-width:32em;background:#fff;border:1px solid #d0d0d0;border-radius:8px;padding:16px 20px}"
		+ "h1{font-size:1.2em;margin:0 0 8px}p{margin:4px 0}.hint{color:#666;margin-top:12px}";

	private GeneratedDocuments() {
		// Static utility.
	}

	/**
	 * The kind of the given name, <code>null</code> when there is none.
	 *
	 * @param name
	 *        The name of a classifier of {@link DocumentKind}, case and surrounding space ignored.
	 */
	public static TLClassifier kind(String name) {
		if (name == null) {
			return null;
		}
		return DocumentKind.type().getClassifier(name.strip().toLowerCase(Locale.ROOT));
	}

	/**
	 * The names of the kinds, in the order of the model.
	 */
	public static List<String> kindNames() {
		return DocumentKind.type().getClassifiers().stream().map(TLClassifier::getName).toList();
	}

	/**
	 * The name of the kind of the given document, the empty text when it has none.
	 */
	public static String kindName(GeneratedDocument document) {
		TLClassifier kind = document.getKind();
		return kind == null ? "" : kind.getName();
	}

	/**
	 * Whether a write of a source of the given kind stores a file made of it.
	 */
	public static boolean storesFile(TLClassifier kind) {
		return kind != null && DocumentKind.SCRIPT_CLASSIFIER.equals(kind.getName());
	}

	/**
	 * What a write of the given source stores: for kind <code>script</code>, the file the source
	 * makes, run read-only with the rights of the current user.
	 *
	 * <p>
	 * The first half of {@link #writeSource(GeneratedDocument, String)}, for a caller that stores the
	 * document in another thread, where the rights of the writer are not at hand: it prepares the
	 * write here and {@link #store(GeneratedDocument, DocumentContent) stores} it there.
	 * </p>
	 *
	 * @param kind
	 *        The kind of the document.
	 * @param source
	 *        The new source, <code>null</code> for the empty text.
	 * @throws TopLogicException
	 *         When the script makes no file.
	 */
	public static DocumentContent prepare(TLClassifier kind, String source) {
		String text = source == null ? "" : source;
		if (!storesFile(kind)) {
			return DocumentContent.text(text);
		}
		return new DocumentContent(text, generate(text));
	}

	private static BinaryData generate(String script) {
		Object result;
		try {
			result = ReadOnlyScripts.evaluateReadOnly(script);
		} catch (ChangingScript ex) {
			throw new TopLogicException(I18NConstants.ERROR_SCRIPT_CHANGES_DATA__FUNCTION.fill(ex.getFunction()), ex);
		} catch (RuntimeException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_SCRIPT_FAILED__REASON.fill(ExceptionUtil.reasonKey(ex)), ex);
		}
		if (result == null) {
			throw new TopLogicException(I18NConstants.ERROR_SCRIPT_RETURNED_NOTHING);
		}
		if (!(result instanceof BinaryData file)) {
			throw new TopLogicException(I18NConstants.ERROR_SCRIPT_NO_FILE__RESULT.fill(shortened(result)));
		}
		return file;
	}

	private static String shortened(Object result) {
		String text = String.valueOf(result);
		return text.length() > 80 ? text.substring(0, 80) + "..." : text;
	}

	/**
	 * Stores a {@link #prepare(TLClassifier, String) prepared} write in the given document, in the
	 * transaction of the caller: the source, and the file where the kind made one.
	 */
	public static void store(GeneratedDocument document, DocumentContent content) {
		document.setSource(content.source());
		document.setFile(content.file());
	}

	/**
	 * Writes the source of the given document, in the transaction of the caller.
	 *
	 * @throws TopLogicException
	 *         When the document is of kind <code>script</code> and the source makes no file; nothing
	 *         is written then.
	 */
	public static void writeSource(GeneratedDocument document, String source) {
		store(document, prepare(document.getKind(), source));
	}

	/**
	 * The source of the given document, the empty text when there is none.
	 */
	private static String source(GeneratedDocument document) {
		String source = document.getSource();
		return source == null ? "" : source;
	}

	/**
	 * The file stored with the given document, <code>null</code> when there is none.
	 */
	public static BinaryData file(GeneratedDocument document) {
		BinaryDataSource file = document.getFile();
		return file == null ? null : file.toData();
	}

	/**
	 * The formats the given document is exported to, the default first; none for a document of kind
	 * <code>script</code> without its file.
	 */
	public static List<DocumentFormat> formats(GeneratedDocument document) {
		return switch (kindName(document)) {
			case DocumentKind.MARKDOWN_CLASSIFIER -> MARKDOWN_FORMATS;
			case DocumentKind.HTML_CLASSIFIER -> HTML_FORMATS;
			case DocumentKind.SCRIPT_CLASSIFIER -> {
				BinaryData file = file(document);
				yield file == null ? List.of() : List.of(DocumentFormat.ofFile(file));
			}
			default -> List.of();
		};
	}

	/**
	 * The format of the given name the given document is exported to, its default format for
	 * <code>null</code> or a blank name.
	 *
	 * @throws TopLogicException
	 *         When the document offers no such format.
	 */
	public static DocumentFormat format(GeneratedDocument document, String formatName) {
		List<DocumentFormat> formats = formats(document);
		if (formats.isEmpty()) {
			throw new TopLogicException(
				I18NConstants.ERROR_NO_SUCH_FORMAT__KIND_FORMAT.fill(kindName(document), String.valueOf(formatName)));
		}
		if (formatName == null || formatName.isBlank()) {
			return formats.get(0);
		}
		for (DocumentFormat format : formats) {
			if (format.name().equalsIgnoreCase(formatName.strip())) {
				return format;
			}
		}
		throw new TopLogicException(
			I18NConstants.ERROR_NO_SUCH_FORMAT__KIND_FORMAT.fill(kindName(document), formatName));
	}

	/**
	 * The given document as a file of the given format. A text document is exported to a file named
	 * after its title; a document of kind <code>script</code> exports its stored file.
	 *
	 * @param format
	 *        One of the {@link #formats(GeneratedDocument) formats} of the document, see
	 *        {@link #format(GeneratedDocument, String)}.
	 */
	public static BinaryData export(GeneratedDocument document, DocumentFormat format) {
		String title = title(document);
		String source = source(document);
		return switch (kindName(document)) {
			case DocumentKind.MARKDOWN_CLASSIFIER -> {
				if (format.equals(DocumentFormat.MARKDOWN)) {
					yield DocumentPages.file(title, source, format);
				}
				String page = markdownPage(title, source);
				yield format.equals(DocumentFormat.HTML)
					? DocumentPages.file(title, DocumentPages.standalone(page), format)
					: DocumentPages.pdf(title, page);
			}
			case DocumentKind.HTML_CLASSIFIER -> {
				String page = htmlPage(title, source);
				yield format.equals(DocumentFormat.HTML)
					? DocumentPages.file(title, DocumentPages.standalone(page), format)
					: DocumentPages.pdf(title, page);
			}
			case DocumentKind.SCRIPT_CLASSIFIER -> file(document);
			default -> throw new TopLogicException(
				I18NConstants.ERROR_NO_SUCH_FORMAT__KIND_FORMAT.fill(kindName(document), format.name()));
		};
	}

	/**
	 * The given document as a complete HTML page, for a frame that runs no script.
	 *
	 * <p>
	 * A document of kind <code>script</code> is shown as a card naming its file: name, format and
	 * size.
	 * </p>
	 */
	public static String view(GeneratedDocument document) {
		String title = title(document);
		String source = source(document);
		return switch (kindName(document)) {
			case DocumentKind.MARKDOWN_CLASSIFIER -> DocumentPages.passive(markdownPage(title, source));
			case DocumentKind.HTML_CLASSIFIER -> DocumentPages.passive(htmlPage(title, source));
			case DocumentKind.SCRIPT_CLASSIFIER -> {
				BinaryData file = file(document);
				yield file == null ? DocumentPages.page(title,
					"<p>" + Entities.escape(Resources.getInstance().getString(I18NConstants.NO_FILE)) + "</p>")
					: card(title, file);
			}
			default -> DocumentPages.page(title, "<pre>" + Entities.escape(source) + "</pre>");
		};
	}

	private static String title(GeneratedDocument document) {
		String title = document.getTitle();
		return title == null ? "" : title;
	}

	private static String markdownPage(String title, String source) {
		return DocumentPages.page(title, CommonMark.toHtml(source));
	}

	private static String htmlPage(String title, String source) {
		return DocumentPages.isPage(source) ? source : DocumentPages.page(title, source);
	}

	/**
	 * A page naming the file: its name, format and size.
	 */
	private static String card(String title, BinaryData file) {
		Resources resources = Resources.getInstance();
		return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>" + Entities.escape(title)
			+ "</title><style>" + CARD_STYLE + "</style></head><body><div class=\"card\"><h1>"
			+ Entities.escape(String.valueOf(file.getName())) + "</h1><p>"
			+ Entities.escape(resources.getString(DocumentFormat.ofFile(file).label())) + ", "
			+ size(file.getSize(), resources.getLocale())
			+ "</p><p class=\"hint\">" + Entities.escape(resources.getString(I18NConstants.FILE_CARD_HINT))
			+ "</p></div></body></html>";
	}

	/**
	 * The size of a file in bytes, KB or MB, the number written in the given language.
	 */
	static String size(long bytes, Locale locale) {
		if (bytes < 1024) {
			return bytes + " B";
		}
		if (bytes < 1024 * 1024) {
			return String.format(locale, "%.1f KB", bytes / 1024.0);
		}
		return String.format(locale, "%.1f MB", bytes / (1024.0 * 1024.0));
	}

}
