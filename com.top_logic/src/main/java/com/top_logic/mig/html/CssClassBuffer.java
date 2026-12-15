/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.mig.html;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.xml.TagWriter;

/**
 * {@link Appendable} building the value of a {@link HTMLConstants#CLASS_ATTR} outside of a
 * {@link TagWriter}.
 *
 * <p>
 * Each call of {@link #append(CharSequence)} adds one or more complete CSS classes. The buffer
 * separates them from the classes added before, as a {@link TagWriter} does after
 * {@link TagWriter#beginCssClasses()}. Empty contributions are ignored.
 * </p>
 *
 * @see HTMLUtil#appendCSSClass(Appendable, String)
 */
public class CssClassBuffer implements Appendable {

	private final StringBuilder _classes = new StringBuilder();

	@Override
	public CssClassBuffer append(CharSequence cssClass) {
		String value = cssClass == null ? "" : cssClass.toString().trim();
		if (!StringServices.isEmpty(value)) {
			HTMLUtil.appendCSSClass(_classes, value);
		}
		return this;
	}

	@Override
	public CssClassBuffer append(CharSequence cssClass, int start, int end) {
		return append(cssClass == null ? null : cssClass.subSequence(start, end));
	}

	@Override
	public CssClassBuffer append(char cssClass) {
		return append(String.valueOf(cssClass));
	}

	/**
	 * The classes added so far, separated by a space. The empty string, if there are none.
	 */
	@Override
	public String toString() {
		return _classes.toString();
	}

}
