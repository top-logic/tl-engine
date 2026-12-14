/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.provider.icon;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptHidden;
import com.top_logic.basic.config.script.ScriptWithoutSecurity;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.basic.ThemeImage;

/**
 * Provider computing the icon for an object.
 * 
 * @see ResourceProvider#getImage(Object, Flavor)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface IconProvider {

	/**
	 * {@link IconProvider} delivering no icons for all arguments.
	 */
	IconProvider NONE = (x, f) -> ThemeImage.none();

	/**
	 * Compute the icon for displaying the given object.
	 * 
	 * @param object
	 *        The object to display.
	 * 
	 * @return The icon to represent the given object with.
	 * 
	 * @see #getIcon(Object, Flavor)
	 */
	default ThemeImage getIcon(Object object) {
		return getIcon(object, Flavor.DEFAULT);
	}

	/**
	 * Compute the icon for displaying the given object.
	 * 
	 * @param object
	 *        The object to display.
	 * @param flavor
	 *        See {@link ResourceProvider#getImage(Object, Flavor)}.
	 * 
	 * @return The icon to represent the given object with.
	 * 
	 * @implNote A TL-Script implementing this method receives the object only. Its result is
	 *           converted by {@link ToIcon}. The script runs without access checks, like the label,
	 *           icon and color the model computes for an object: it represents the object and must
	 *           not abort the display for a value the user may not read.
	 * 
	 * @see #getIcon(Object)
	 */
	@ScriptConversion(ToIcon.class)
	@ScriptWithoutSecurity
	ThemeImage getIcon(Object object, @ScriptHidden Flavor flavor);

}
