/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.tiles;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.layout.basic.fragments.ToFragment;

/**
 * Provider that delivers a part of the {@link ModelBasedTilePreview}.
 * 
 * @see Text
 * @see Content
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public interface TilePreviewPartProvider {

	/**
	 * Creates the part of the preview to display.
	 * 
	 * @param model
	 *        The model to create preview part for.
	 */
	HTMLFragment createPreviewPart(Object model);

	/**
	 * {@link TilePreviewPartProvider} that creates a textual part of the tile preview, either the
	 * label or the description.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	interface Text extends TilePreviewPartProvider {

		/**
		 * Creates the text to display.
		 *
		 * <p>
		 * A TL-Script implementing this method answers a value that can be displayed as text,
		 * e.g. a plain or internationalized string. For <code>null</code>, nothing is displayed.
		 * </p>
		 *
		 * @implNote The result of a script is converted by {@link ToFragment}.
		 */
		@Override
		@ScriptConversion(ToFragment.class)
		HTMLFragment createPreviewPart(Object model);

	}

	/**
	 * {@link TilePreviewPartProvider} that creates the actual content area of the tile preview.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	interface Content extends TilePreviewPartProvider {
		// marker interface
	}
}

