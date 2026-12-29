/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.gui.config;

import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.NullDefault;

/**
 * Colors to be displayed by color chooser for direct selection.
 */
public interface ColorPaletteConfig extends ConfigurationItem {
	
	/**
	 * Height of the dialog in pixels.
	 */
	@IntDefault(250)
	int getHeight();
	
	/**
	 * Width of the dialog in pixels.
	 */
	@IntDefault(442)	
	int getWidth();

	/**
	 * Number of columns in the area with predefined colors.
	 */
	@IntDefault(4)
	int getColumns();

	/**
	 * Number of rows in the area with predefined colors.
	 */
	@IntDefault(4)
	int getRows();
	
	/**
	 * Predefined color of the named cell in the area with predefined colors.
	 * 
	 * <p>
	 * The color cells are named in an Excel-like fashion: A1,..., Z1 for the first row, A1,...,
	 * A99 for the first column.
	 * </p>
	 */
	@Key(ColorItem.NAME_ATTRIBUTE)
	Map<String,ColorItem> getColors();

	/**
	 * A {@link ColorItem} has a name which is the name of the cell for which this color is to
	 * be used and an hex value which defines the actual color value.
	 * 
	 * @see ColorPaletteConfig#getColors()
	 */
	interface ColorItem extends NamedConfigMandatory {
		/**
		 * Color hex value, <code>null</code> means no predefined color (can be customized by
		 * the user).
		 */
		@NullDefault
		public String getHexValue();
	}

}
