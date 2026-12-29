/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.form;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.layout.ModelSpec;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.channel.linking.impl.ChannelLinking;
import com.top_logic.layout.channel.linking.impl.DirectLinking;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.mig.html.layout.tiles.component.ComponentTile;
import com.top_logic.mig.html.layout.tiles.component.LabelBasedPreview;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link LabelBasedPreview} whose label, description, and image are computed from the model of
 * the preview by configured functions.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class ExprBasedTilePreview extends LabelBasedPreview<ExprBasedTilePreview.Config> {

	/**
	 * Typed configuration interface definition for {@link ExprBasedTilePreview}.
	 * 
	 * @author <a href="mailto:dbu@top-logic.com">dbu</a>
	 */
	@DisplayOrder({
		Config.MODEL,
		Config.LABEL,
		Config.DESCRIPTION,
		Config.IMAGE,
	})
	public interface Config extends LabelBasedPreview.Config<ExprBasedTilePreview> {

		/** Configuration name for the value of {@link #getLabel()}. */
		String LABEL = "label";

		/** Configuration name for the value of {@link #getDescription()}. */
		String DESCRIPTION = "description";

		/** Configuration name for the value of {@link #getImage()}. */
		String IMAGE = "image";

		/** Configuration name for the value of {@link #getModel()}. */
		String MODEL = "model";

		/**
		 * Actually unused.
		 */
		@Override
		@Hidden
		ThemeImage getIcon();

		/**
		 * {@link ModelSpec} that is used to compute {@link #getLabel()}, {@link #getDescription()},
		 * and {@link #getImage()} from.
		 */
		@Mandatory
		@Name(MODEL)
		@ImplementationClassDefault(DirectLinking.class)
		ModelSpec getModel();

		/**
		 * The label of the preview.
		 */
		@Mandatory
		@Name(LABEL)
		PolymorphicConfiguration<? extends PreviewText> getLabel();

		/**
		 * The description of the preview.
		 *
		 * <p>
		 * When nothing is configured, no description is rendered.
		 * </p>
		 */
		@Name(DESCRIPTION)
		PolymorphicConfiguration<? extends PreviewText> getDescription();

		/**
		 * The icon of the preview.
		 *
		 * <p>
		 * When nothing is configured, no image is rendered.
		 * </p>
		 */
		@Name(IMAGE)
		PolymorphicConfiguration<? extends PreviewImage> getImage();

		/**
		 * Computation of a text displayed in an {@link ExprBasedTilePreview}.
		 */
		interface PreviewText {

			/**
			 * The text to display.
			 *
			 * @param model
			 *        The {@link Config#getModel() model} of the preview.
			 * @return The text to display, or <code>null</code> to display nothing.
			 */
			String getText(Object model);

		}

		/**
		 * Computation of the icon of an {@link ExprBasedTilePreview}.
		 */
		interface PreviewImage {

			/**
			 * The icon of the preview.
			 *
			 * @param model
			 *        The {@link Config#getModel() model} of the preview.
			 * @return The icon to display, or <code>null</code> to display no icon. A TL-Script may
			 *         return the encoded form of an image, e.g. <code>css:fas fa-bug</code>, or an
			 *         object whose icon is displayed.
			 */
			ThemeImage getImage(Object model);

		}

	}

	private final Config.PreviewText _description;

	private final Config.PreviewImage _image;

	private final Config.PreviewText _label;

	private final ChannelLinking _model;

	/**
	 * Create a {@link ExprBasedTilePreview}.
	 * 
	 * @param context
	 *        the {@link InstantiationContext} to create the new object in
	 * @param config
	 *        the configuration object to be used for instantiation
	 */
	public ExprBasedTilePreview(InstantiationContext context, Config config) {
		super(context, config);
		_model = context.getInstance(config.getModel());
		_label = context.getInstance(config.getLabel());
		_image = context.getInstance(config.getImage());
		_description = context.getInstance(config.getDescription());
	}

	/**
	 * Evaluates the configured label expression.
	 *
	 * <p>
	 * If the expression reads a value the user must not read ({@link ReadDenied}), the label is the
	 * {@link MaskedValues#placeholder()}.
	 * </p>
	 */
	@Override
	protected HTMLFragment labelContent(ComponentTile tile) {
		return text(_label, tile);
	}

	/**
	 * Evaluates the configured image expression.
	 *
	 * <p>
	 * If the expression reads a value the user must not read ({@link ReadDenied}), there is no icon.
	 * </p>
	 */
	@Override
	protected ThemeImage icon(ComponentTile tile) {
		if (_image == null) {
			return null;
		}
		try {
			return ReadDenied.orElse(() -> _image.getImage(model(tile)), null);
		} catch (TopLogicException ex) {
			InfoService.showError(ex.getErrorKey());
			markPreviewWithError();
			return null;
		}
	}

	/**
	 * Evaluates the configured description expression.
	 *
	 * <p>
	 * If the expression reads a value the user must not read ({@link ReadDenied}), the description
	 * is the {@link MaskedValues#placeholder()}.
	 * </p>
	 */
	@Override
	protected HTMLFragment descriptionContent(ComponentTile tile) {
		return text(_description, tile);
	}

	private HTMLFragment text(Config.PreviewText text, ComponentTile tile) {
		if (text != null) {
			String content = ReadDenied.orElseGet(() -> text.getText(model(tile)), MaskedValues::placeholder);
			if (content != null) {
				return Fragments.text(content);
			}
		}
		return Fragments.empty();
	}

	private Object model(ComponentTile tile) {
		return ChannelLinking.eval(tile.getTileComponent(), _model);
	}

}
