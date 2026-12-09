/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import java.io.IOException;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.util.Resources;

/**
 * {@link ValueConverter} converting a script value to the HTML source of a tooltip.
 *
 * <p>
 * An {@link HTMLFragment} is rendered to its HTML source. A {@link ResKey} is resolved in the
 * language of the current user and encoded as text. Any other value is
 * {@link ScriptValues#asString(Object, String) converted to a string} and taken as HTML source.
 * For <code>null</code>, there is no tooltip.
 * </p>
 *
 * @see ScriptConversion
 * @see TooltipProvider#getTooltip(Object)
 */
public final class ToTooltipHtml implements ValueConverter {

	/** Singleton {@link ToTooltipHtml} instance. */
	public static final ToTooltipHtml INSTANCE = new ToTooltipHtml();

	private ToTooltipHtml() {
		// Singleton constructor.
	}

	@Override
	public String fromScript(Object scriptValue) {
		if (scriptValue == null) {
			return null;
		}
		if (scriptValue instanceof HTMLFragment html) {
			try (TagWriter out = new TagWriter()) {
				html.write(DefaultDisplayContext.getDisplayContext(), out);

				return out.toString();
			} catch (IOException ex) {
				Logger.error("Tooltip creation failed.", ex, ToTooltipHtml.class);
				return TagUtil.encodeXML("ERROR: " + ex.getMessage());
			}
		}
		if (scriptValue instanceof ResKey key) {
			return TagUtil.encodeXML(Resources.getInstance().getString(key));
		}
		return ScriptValues.asString(scriptValue, "");
	}

}
