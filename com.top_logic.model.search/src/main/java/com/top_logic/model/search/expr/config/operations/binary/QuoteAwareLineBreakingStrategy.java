/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import org.xhtmlrenderer.css.style.CalculatedStyle;
import org.xhtmlrenderer.layout.breaker.BreakPoint;
import org.xhtmlrenderer.layout.breaker.BreakPointsProvider;
import org.xhtmlrenderer.layout.breaker.LineBreakingStrategy;

/**
 * {@link LineBreakingStrategy} that keeps typographic quotation marks with the word they enclose.
 *
 * <p>
 * The line breaking of the JDK, which the PDF renderer uses by default, allows a break between a
 * word and an adjacent quotation mark, e.g. before the closing mark of <code>„Hallo“</code>, so a
 * closing mark could wrap alone onto the next line. This strategy drops every break point of the
 * given strategy where a quotation mark touches a character that is not white space: directly
 * before a quotation mark that follows such a character, and directly after a quotation mark.
 * </p>
 *
 * <p>
 * The rule does not depend on whether a mark opens or closes a quotation, because the same mark
 * plays both roles in different languages (<code>“</code> closes in German and opens in English,
 * <code>»</code> opens in German and closes in French).
 * </p>
 */
final class QuoteAwareLineBreakingStrategy implements LineBreakingStrategy {

	private static final String QUOTATION_MARKS = "„“”‚‘’«»‹›";

	private final LineBreakingStrategy _delegate;

	/**
	 * Creates a {@link QuoteAwareLineBreakingStrategy}.
	 *
	 * @param delegate
	 *        The strategy whose break points are filtered.
	 */
	QuoteAwareLineBreakingStrategy(LineBreakingStrategy delegate) {
		_delegate = delegate;
	}

	@Override
	public BreakPointsProvider getBreakPointsProvider(String text, String lang, CalculatedStyle style) {
		BreakPointsProvider breakPoints = _delegate.getBreakPointsProvider(text, lang, style);
		return () -> {
			while (true) {
				BreakPoint next = breakPoints.next();
				if (isAllowed(text, next.getPosition())) {
					return next;
				}
			}
		};
	}

	/**
	 * Whether a line may break before the character at the given position.
	 */
	static boolean isAllowed(String text, int position) {
		if (position <= 0 || position >= text.length()) {
			return true;
		}
		char before = text.charAt(position - 1);
		if (isQuotationMark(before)) {
			return false;
		}
		return Character.isWhitespace(before) || !isQuotationMark(text.charAt(position));
	}

	private static boolean isQuotationMark(char ch) {
		return QUOTATION_MARKS.indexOf(ch) >= 0;
	}

}
