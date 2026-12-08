/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import java.util.List;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.form.format.CommonMark;

/**
 * {@link DocumentKind} of a Markdown text: shown rendered, exported as Markdown, HTML and PDF.
 *
 * <p>
 * The Markdown is rendered with HTML in it escaped, so the text cannot bring markup of its own into
 * the page.
 * </p>
 *
 * @see CommonMark#toHtml(String)
 */
public class MarkdownKind extends AbstractDocumentKind<MarkdownKind.Config<?>> {

	/**
	 * Configuration of a {@link MarkdownKind}.
	 */
	public interface Config<I extends MarkdownKind> extends DocumentKind.Config<I> {

		@Override
		@ClassDefault(MarkdownKind.class)
		Class<? extends I> getImplementationClass();
	}

	private static final List<DocumentFormat> FORMATS =
		List.of(DocumentFormat.MARKDOWN, DocumentFormat.HTML, DocumentFormat.PDF);

	/**
	 * Creates a {@link MarkdownKind} from configuration.
	 */
	public MarkdownKind(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public List<DocumentFormat> getFormats(DocumentContent document) {
		return FORMATS;
	}

	@Override
	public String view(DocumentContent document) {
		return view(document.name(), document.source());
	}

	private static String view(String name, String source) {
		return DocumentPages.page(name, CommonMark.toHtml(source));
	}

	@Override
	public BinaryData export(DocumentContent document, DocumentFormat format) {
		String name = document.name();
		String source = document.source();
		if (format.equals(DocumentFormat.MARKDOWN)) {
			return DocumentPages.file(name, source, format);
		}
		if (format.equals(DocumentFormat.HTML)) {
			return DocumentPages.file(name, view(name, source), format);
		}
		return DocumentPages.pdf(name, view(name, source));
	}

}
