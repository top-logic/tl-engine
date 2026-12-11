/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.form;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.layout.form.FormMember;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.tiles.document.AbstractDisplayDocumentBuilder;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * {@link AbstractDisplayDocumentBuilder} computing the document to display from the given business
 * model by a configured {@link Config.DocumentProvider}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class DisplayDocumentBuilder extends AbstractDisplayDocumentBuilder<DisplayDocumentBuilder.Config> {

	/**
	 * Typed configuration interface definition for {@link DisplayDocumentBuilder}.
	 * 
	 * @author <a href="mailto:dbu@top-logic.com">dbu</a>
	 */
	public interface Config extends PolymorphicConfiguration<DisplayDocumentBuilder> {

		/** Configuration name for {@link #getDocument()}. */
		String DOCUMENT = "document";

		/**
		 * The document to be displayed for the business model.
		 */
		@Name(DOCUMENT)
		@Mandatory
		PolymorphicConfiguration<? extends DocumentProvider> getDocument();

		/**
		 * Computation of the document displayed for a business object.
		 *
		 * @see DocumentTilePreview.Config#getDocument()
		 */
		interface DocumentProvider {

			/**
			 * The document to display.
			 *
			 * @param model
			 *        The business object to display the document for.
			 * @return The document to display, or <code>null</code>, if there is none.
			 */
			BinaryDataSource getDocument(TLObject model);

		}

	}

	private final Config.DocumentProvider _document;

	/**
	 * Create a {@link DisplayDocumentBuilder}.
	 * 
	 * @param context
	 *        The {@link InstantiationContext} to create the new object in.
	 * @param config
	 *        The configuration object to be used for instantiation.
	 */
	public DisplayDocumentBuilder(InstantiationContext context, Config config) {
		super(context, config);
		_document = context.getInstance(config.getDocument());
	}

	@Override
	public boolean supportsModel(Object aModel, LayoutComponent aComponent) {
		return searchDocument(aModel) != null;
	}


	@Override
	protected FormMember createField(String fieldName, Object businessModel, LayoutComponent component) {
		BinaryDataSource document = searchDocument(businessModel);
		return createDisplayPDFField(fieldName, document);
	}

	/**
	 * The document the configured expression finds for the given model.
	 *
	 * <p>
	 * If the expression reads a value the user must not read ({@link ReadDenied}), there is no
	 * document.
	 * </p>
	 */
	private BinaryDataSource searchDocument(Object businessModel) {
		if (!(businessModel instanceof TLObject model)) {
			return null;
		}
		return ReadDenied.orElse(() -> _document.getDocument(model), null);
	}

}
