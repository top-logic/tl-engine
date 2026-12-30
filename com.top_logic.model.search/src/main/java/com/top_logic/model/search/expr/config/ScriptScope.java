/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.parser.SearchExpressionParserConstants;
import com.top_logic.model.search.expr.parser.SearchExpressionParserTokenManager;
import com.top_logic.model.search.expr.parser.SimpleCharStream;
import com.top_logic.model.search.expr.parser.Token;
import com.top_logic.model.search.expr.parser.TokenMgrError;

/**
 * The open brackets and the visible variables at a place in a TL-Script.
 *
 * <p>
 * The scope is derived from the {@link #read(Token) tokens} before that place. It needs no complete
 * script: the tokens may break off anywhere, and may contain an error. These constructs define a
 * variable:
 * </p>
 * <ul>
 * <li>A function <code>name -&gt; body</code>: the parameter is visible in the body, up to the
 * enclosing <code>,</code>, <code>;</code>, closing bracket, or the <code>:</code> of a condition or
 * entry around the function.</li>
 * <li>An assignment <code>name = expression;</code>: the variable is visible in the following
 * statements of the block, but not in its own expression.</li>
 * <li>A coordinate <code>name -&gt; expression</code> or <code>name? -&gt; expression</code> of a
 * tuple: it is visible in the following coordinates, but not in its own expression.</li>
 * </ul>
 */
public final class ScriptScope {

	private static final String ARROW = "->";

	private static final String ASSIGN = "=";

	private static final String QUESTION_MARK = "?";

	/** Token after the condition of a short notation, a key, or the test of a case. */
	static final String COLON = ":";

	private static final String COMMA = ",";

	/** Token between two statements. */
	static final String SEMICOLON = ";";

	private static final String BRACE = "{";

	/** Token at the end of a block. */
	static final String BRACE_END = "}";

	private static final String HTML_START = "{{{";

	/** Token at the end of a script in HTML. */
	static final String SCRIPT_END = "</script>";

	/** The texts a string may end with. */
	private static final List<String> STRING_ENDS = List.of("\"", "'", "\"\"\"");

	/** The texts a comment may end with, each with the last token it consists of in code. */
	private static final Map<String, String> COMMENT_ENDS = Map.of("*/", "/", "-->", ARROW, "--%>", ">");

	/** The text a tag of HTML ends with. */
	private static final String TAG_END = ">";

	/** The open brackets, innermost first; the last level is the script itself. */
	private final Deque<Level> _levels = new ArrayDeque<>();

	/** The last token read, <code>null</code> at the start. */
	private Token _last;

	/**
	 * Creates the {@link ScriptScope} at the start of a script.
	 *
	 * @param variables
	 *        The names of the variables that are defined outside the script.
	 */
	ScriptScope(Collection<String> variables) {
		Level script = new Level(null, null, false);
		script._variables.addAll(variables);
		_levels.push(script);
	}

	/**
	 * The scope at the end of the given beginning of a script.
	 *
	 * <p>
	 * The text is read up to its end, or up to the first character that is no token, for example an
	 * unfinished string.
	 * </p>
	 */
	public static ScriptScope atEndOf(String text) {
		ScriptScope result = new ScriptScope(List.of());
		result.readAll(text);
		return result;
	}

	/**
	 * Whether code follows at the end of the given beginning of a script, not the rest of a comment,
	 * of a string, or of the texts and tags of HTML.
	 *
	 * <p>
	 * A text with an error before its end is taken as code.
	 * </p>
	 */
	public static boolean isCodeAtEndOf(String text) {
		// The end of what may be open is appended: if it is, the end belongs to it. In code, it is a
		// token of its own or an error.
		for (String quote : STRING_ENDS) {
			if (lastTokenOf(text + quote).isPresent()) {
				return false;
			}
		}
		for (Map.Entry<String, String> commentEnd : COMMENT_ENDS.entrySet()) {
			ScriptScope scope = new ScriptScope(List.of());
			if (scope.readAll(text + commentEnd.getKey())
				&& (scope._last == null || !is(scope._last, commentEnd.getValue()))) {
				return false;
			}
		}
		return lastTokenOf(text + TAG_END)
			.filter(token -> token.kind == SearchExpressionParserConstants.TAG_END
				|| token.kind == SearchExpressionParserConstants.END_EMPTY_TAG)
			.isEmpty();
	}

	/**
	 * Whether the given beginning of a script has no error before its end. Its last token may be
	 * unfinished.
	 */
	public static boolean isReadable(String text) {
		// Completes the "$" of a variable.
		return new ScriptScope(List.of()).readAll(text + "x");
	}

	/** The last token of the given text, empty if the text has an error or no token. */
	private static Optional<Token> lastTokenOf(String text) {
		ScriptScope scope = new ScriptScope(List.of());
		return scope.readAll(text) ? Optional.ofNullable(scope._last) : Optional.empty();
	}

	/**
	 * Reads all tokens of the given text.
	 *
	 * @return Whether the text consists of tokens up to its end.
	 */
	private boolean readAll(String text) {
		SearchExpressionParserTokenManager tokens =
			new SearchExpressionParserTokenManager(new SimpleCharStream(new StringReader(text)));
		try {
			Token token = tokens.getNextToken();
			while (token.kind != SearchExpressionParserConstants.EOF) {
				Level closed = read(token);
				if (closed != null && closed.stateAfter() != null) {
					tokens.SwitchTo(closed.stateAfter().intValue());
				}
				token = tokens.getNextToken();
			}
			return true;
		} catch (TokenMgrError ex) {
			// The text breaks off here.
			return false;
		}
	}

	/**
	 * The names of the visible variables without <code>$</code>, each one once, those of the
	 * innermost bracket first.
	 */
	public Collection<String> variables() {
		Set<String> result = new LinkedHashSet<>();
		for (Level level : _levels) {
			result.addAll(level._variables);
			for (Iterator<Parameter> outermostFirst = level._parameters.descendingIterator(); outermostFirst
				.hasNext();) {
				result.add(outermostFirst.next()._name);
			}
		}
		return result;
	}

	/** Whether a variable with the given name is visible. */
	boolean defines(String name) {
		return variables().contains(name);
	}

	/** The open brackets, innermost first; the last level is the script itself. */
	Collection<Level> levels() {
		return _levels;
	}

	/** The innermost open bracket, or the script itself. */
	Level innermost() {
		return _levels.peek();
	}

	/** The last token read, <code>null</code> at the start of the script. */
	Token last() {
		return _last;
	}

	/**
	 * The open brackets inside the innermost one that the given text closes, <code>null</code> if
	 * the text closes none of them.
	 */
	List<Level> openInside(String closing) {
		List<Level> result = new ArrayList<>();
		for (Level level : _levels) {
			if (closing.equals(level._closing)) {
				return result;
			}
			if (level.isBoundary()) {
				return null;
			}
			result.add(level);
		}
		return null;
	}

	/**
	 * Moves behind the given token.
	 *
	 * @return The bracket the token closes, <code>null</code> if it closes none.
	 */
	Level read(Token token) {
		Token previous = _last;
		_last = token;

		String closing = closing(token);
		if (closing != null) {
			_levels.push(new Level(token, closing,
				previous != null && previous.kind == SearchExpressionParserConstants.TUPLE));
			return null;
		}
		if (isClosing(token)) {
			return close(literal(token));
		}
		if (token.kind == SearchExpressionParserConstants.NAME) {
			innermost().name(token.image);
			return null;
		}
		innermost().separator(literal(token), previous);
		return null;
	}

	/** Closes the innermost matching bracket, with the unclosed ones in it. */
	private Level close(String closing) {
		List<Level> unclosed = openInside(closing);
		if (unclosed == null) {
			return null;
		}
		unclosed.forEach(level -> _levels.pop());
		return _levels.pop();
	}

	/**
	 * The text of a token with a fixed text, <code>null</code> for all other tokens.
	 *
	 * <p>
	 * A bracket that is the content of a text has no fixed text and is therefore no bracket.
	 * </p>
	 */
	private static String literal(Token token) {
		String image = SearchExpressionParserConstants.tokenImage[token.kind];
		return image.startsWith("\"") ? token.image : null;
	}

	/** Whether the token has the given fixed text. */
	static boolean is(Token token, String literal) {
		return literal.equals(literal(token));
	}

	/**
	 * The text of the token that closes what the given token opens, <code>null</code> if it opens
	 * nothing.
	 */
	private static String closing(Token token) {
		if (token.kind == SearchExpressionParserConstants.SCRIPT) {
			return SCRIPT_END;
		}
		String literal = literal(token);
		return literal == null ? null : switch (literal) {
			case "(", "#(" -> ")";
			case "[" -> "]";
			case BRACE -> BRACE_END;
			case HTML_START -> "}}}";
			default -> null;
		};
	}

	/** Whether the token is a closing bracket. */
	static boolean isClosing(Token token) {
		String literal = literal(token);
		return literal != null && switch (literal) {
			case ")", "]", BRACE_END, "}}}", SCRIPT_END -> true;
			default -> false;
		};
	}

	/**
	 * The script itself or one of its open brackets, with the variables defined directly in it.
	 */
	static final class Level {

		/** The opening bracket, <code>null</code> for the script itself. */
		final Token _open;

		/** The text of the matching closing bracket, <code>null</code> for the script itself. */
		final String _closing;

		private final boolean _tuple;

		/** The variables visible up to the end of this level. */
		private final Set<String> _variables = new LinkedHashSet<>();

		/** The name a coordinate of a tuple starts with, until its arrow. */
		private String _coordinate;

		/** Whether the next name starts a coordinate. */
		private boolean _coordinateStart;

		/** An assigned variable or coordinate, not visible before its expression ends. */
		private String _pending;

		/** The parameters of the functions whose body is being read, innermost first. */
		private final Deque<Parameter> _parameters = new ArrayDeque<>();

		/** Number of conditions waiting for their <code>:</code>, outside of functions. */
		private int _conditions;

		Level(Token open, String closing, boolean tuple) {
			_open = open;
			_closing = closing;
			_tuple = tuple;
			_coordinateStart = tuple;
		}

		/** Whether this is a block, a dictionary, or an expression in HTML or text. */
		boolean isBrace() {
			return BRACE_END.equals(_closing);
		}

		/** Whether a bracket inside this level cannot close one outside. */
		boolean isBoundary() {
			return _open != null && (is(_open, HTML_START) || SCRIPT_END.equals(_closing));
		}

		/** Whether a condition directly in this level waits for its <code>:</code>. */
		boolean isConditionOpen() {
			return _conditions > 0 || _parameters.stream().anyMatch(parameter -> parameter._conditions > 0);
		}

		/**
		 * The lexical state the text after this level is read in, <code>null</code> if the closing
		 * token itself decides it.
		 *
		 * <p>
		 * The {@link SearchExpressionParser} returns to the HTML around an embedded expression in the
		 * same way.
		 * </p>
		 */
		private Integer stateAfter() {
			return _open == null ? null : switch (_open.kind) {
				case SearchExpressionParserConstants.EMBEDD, SearchExpressionParserConstants.SCRIPT ->
					Integer.valueOf(SearchExpressionParserConstants.HTML);
				case SearchExpressionParserConstants.EMBEDD_ATTR ->
					Integer.valueOf(SearchExpressionParserConstants.ATTR_CONTENT);
				default -> null;
			};
		}

		private void name(String name) {
			if (_coordinateStart) {
				_coordinate = name;
				_coordinateStart = false;
			}
		}

		private void separator(String literal, Token previous) {
			if (literal == null) {
				return;
			}
			boolean afterName = previous != null && previous.kind == SearchExpressionParserConstants.NAME;
			switch (literal) {
				case ARROW:
					if (_coordinate != null) {
						_pending = _coordinate;
						_coordinate = null;
					} else if (afterName) {
						_parameters.push(new Parameter(previous.image));
					}
					break;
				case ASSIGN:
					if (afterName) {
						_pending = previous.image;
					}
					break;
				case QUESTION_MARK:
					if (_coordinate != null) {
						// Marks an optional coordinate.
						break;
					}
					if (_parameters.isEmpty()) {
						_conditions++;
					} else {
						_parameters.peek()._conditions++;
					}
					break;
				case COLON:
					// Ends all functions, except one with a condition this token belongs to.
					while (!_parameters.isEmpty() && _parameters.peek()._conditions == 0) {
						_parameters.pop();
					}
					if (!_parameters.isEmpty()) {
						_parameters.peek()._conditions--;
					} else if (_conditions > 0) {
						_conditions--;
					}
					break;
				case COMMA:
					endExpression();
					if (_tuple) {
						define();
						_coordinate = null;
						_coordinateStart = true;
					}
					break;
				case SEMICOLON:
					endExpression();
					define();
					break;
				default:
					break;
			}
		}

		private void endExpression() {
			_parameters.clear();
			_conditions = 0;
		}

		private void define() {
			if (_pending != null) {
				_variables.add(_pending);
				_pending = null;
			}
		}
	}

	/**
	 * The parameter of a function whose body is being read.
	 */
	private static final class Parameter {

		final String _name;

		/** Number of conditions in the body waiting for their <code>:</code>. */
		int _conditions;

		Parameter(String name) {
			_name = name;
		}
	}

}
