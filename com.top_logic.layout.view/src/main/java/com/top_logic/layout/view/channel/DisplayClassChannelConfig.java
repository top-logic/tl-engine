/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.responsive.DisplayClass;

/**
 * Configuration of a read-only channel holding the display class of the browser window.
 *
 * <p>
 * The value is the name of the {@link DisplayClass} of the window the view is shown in, as a text:
 * <code>"compact"</code> for a narrow window (a phone), <code>"regular"</code> for a wide one. It is
 * right from the first display on, and follows the window being resized across the breakpoint. A
 * script reading the channel compares it with one of the two words:
 * </p>
 *
 * <pre>
 * &lt;channels&gt;
 *   &lt;channel name="selection"/&gt;
 *   &lt;display-class-channel name="display"/&gt;
 *   &lt;derived-channel name="shown"
 *     expr="$selection == null &amp;&amp; $display == 'regular' ? all(`my.module:MyType`).firstElement() : $selection"
 *     inputs="selection, display"
 *   /&gt;
 * &lt;/channels&gt;
 * </pre>
 *
 * <p>
 * Use it where a value depends on the display class. Content that is arranged differently belongs
 * into a <code>&lt;display-switch&gt;</code>, which builds the arrangement anew when the class
 * changes.
 * </p>
 */
@TagName("display-class-channel")
public interface DisplayClassChannelConfig extends ChannelConfig {

	@Override
	@ClassDefault(DisplayClassChannelFactory.class)
	Class<? extends ChannelFactory> getImplementationClass();

}
