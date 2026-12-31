/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.expr.config.ScriptScope.Level;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.parser.SearchExpressionParserConstants;
import com.top_logic.model.search.expr.parser.Token;

/**
 * Finds the mistake behind a syntax error of a TL-Script: a variable without <code>$</code>, or a
 * bracket that is not closed or was never opened.
 *
 * <p>
 * The parser reports the token it cannot go on with, which often is not the mistake itself. The
 * mistake is derived from the tokens the parser has read up to that one. They distinguish the
 * brackets of the script from those in strings, comments and text content.
 * </p>
 *
 * <p>
 * A wrong hint is worse than none. A hint that tells how to correct the script is only given, if
 * the parser gets further with the corrected script.
 * </p>
 *
 * @see ScriptParser
 */
final class ScriptSyntaxHints {

	private static final String DIVIDE = "/";

	private static final String COMMENT_START = "/*";

	/** The text after a parameter marked as optional. */
	private static final Pattern OPTIONAL_PARAMETER = Pattern.compile("\\?\\s*->");

	/**
	 * How far the parser gets with a source.
	 *
	 * @param complete
	 *        Whether the source is read without an error.
	 * @param last
	 *        The last token that was accepted.
	 */
	record Attempt(boolean complete, Token last) {

		/** Whether a token at or after the given place was accepted. */
		boolean reaches(int line, int column) {
			return last.beginLine > line || last.beginLine == line && last.beginColumn >= column;
		}
	}

	private final String _source;

	private final Token _error;

	private final Function<String, Attempt> _parser;

	/** The brackets and variables at {@link #_error}. */
	private final ScriptScope _scope;

	private ScriptSyntaxHints(String source, Token start, Token error, Collection<String> variables,
			Function<String, Attempt> parser) {
		_source = source;
		_error = error;
		_parser = parser;
		_scope = new ScriptScope(variables);
		for (Token token = start.next; token != error; token = token.next) {
			_scope.read(token);
		}
	}

	/**
	 * Finds the mistake behind a syntax error.
	 *
	 * @param source
	 *        The source of the script.
	 * @param start
	 *        The token before the first one of the script.
	 * @param error
	 *        The token the parser cannot go on with, reachable from the start token.
	 * @param variables
	 *        The names of the variables that are defined outside the script.
	 * @param parser
	 *        Tries to read a corrected source.
	 * @return The hint, <code>null</code> if the mistake is not certain.
	 */
	static ResKey find(String source, Token start, Token error, Collection<String> variables,
			Function<String, Attempt> parser) {
		ScriptSyntaxHints hints = new ScriptSyntaxHints(source, start, error, variables, parser);
		ResKey result = hints.commentHint();
		if (result == null) {
			result = hints.variableHint();
		}
		if (result == null) {
			result = hints.bracketHint();
		}
		return result != null ? result : hints.functionHint();
	}

	/**
	 * The hint for a comment that is not closed.
	 *
	 * <p>
	 * Its start is read as the two operators <code>/</code> and <code>*</code>. The second one is the
	 * error, or already the first one if no operator may stand there.
	 * </p>
	 */
	private ResKey commentHint() {
		Token last = _scope.last();
		Token start = last != null && ScriptScope.is(last, DIVIDE) ? last : _error;
		if (!ScriptScope.is(start, DIVIDE) || !_source.startsWith(COMMENT_START, offset(start))) {
			return null;
		}
		return I18NConstants.HINT_COMMENT_NOT_CLOSED__LINE_COLUMN.fill(start.beginLine, start.beginColumn);
	}

	/**
	 * The hint for a variable without <code>$</code>.
	 */
	private ResKey variableHint() {
		Token last = _scope.last();
		if (last == null || last.kind != SearchExpressionParserConstants.NAME || !_scope.defines(last.image)) {
			return null;
		}
		Level level = _scope.innermost();
		if (ScriptScope.is(_error, ScriptScope.COLON) && level.isBrace() && !level.isConditionOpen()) {
			// May as well be meant as key of a dictionary, which is a string.
			return null;
		}

		String variable = "$" + last.image;
		int offset = offset(last);
		Attempt attempt =
			_parser.apply(_source.substring(0, offset) + "$" + _source.substring(offset));
		if (!attempt.complete()) {
			if (_error.kind == SearchExpressionParserConstants.EOF) {
				return null;
			}
			// An operator only counts with something after it, since "a++" is no use of a variable.
			int shift = _error.beginLine == last.beginLine ? 1 : 0;
			int min = ScriptScope.isClosing(_error) ? 0 : 1;
			if (!attempt.reaches(_error.beginLine, _error.beginColumn + shift + min)) {
				return null;
			}
		}
		return I18NConstants.HINT_VARIABLE__NAME_LINE_COLUMN_VARIABLE.fill(last.image, last.beginLine,
			last.beginColumn, variable);
	}

	/**
	 * The hint for a bracket that is not closed, or that was never opened.
	 */
	private ResKey bracketHint() {
		if (_error.kind == SearchExpressionParserConstants.EOF) {
			return unclosed(brackets(_scope.levels()), null);
		}
		if (ScriptScope.isClosing(_error)) {
			List<Level> unclosed = _scope.openInside(_error.image);
			if (unclosed == null) {
				return ScriptScope.is(_error, ScriptScope.SCRIPT_END) ? null : unopened();
			}
			if (!unclosed.isEmpty() && !isComplete(closed(unclosed)) && isComplete(withoutError())) {
				return unopened();
			}
			return unclosed(unclosed, _error);
		}
		if (ScriptScope.is(_error, ScriptScope.SEMICOLON)) {
			List<Level> unclosed = _scope.openInside(ScriptScope.BRACE_END);
			if (unclosed != null && !unclosed.isEmpty() && isComplete(closed(unclosed))) {
				return unclosed(unclosed, _error);
			}
		}
		return null;
	}

	/**
	 * The hint for an argument <code>name? -&gt; ...</code> of a function that does not exist.
	 *
	 * <p>
	 * No expression has this form, it could only be meant as a syntax of the called function.
	 * </p>
	 */
	private ResKey functionHint() {
		Token last = _scope.last();
		if (last == null || last.kind != SearchExpressionParserConstants.NAME
			|| !OPTIONAL_PARAMETER.matcher(_source).region(offset(_error), _source.length()).lookingAt()
			|| !SearchBuilder.Module.INSTANCE.isActive()) {
			return null;
		}
		Token function = _scope.innermost().function();
		if (function == null || SearchBuilder.getInstance().getFunction(function.image) != null) {
			return null;
		}
		return I18NConstants.HINT_UNKNOWN_FUNCTION__NAME_LINE_COLUMN.fill(function.image, function.beginLine,
			function.beginColumn);
	}

	private static List<Level> brackets(Collection<Level> levels) {
		return levels.stream().filter(level -> level._open != null && !ScriptScope.SCRIPT_END.equals(level._closing)).toList();
	}

	private boolean isComplete(String source) {
		return _parser.apply(source).complete();
	}

	/** The source with the given brackets closed before the error. */
	private String closed(List<Level> unclosed) {
		StringBuilder closing = new StringBuilder();
		unclosed.forEach(level -> closing.append(level._closing));
		int offset = offset(_error);
		return _source.substring(0, offset) + closing + _source.substring(offset);
	}

	private String withoutError() {
		int offset = offset(_error);
		return _source.substring(0, offset) + _source.substring(offset + _error.image.length());
	}

	private ResKey unopened() {
		return I18NConstants.HINT_BRACKET_NOT_OPENED__BRACKET_LINE_COLUMN.fill(_error.image, _error.beginLine,
			_error.beginColumn);
	}

	/**
	 * The hint for brackets that are not closed.
	 *
	 * @param unclosed
	 *        The brackets, innermost first.
	 * @param before
	 *        The token before which they should be closed, <code>null</code> for the end of the
	 *        script.
	 */
	private static ResKey unclosed(List<Level> unclosed, Token before) {
		if (unclosed.isEmpty()) {
			return null;
		}
		int count = unclosed.size();
		Token open = unclosed.get(0)._open;
		if (before == null) {
			return count == 1
				? I18NConstants.HINT_BRACKET_NOT_CLOSED__BRACKET_LINE_COLUMN.fill(open.image, open.beginLine,
					open.beginColumn)
				: I18NConstants.HINT_BRACKETS_NOT_CLOSED__COUNT_BRACKET_LINE_COLUMN.fill(count, open.image,
					open.beginLine, open.beginColumn);
		}
		return count == 1
			? I18NConstants.HINT_BRACKET_NOT_CLOSED_BEFORE__BRACKET_LINE_COLUMN_NEXT.fill(open.image, open.beginLine,
				open.beginColumn, before.image)
			: I18NConstants.HINT_BRACKETS_NOT_CLOSED_BEFORE__COUNT_BRACKET_LINE_COLUMN_NEXT.fill(count, open.image,
				open.beginLine, open.beginColumn, before.image);
	}

	/**
	 * The index of the first character of the given token in the source.
	 *
	 * <p>
	 * A line ends with a line feed, a carriage return, or both, and a tabulator is one column wide,
	 * as the {@link SearchExpressionParser} counts them.
	 * </p>
	 */
	private int offset(Token token) {
		int result = 0;
		int line = 1;
		while (line < token.beginLine) {
			char ch = _source.charAt(result++);
			boolean windows = ch == '\r' && result < _source.length() && _source.charAt(result) == '\n';
			if (ch == '\n' || ch == '\r' && !windows) {
				line++;
			}
		}
		return result + token.beginColumn - 1;
	}

}
