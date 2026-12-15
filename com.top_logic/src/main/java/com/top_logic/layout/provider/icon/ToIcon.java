/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.provider.icon;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.layout.basic.ThemeImage;

/**
 * {@link ValueConverter} converting a script value to the icon of an object.
 *
 * <p>
 * The value is interpreted by {@link ThemeImage#fromValue(Object)}: an icon is taken as it is,
 * image data becomes the image it contains, a text is the encoded form of an icon (e.g.
 * <code>css:fas fa-car-side</code>). Every other value (<code>null</code>, an empty text, a number,
 * a model object, a list) denotes no icon and is converted to <code>null</code>, for which the
 * static icon of the type of the object is displayed.
 * </p>
 *
 * @see ScriptConversion
 * @see IconProvider#getIcon(Object, com.top_logic.layout.Flavor)
 */
public final class ToIcon implements ValueConverter {

	/** Singleton {@link ToIcon} instance. */
	public static final ToIcon INSTANCE = new ToIcon();

	private ToIcon() {
		// Singleton constructor.
	}

	@Override
	public ThemeImage fromScript(Object scriptValue) {
		return ThemeImage.fromValue(scriptValue);
	}

}
