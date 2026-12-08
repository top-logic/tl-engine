/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import java.util.List;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.Resources;

/**
 * TL-Script functions on documents: objects of a type annotated with {@link TLDocument}.
 */
@ScriptPrefix("document")
public class DocumentFunctions extends TLScriptFunctions {

	/**
	 * Exports a document to a file.
	 *
	 * <p>
	 * Example: a command offering a document as PDF file:
	 * <code>documentExport($report, "pdf")</code>, as the result of an
	 * <code>&lt;execute-script&gt;</code> handed to a <code>&lt;download/&gt;</code>.
	 * </p>
	 *
	 * @param document
	 *        An object of a type annotated as document, e.g.
	 *        <code>&lt;document name="name" source="text" kind="markdown"/&gt;</code>.
	 * @param format
	 *        The format of the file, one of <code>documentFormats($document)</code>: a Markdown
	 *        document exports to <code>md</code>, <code>html</code> and <code>pdf</code>, an HTML
	 *        document to <code>html</code> and <code>pdf</code>. A document of kind
	 *        <code>script</code> exports only the file its script made when it was written, e.g.
	 *        <code>pptx</code>; the script is not run again. Without it, the first of these.
	 * @return The file; a text document is named after the document.
	 */
	@Label("Export a document")
	@SideEffectFree
	public static BinaryData export(@Mandatory TLObject document, String format) {
		DocumentType type = DocumentType.ofOrFail(document);
		return type.export(document, type.format(document, format));
	}

	/**
	 * The names of the formats a document is exported to, the default first.
	 *
	 * <p>
	 * Example: <code>documentFormats($report)</code> is <code>["md", "html", "pdf"]</code> for a
	 * Markdown document.
	 * </p>
	 *
	 * @param document
	 *        An object of a type annotated as document.
	 * @return The format names, each usable with <code>documentExport()</code>.
	 */
	@Label("Export formats of a document")
	@SideEffectFree
	public static List<String> formats(@Mandatory TLObject document) {
		return DocumentType.ofOrFail(document).formats(document).stream().map(DocumentFormat::name).toList();
	}

	/**
	 * The name of a format of a document as the user reads it, e.g. <code>PPTX</code> for a
	 * presentation a script made or <code>Markdown</code> for a Markdown text.
	 *
	 * <p>
	 * Example: <code>documentFormatLabel($report)</code> names the format of a document in a list
	 * of documents.
	 * </p>
	 *
	 * @param document
	 *        An object of a type annotated as document.
	 * @param format
	 *        The format, one of <code>documentFormats($document)</code>. Without it, the first of
	 *        these.
	 * @return The name in the language of the user, <code>null</code> when no format is given and
	 *         the document has none, e.g. a document of kind <code>script</code> without its file.
	 */
	@Label("Format name of a document")
	@SideEffectFree
	public static String formatLabel(@Mandatory TLObject document, String format) {
		DocumentType type = DocumentType.ofOrFail(document);
		if ((format == null || format.isBlank()) && type.formats(document).isEmpty()) {
			return null;
		}
		return Resources.getInstance().getString(type.format(document, format).label());
	}

}
