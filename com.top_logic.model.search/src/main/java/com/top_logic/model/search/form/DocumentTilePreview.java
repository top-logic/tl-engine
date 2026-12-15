/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.form;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.layout.ModelSpec;
import com.top_logic.layout.channel.linking.impl.ChannelLinking;
import com.top_logic.layout.form.control.DisplayPDFControl;
import com.top_logic.mig.html.layout.tiles.component.ComponentTile;
import com.top_logic.mig.html.layout.tiles.component.StaticPreview;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * Tile preview to display a PDF document as preview in a tile.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class DocumentTilePreview extends StaticPreview<DocumentTilePreview.Config> {

	/**
	 * Configuration of a {@link DocumentTilePreview}.
	 */
	public interface Config extends StaticPreview.Config {

		/** Configuration name for {@link #getDocument()}. */
		String DOCUMENT = "document";

		/** Configuration name for {@link #getModel()}. */
		String MODEL = "model";

		/**
		 * The document to be displayed for the business {@link #getModel() model}.
		 */
		@Name(DOCUMENT)
		@Mandatory
		PolymorphicConfiguration<? extends DisplayDocumentBuilder.Config.DocumentProvider> getDocument();

		/**
		 * The business model the document is displayed for.
		 */
		@Name(MODEL)
		ModelSpec getModel();

	}

	private final DisplayDocumentBuilder.Config.DocumentProvider _document;

	private final ChannelLinking _model;

	/**
	 * Creates a new {@link DocumentTilePreview}.
	 */
	public DocumentTilePreview(InstantiationContext context, Config config) {
		super(context, config);
		_document = context.getInstance(config.getDocument());
		_model = context.getInstance(config.getModel());
	}

	@Override
	protected String getAdditionalPreviewClass(ComponentTile tile) {
		return "documentPreview";
	}

	@Override
	protected HTMLFragment image(ComponentTile tile) {
		if (getConfig().getIcon() != null) {
			// A preview icon is configured. Use this.
			return super.image(tile);
		}
		BinaryDataSource document = searchDocument(ChannelLinking.eval(tile.getTileComponent(), _model));
		return new DisplayPDFControl(document);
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
