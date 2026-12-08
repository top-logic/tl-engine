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

/**
 * {@link DocumentKind} of an HTML text: a complete page or a fragment, exported as HTML and PDF.
 *
 * <p>
 * A fragment is made a page in the style of a document; a page keeps its own style. The exported
 * HTML file keeps what was written, scripts and external references included: showing it is the
 * business of the frame, which runs no script and loads nothing from another origin.
 * </p>
 */
public class HtmlKind extends AbstractDocumentKind<HtmlKind.Config<?>> {

	/**
	 * Configuration of a {@link HtmlKind}.
	 */
	public interface Config<I extends HtmlKind> extends DocumentKind.Config<I> {

		@Override
		@ClassDefault(HtmlKind.class)
		Class<? extends I> getImplementationClass();
	}

	private static final List<DocumentFormat> FORMATS = List.of(DocumentFormat.HTML, DocumentFormat.PDF);

	/**
	 * Creates a {@link HtmlKind} from configuration.
	 */
	public HtmlKind(InstantiationContext context, Config<?> config) {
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
		return DocumentPages.isPage(source) ? source : DocumentPages.page(name, source);
	}

	@Override
	public BinaryData export(DocumentContent document, DocumentFormat format) {
		String name = document.name();
		String source = document.source();
		if (format.equals(DocumentFormat.HTML)) {
			return DocumentPages.file(name, view(name, source), format);
		}
		return DocumentPages.pdf(name, view(name, source));
	}

}
