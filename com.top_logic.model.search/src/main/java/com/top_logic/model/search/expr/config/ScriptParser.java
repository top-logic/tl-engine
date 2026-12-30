/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import java.io.StringReader;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.config.Location;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.expr.config.ScriptSyntaxException.Kind;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.parser.SearchExpressionParserConstants;
import com.top_logic.model.search.expr.parser.Token;
import com.top_logic.model.search.expr.parser.TokenMgrError;

/**
 * Reads the source of a TL-Script.
 *
 * <p>
 * A source is always read completely: content after the end of the script is an error. Every error
 * is reported as {@link ScriptSyntaxException}, with its place in the source.
 * </p>
 *
 * @see SearchExpressionParser
 */
public final class ScriptParser {

	/** The place the message of a {@link TokenMgrError} names, which has no other access to it. */
	private static final Pattern LEXICAL_ERROR_PLACE = Pattern.compile("line (\\d+), column (\\d+)");

	private ScriptParser() {
		// Static utility.
	}

	/**
	 * Reads an expression.
	 *
	 * @param source
	 *        The source of the expression.
	 * @throws ScriptSyntaxException
	 *         If the source is no expression.
	 */
	public static Expr parseExpression(String source) throws ScriptSyntaxException {
		return parse(source, SearchExpressionParserConstants.DEFAULT, SearchExpressionParser::expr);
	}

	/**
	 * Reads HTML with embedded expressions.
	 *
	 * @param source
	 *        The HTML source, without enclosing <code>{{{</code> and <code>}}}</code>.
	 * @param parameter
	 *        The name of the variable the embedded expressions may use.
	 * @return A function that expects the value of the variable and creates the HTML.
	 * @throws ScriptSyntaxException
	 *         If the HTML or an embedded expression cannot be read.
	 */
	public static Expr parseHtmlFunction(String source, String parameter) throws ScriptSyntaxException {
		return parseHtmlFunction(source, parameter, parser -> {
			// Default settings.
		});
	}

	/**
	 * Variant of {@link #parseHtmlFunction(String, String)} with a parser that has special settings.
	 *
	 * @param configuration
	 *        Configures the parser before it reads the source.
	 */
	public static Expr parseHtmlFunction(String source, String parameter,
			Consumer<? super SearchExpressionParser> configuration) throws ScriptSyntaxException {
		return parse(source, SearchExpressionParserConstants.HTML, parser -> {
			configuration.accept(parser);
			return parser.getFactory().lambda(parameter, parser.html());
		});
	}

	/**
	 * Reads plain text with embedded expressions.
	 *
	 * @param source
	 *        The text.
	 * @param parameter
	 *        The name of the variable the embedded expressions may use.
	 * @return A function that expects the value of the variable and creates the text.
	 * @throws ScriptSyntaxException
	 *         If an embedded expression cannot be read.
	 */
	public static Expr parseTextFunction(String source, String parameter) throws ScriptSyntaxException {
		return parse(source, SearchExpressionParserConstants.TEXT,
			parser -> parser.getFactory().lambda(parameter, parser.textWithEmbeddedExpressions()));
	}

	/**
	 * The rule of the grammar a source is read with.
	 */
	private interface Rule {
		Expr parse(SearchExpressionParser parser) throws ParseException;
	}

	private static Expr parse(String source, int lexicalState, Rule rule) throws ScriptSyntaxException {
		SearchExpressionParser parser = new SearchExpressionParser(new StringReader(source));
		parser.token_source.SwitchTo(lexicalState);
		try {
			Expr result = rule.parse(parser);
			checkFullyRead(parser);
			return result;
		} catch (ParseException ex) {
			throw error(ex.currentToken.next, syntaxError(ex), ex);
		} catch (TokenMgrError ex) {
			throw lexicalError(ex);
		} catch (I18NRuntimeException ex) {
			throw contentError(ex);
		}
	}

	private static void checkFullyRead(SearchExpressionParser parser) throws ScriptSyntaxException {
		Token token = parser.token;
		if (token.kind != SearchExpressionParserConstants.EOF) {
			token = parser.getNextToken();
		}
		if (token.kind != SearchExpressionParserConstants.EOF) {
			throw error(token, I18NConstants.ERROR_TAILING_GARBAGE, null);
		}
	}

	private static ScriptSyntaxException error(Token token, ResKey detail, Throwable cause) {
		return new ScriptSyntaxException(Kind.SYNTAX, token.beginLine, token.beginColumn, detail, cause);
	}

	private static ScriptSyntaxException lexicalError(TokenMgrError ex) {
		int line = Location.NO_LINE;
		int column = Location.NO_COLUMN;
		Matcher place = LEXICAL_ERROR_PLACE.matcher(ex.getMessage());
		if (place.find()) {
			line = Integer.parseInt(place.group(1));
			column = Integer.parseInt(place.group(2));
		}
		return new ScriptSyntaxException(Kind.LEXICAL, line, column, syntaxError(ex), ex);
	}

	/**
	 * The error of an HTML literal that is not well-formed, whose message names its
	 * place, see {@link Location#withLocation(ResKey)}.
	 */
	private static ScriptSyntaxException contentError(I18NRuntimeException ex) {
		ResKey key = ex.getErrorKey();
		int line = Location.NO_LINE;
		int column = Location.NO_COLUMN;
		ResKey detail = key;
		if (key.plain() == com.top_logic.basic.xml.log.I18NConstants.AT_LOCATION__LINE_COL_DETAIL) {
			Object[] arguments = key.arguments();
			line = ((Number) arguments[0]).intValue();
			column = ((Number) arguments[1]).intValue();
			detail = Location.detail(key);
		}
		return new ScriptSyntaxException(Kind.SYNTAX, line, column, detail, ex);
	}

	private static ResKey syntaxError(Throwable ex) {
		return I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS.fill(ExceptionUtil.reasonKey(ex));
	}

}
