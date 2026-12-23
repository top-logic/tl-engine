/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.gui.config;

import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.NamedResource;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.layout.basic.ThemeImage;

/**
 * Configuration of the icon libraries an icon can be chosen from.
 * 
 * @author <a href="mailto:iwi@top-logic.com">Isabell Wittich</a>
 */
public interface IconLibraryConfig extends ConfigurationItem {

	/**
	 * List of files including {@link ThemeImage}s.
	 */
	@Key(NamedResource.NAME_ATTRIBUTE)
	List<ThemeImageMetaData> getResources();

	/**
	 * height of displayed control
	 */
	@IntDefault(200)
	int getHeight();

	/**
	 * width of displayed control
	 */
	@IntDefault(300)
	int getWidth();

}
