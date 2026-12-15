/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.html;

import java.util.regex.Pattern;

import com.top_logic.basic.exception.I18NException;

/**
 * Checker for an attribute that holds a URL, for example the href attribute of a HTML anchor tag
 * or the src attribute of an image.
 *
 * <p>
 * The value is checked as the URL parser of the browser reads it: the parser removes each tab and
 * line break, and the control characters and spaces at the start and at the end.
 * </p>
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class LinkAttributeChecker implements AttributeChecker {

	private static final Pattern JAVASCRIPT = Pattern.compile("javascript\\s*:", Pattern.CASE_INSENSITIVE);

	private static final Pattern TAB_OR_LINE_BREAK = Pattern.compile("[\\t\\n\\r]");

	@Override
	public void check(String content) throws I18NException {
		if (JAVASCRIPT.matcher(asURLParserReads(content)).lookingAt()) {
			throw new UnsafeHTMLException(I18NConstants.NO_JAVASCRIPT_ALLOWED);
		}
	}

	/**
	 * The given URL without tabs and line breaks, and without control characters and spaces at
	 * the start and at the end.
	 */
	private static String asURLParserReads(String url) {
		String result = TAB_OR_LINE_BREAK.matcher(url).replaceAll("");
		int start = 0;
		int end = result.length();
		while (start < end && result.charAt(start) <= ' ') {
			start++;
		}
		while (end > start && result.charAt(end - 1) <= ' ') {
			end--;
		}
		return result.substring(start, end);
	}

}
