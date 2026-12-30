/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.document;

import java.util.List;

import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions on the documents an agent writes, objects of
 * {@link GeneratedDocument}.
 *
 * @see GeneratedDocuments
 */
@ScriptPrefix("aiDocument")
public class DocumentFunctions extends TLScriptFunctions {

	/**
	 * Exports a document an agent wrote to a file.
	 *
	 * <p>
	 * Example: a command offering a document as PDF file: <code>aiDocumentExport($report, "pdf")</code>,
	 * as the result of an <code>&lt;execute-script&gt;</code> handed to a <code>&lt;download/&gt;</code>.
	 * </p>
	 *
	 * @param document
	 *        A {@link GeneratedDocument}.
	 * @param format
	 *        The format of the file, one of <code>aiDocumentFormats($document)</code>: a Markdown
	 *        document exports to <code>md</code>, <code>html</code> and <code>pdf</code>, an HTML
	 *        document to <code>html</code> and <code>pdf</code>. A document of kind
	 *        <code>script</code> exports only the file its script made when it was written, e.g.
	 *        <code>pptx</code>; the script is not run again. Without it, the first of these.
	 * @return The file; a text document is named after its title. <code>null</code>, if the user may
	 *         not read what the file is made of.
	 */
	@Label("Export a document of an agent")
	@SideEffectFree
	public static BinaryData export(@Mandatory TLObject document, String format,
			@UsesSecurity boolean usesSecurity) {
		GeneratedDocument generated = generated(document);
		if (usesSecurity && !mayRead(generated, GeneratedDocument.KIND_ATTR, GeneratedDocument.TITLE_ATTR,
			GeneratedDocument.SOURCE_ATTR, GeneratedDocument.FILE_ATTR)) {
			return null;
		}
		return GeneratedDocuments.export(generated, GeneratedDocuments.format(generated, format));
	}

	/**
	 * The names of the formats a document an agent wrote is exported to, the default first.
	 *
	 * <p>
	 * Example: <code>aiDocumentFormats($report)</code> is <code>["md", "html", "pdf"]</code> for a
	 * Markdown document.
	 * </p>
	 *
	 * @param document
	 *        A {@link GeneratedDocument}.
	 * @return The format names, each usable with <code>aiDocumentExport()</code>. Empty, if the user
	 *         may not read the format.
	 */
	@Label("Export formats of a document of an agent")
	@SideEffectFree
	public static List<String> formats(@Mandatory TLObject document, @UsesSecurity boolean usesSecurity) {
		GeneratedDocument generated = generated(document);
		if (usesSecurity && !mayReadFormat(generated)) {
			return List.of();
		}
		return GeneratedDocuments.formats(generated).stream().map(DocumentFormat::name).toList();
	}

	/**
	 * The name of a format of a document an agent wrote as the user reads it, e.g.
	 * <code>PPTX</code> for a presentation a script made or <code>Markdown</code> for a Markdown
	 * text.
	 *
	 * <p>
	 * Example: <code>aiDocumentFormatLabel($report)</code> names the format of a document in a list
	 * of documents.
	 * </p>
	 *
	 * @param document
	 *        A {@link GeneratedDocument}.
	 * @param format
	 *        The format, one of <code>aiDocumentFormats($document)</code>. Without it, the first of
	 *        these.
	 * @return The name in the language of the user, <code>null</code> when no format is given and
	 *         the document has none, e.g. a document of kind <code>script</code> without its file, or
	 *         if the user may not read the format.
	 */
	@Label("Format name of a document of an agent")
	@SideEffectFree
	public static String formatLabel(@Mandatory TLObject document, String format,
			@UsesSecurity boolean usesSecurity) {
		GeneratedDocument generated = generated(document);
		if (usesSecurity && !mayReadFormat(generated)) {
			return null;
		}
		if ((format == null || format.isBlank()) && GeneratedDocuments.formats(generated).isEmpty()) {
			return null;
		}
		return Resources.getInstance().getString(GeneratedDocuments.format(generated, format).label());
	}

	/** The format follows from the kind of the document, and from its file. */
	private static boolean mayReadFormat(GeneratedDocument document) {
		return mayRead(document, GeneratedDocument.KIND_ATTR, GeneratedDocument.FILE_ATTR);
	}

	private static boolean mayRead(GeneratedDocument document, String... attributes) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		for (String attribute : attributes) {
			if (!rights.isReadAllowed(document, document.tType().getPartOrFail(attribute))) {
				return false;
			}
		}
		return true;
	}

	private static GeneratedDocument generated(TLObject document) {
		if (document instanceof GeneratedDocument generated) {
			return generated;
		}
		throw new TopLogicException(
			I18NConstants.ERROR_NO_DOCUMENT__OBJECT.fill(MetaLabelProvider.INSTANCE.getLabel(document)));
	}

}
