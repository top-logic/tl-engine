/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Evaluation of an SPDX license expression.
 *
 * <p>
 * <code>WITH</code> binds stronger than <code>AND</code>, which binds stronger than <code>OR</code>.
 * The choice of an <code>OR</code> is the most permissive license, an <code>AND</code> is as strict as
 * its strictest license.
 * </p>
 */
class LicenseExpression {

	private static final String OR = "OR";

	private static final String AND = "AND";

	private static final String WITH = "WITH";

	private static final String OPEN = "(";

	private static final String CLOSE = ")";

	private static final Pattern TOKEN = Pattern.compile("[()]|[^()\\s]+");

	private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9.:-]+\\+?");

	/** Depth of parentheses no meaningful expression exceeds. */
	private static final int MAX_DEPTH = 100;

	private final List<String> _tokens = new ArrayList<>();

	private final LicenseCategories _categories;

	private int _position;

	private int _depth;

	private LicenseExpression(String expression, LicenseCategories categories) {
		_categories = categories;
		Matcher matcher = TOKEN.matcher(expression);
		while (matcher.find()) {
			_tokens.add(matcher.group());
		}
	}

	/**
	 * The category of the given expression, {@link LicenseCategory#UNDETERMINED} if the text is not
	 * a valid expression.
	 */
	static LicenseCategory evaluate(String expression, LicenseCategories categories) {
		LicenseExpression parser = new LicenseExpression(expression, categories);
		try {
			LicenseCategory result = parser.parseOr();
			return parser._position == parser._tokens.size() ? result : LicenseCategory.UNDETERMINED;
		} catch (IllegalArgumentException ex) {
			return LicenseCategory.UNDETERMINED;
		}
	}

	private LicenseCategory parseOr() {
		LicenseCategory result = parseAnd();
		while (skip(OR)) {
			result = result.or(parseAnd());
		}
		return result;
	}

	private LicenseCategory parseAnd() {
		LicenseCategory result = parseLicense();
		while (skip(AND)) {
			result = result.and(parseLicense());
		}
		return result;
	}

	private LicenseCategory parseLicense() {
		if (skip(OPEN)) {
			if (++_depth > MAX_DEPTH) {
				throw new IllegalArgumentException("Too many parentheses.");
			}
			LicenseCategory result = parseOr();
			if (!skip(CLOSE)) {
				throw new IllegalArgumentException("Missing closing parenthesis.");
			}
			_depth--;
			return result;
		}
		String license = identifier();
		return skip(WITH) ? _categories.getLicense(license, identifier()) : _categories.getLicense(license);
	}

	private boolean skip(String token) {
		boolean result = _position < _tokens.size() && token.equalsIgnoreCase(_tokens.get(_position));
		if (result) {
			_position++;
		}
		return result;
	}

	private String identifier() {
		if (_position < _tokens.size()) {
			String token = _tokens.get(_position++);
			boolean operator =
				token.equalsIgnoreCase(OR) || token.equalsIgnoreCase(AND) || token.equalsIgnoreCase(WITH);
			if (!operator && IDENTIFIER.matcher(token).matches()) {
				return token;
			}
		}
		throw new IllegalArgumentException("Missing license identifier.");
	}

}
