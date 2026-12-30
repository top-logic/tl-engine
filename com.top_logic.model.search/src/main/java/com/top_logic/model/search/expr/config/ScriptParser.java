/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import java.io.StringReader;
import java.util.List;
import java.util.function.Consumer;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.config.Location;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.expr.config.ScriptSyntaxException.Kind;
import com.top_logic.model.search.expr.config.ScriptSyntaxHints.Attempt;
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
 * is reported as {@link ScriptSyntaxException}, with its place in the source. For a variable without
 * <code>$</code> and for brackets that do not match, the message starts with a hint that names the
 * mistake.
 * </p>
 *
 * @see SearchExpressionParser
 */
public final class ScriptParser {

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
		return parse(source, SearchExpressionParserConstants.DEFAULT, List.of(), SearchExpressionParser::expr);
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
		return parse(source, SearchExpressionParserConstants.HTML, List.of(parameter), parser -> {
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
		return parse(source, SearchExpressionParserConstants.TEXT, List.of(parameter),
			parser -> parser.getFactory().lambda(parameter, parser.textWithEmbeddedExpressions()));
	}

	/**
	 * The rule of the grammar a source is read with.
	 */
	private interface Rule {
		Expr parse(SearchExpressionParser parser) throws ParseException;
	}

	private static Expr parse(String source, int lexicalState, List<String> variables, Rule rule)
			throws ScriptSyntaxException {
		SearchExpressionParser parser = parser(source, lexicalState);
		Token start = parser.token;
		Token unexpected;
		ResKey detail;
		ParseException cause;
		try {
			Expr result = rule.parse(parser);
			unexpected = contentAfterTheEnd(parser);
			if (unexpected == null) {
				return result;
			}
			detail = I18NConstants.ERROR_TAILING_GARBAGE;
			cause = null;
		} catch (ParseException ex) {
			unexpected = ex.currentToken.next;
			detail = syntaxError(ex);
			cause = ex;
		} catch (TokenMgrError ex) {
			throw new ScriptSyntaxException(Kind.LEXICAL, ex.getLine(), ex.getColumn(), syntaxError(ex), ex);
		} catch (I18NRuntimeException ex) {
			throw contentError(ex);
		}
		ResKey hint = ScriptSyntaxHints.find(source, start, unexpected, variables,
			corrected -> attempt(parser(corrected, lexicalState), rule));
		if (hint != null) {
			detail = com.top_logic.basic.I18NConstants.JOIN__A_B.fill(hint, detail);
		}
		throw new ScriptSyntaxException(Kind.SYNTAX, unexpected.beginLine, unexpected.beginColumn, detail, cause);
	}

	private static SearchExpressionParser parser(String source, int lexicalState) {
		SearchExpressionParser result = new SearchExpressionParser(new StringReader(source));
		result.token_source.SwitchTo(lexicalState);
		return result;
	}

	/**
	 * The first token after what the parser has read, <code>null</code> at the end of the source.
	 */
	private static Token contentAfterTheEnd(SearchExpressionParser parser) {
		Token next = parser.getToken(1);
		return next.kind == SearchExpressionParserConstants.EOF ? null : next;
	}

	/**
	 * Tries to read a source and tells how far the parser gets, whatever is wrong with the source.
	 */
	private static Attempt attempt(SearchExpressionParser parser, Rule rule) {
		boolean complete;
		try {
			rule.parse(parser);
			complete = contentAfterTheEnd(parser) == null;
		} catch (ParseException | TokenMgrError | RuntimeException ex) {
			complete = false;
		}
		return new Attempt(complete, parser.token);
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
