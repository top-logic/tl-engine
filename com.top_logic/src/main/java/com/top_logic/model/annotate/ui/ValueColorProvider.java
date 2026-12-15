/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.ui;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptWithoutSecurity;

/**
 * Algorithm answering the color a value is displayed with.
 *
 * <p>
 * Not every value has a color: a value the algorithm knows no color for is displayed in the
 * default way.
 * </p>
 *
 * @see AnnotationValueColorProvider#INSTANCE
 */
public interface ValueColorProvider {

	/**
	 * {@link ValueColorProvider} answering no color for every value.
	 */
	ValueColorProvider NONE = value -> null;

	/**
	 * The color the given value is displayed with.
	 *
	 * <p>
	 * A TL-Script implementing this method answers an enumeration literal carrying a color
	 * annotation, or the name of a color role of the design system: <code>neutral</code>,
	 * <code>brand</code>, <code>error</code>, <code>warning</code>, <code>success</code>,
	 * <code>info</code>, or <code>category-1</code> to <code>category-8</code>. For any other
	 * result, and for <code>null</code>, the value has no color.
	 * </p>
	 *
	 * @implNote The result of a script is converted by {@link ToValueColor}. The script runs
	 *           without access checks, like the label, icon and color the model computes for an
	 *           object: it represents the object and must not abort the display for a value the
	 *           user may not read.
	 *
	 * @param value
	 *        The value to display. May be <code>null</code>.
	 * @return The color of the given value, or <code>null</code> if it has none.
	 */
	@ScriptConversion(ToValueColor.class)
	@ScriptWithoutSecurity
	ValueColor colorOf(Object value);

}
