/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.gui.config;

import java.util.Map;

import com.top_logic.basic.config.NamedResource;
import com.top_logic.basic.config.annotation.MapBinding;
import com.top_logic.layout.basic.ThemeImage;

/**
 * Config for the Metadata of a {@link NamedResource}.
 * 
 * @author <a href="mailto:iwi@top-logic.com">Isabell Wittich</a>
 */
public interface ThemeImageMetaData extends NamedResource {

	/**
	 * Mapping between the style of the ressource and the encoded {@link ThemeImage}s.
	 */
	@MapBinding(key = "style", attribute = "encoded-icon")
	Map<String, String> getIconMappings();
}
