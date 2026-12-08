/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import java.util.List;
import java.util.Locale;

import org.jsoup.nodes.Entities;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.readonly.ReadOnlyScripts;
import com.top_logic.model.search.readonly.ReadOnlyScripts.ChangingScript;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link DocumentKind} of a file made by a TL-Script, e.g. a presentation of
 * <code>pptDeck()</code>, a workbook of <code>excelFile()</code> or a designed PDF document of
 * <code>pdfFile()</code>.
 *
 * <p>
 * The source is the script, the recipe of the file. Each write of the source runs it read-only with
 * the rights of the writer ({@link ReadOnlyScripts}); its result must be a file, which is stored with
 * the document. Showing and exporting the document read the stored file and never run the script.
 * The file is the only export. It is shown by the {@link FileView} of its format, or as a card naming
 * it where there is none.
 * </p>
 */
public class ScriptKind extends AbstractDocumentKind<ScriptKind.Config<?>> {

	/**
	 * Configuration of a {@link ScriptKind}.
	 */
	public interface Config<I extends ScriptKind> extends DocumentKind.Config<I> {

		@Override
		@ClassDefault(ScriptKind.class)
		Class<? extends I> getImplementationClass();
	}

	/** The name of the format of a file whose name has no extension. */
	private static final String NO_EXTENSION = "file";

	/** The style of the card of a file without a view. */
	private static final String CARD_STYLE = "body{font-family:Helvetica,Arial,sans-serif;margin:0;padding:24px;"
		+ "background:#f4f4f4;color:#1a1a1a}"
		+ ".card{max-width:32em;background:#fff;border:1px solid #d0d0d0;border-radius:8px;padding:16px 20px}"
		+ "h1{font-size:1.2em;margin:0 0 8px}p{margin:4px 0}.hint{color:#666;margin-top:12px}";

	/**
	 * Creates a {@link ScriptKind} from configuration.
	 */
	public ScriptKind(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public boolean storesFile() {
		return true;
	}

	@Override
	public BinaryData generate(String source) {
		Object result;
		try {
			result = ReadOnlyScripts.evaluateReadOnly(source);
		} catch (ChangingScript ex) {
			throw new TopLogicException(I18NConstants.ERROR_SCRIPT_CHANGES_DATA__FUNCTION.fill(ex.getFunction()), ex);
		} catch (RuntimeException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_SCRIPT_FAILED__REASON.fill(ReadOnlyScripts.messageOf(ex)), ex);
		}
		if (!(result instanceof BinaryData file)) {
			throw new TopLogicException(I18NConstants.ERROR_SCRIPT_NO_FILE__RESULT.fill(describe(result)));
		}
		return file;
	}

	private static String describe(Object result) {
		if (result == null) {
			return "nothing";
		}
		String text = String.valueOf(result);
		String shortened = text.length() > 80 ? text.substring(0, 80) + "..." : text;
		return result.getClass().getSimpleName() + " " + shortened;
	}

	@Override
	public List<DocumentFormat> getFormats(DocumentContent document) {
		BinaryData file = document.file();
		return file == null ? List.of() : List.of(format(file));
	}

	@Override
	public String view(DocumentContent document) {
		BinaryData file = document.file();
		if (file == null) {
			return DocumentPages.page(document.name(),
				"<p>" + Entities.escape(Resources.getInstance().getString(I18NConstants.NO_FILE)) + "</p>");
		}
		FileView view = DocumentKinds.getInstance().getFileView(format(file).name());
		if (view != null) {
			return view.view(document.name(), file);
		}
		return card(document.name(), file);
	}

	@Override
	public BinaryData export(DocumentContent document, DocumentFormat format) {
		return document.file();
	}

	/**
	 * The format of a stored file: the extension of its name.
	 */
	public static DocumentFormat format(BinaryData file) {
		String name = file.getName() == null ? "" : file.getName();
		int dot = name.lastIndexOf('.');
		String extension = dot < 0 || dot == name.length() - 1 ? NO_EXTENSION
			: name.substring(dot + 1).toLowerCase(Locale.ROOT);
		return new DocumentFormat(extension, file.getContentType(), ResKey.text(extension.toUpperCase(Locale.ROOT)));
	}

	/**
	 * A page naming the file: its name, format and size.
	 */
	private static String card(String name, BinaryData file) {
		Resources resources = Resources.getInstance();
		return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>" + Entities.escape(name)
			+ "</title><style>" + CARD_STYLE + "</style></head><body><div class=\"card\"><h1>"
			+ Entities.escape(String.valueOf(file.getName())) + "</h1><p>"
			+ Entities.escape(resources.getString(format(file).label())) + ", "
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
