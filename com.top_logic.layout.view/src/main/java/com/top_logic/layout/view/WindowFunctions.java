/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.TLContextManager;

/**
 * TL-Script functions about what the browser window a script works for displays.
 *
 * <p>
 * The window is the one whose command, channel or element evaluates the script: everything done
 * for a window runs in the sub-session of that window. A script evaluated for no window - in a
 * background job of its own, say - finds no display.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #displayedValue(String)} is called <code>windowDisplayedValue</code>.
 */
@ScriptPrefix("window")
public class WindowFunctions extends TLScriptFunctions {

	/**
	 * The value the displayed views of the current window anchor under a key, e.g. the name of
	 * the help page describing what the user sees.
	 *
	 * <p>
	 * Of the views the user sees, the most deeply nested one anchoring a value wins: a view shown
	 * inside another view describes the display more closely. Content that is not shown - the tab
	 * not selected, the frame of a tile stack covered by another one - does not count. An open
	 * dialog naming a value wins over the page it is shown on.
	 * </p>
	 *
	 * <pre>
	 * windowDisplayedValue("help")
	 * </pre>
	 *
	 * @param key
	 *        The key of the value, e.g. <code>help</code> for the help page a view names with its
	 *        attribute <code>help</code>.
	 * @return The value, {@code null} if no displayed view anchors one under the key, or if the
	 *         script works for no window.
	 *
	 * @see ReactControl#anchorValue(String, Object)
	 * @see SSEUpdateQueue#displayedValue(String)
	 */
	@Label("Value of the displayed view")
	@SideEffectFree
	public static Object displayedValue(@Mandatory String key) {
		SSEUpdateQueue queue = ReactWindowRegistry.queueDisplaying(TLContextManager.getSubSession());
		return queue == null ? null : queue.displayedValue(key);
	}

}
