/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.readonly;

import java.io.StringReader;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.parser.SearchExpressionParserConstants;
import com.top_logic.model.search.expr.parser.Token;
import com.top_logic.model.search.expr.parser.TokenMgrError;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.ui.ModelReferenceChecker;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Checks, compiles and evaluates a TL-Script written at run time by a user or an agent, which must
 * not change anything.
 *
 * <p>
 * The script is read with the model access rights of the acting user. An expression that creates,
 * sets, deletes or has any other side effect, anywhere in it ({@link SideEffects}), is refused
 * before it runs, and what it would still modify in the knowledge base is discarded.
 * </p>
 */
public final class ReadOnlyScripts {

	private ReadOnlyScripts() {
		// Static utility.
	}

	/**
	 * What is wrong with how a script is written.
	 */
	public enum Problem {
		/** It does not parse. */
		SYNTAX,

		/** It contains a character or token the language does not have. */
		LEXICAL,

		/** It names something the model does not have, or its types do not fit. */
		VALIDATION;
	}

	/**
	 * Thrown for a script that is not written correctly.
	 */
	public static final class InvalidScript extends IllegalArgumentException {

		private final Problem _problem;

		private final int _line;

		private final int _column;

		InvalidScript(Problem problem, String message, int line, int column) {
			super(message);
			_problem = problem;
			_line = line;
			_column = column;
		}

		/**
		 * What kind of problem it is.
		 */
		public Problem getProblem() {
			return _problem;
		}

		/**
		 * The line the problem is found in, starting at 1; 0 when the problem has no place.
		 */
		public int getLine() {
			return _line;
		}

		/**
		 * The column the problem is found in, starting at 1; 0 when the problem has no place.
		 */
		public int getColumn() {
			return _column;
		}
	}

	/**
	 * Thrown for a script that would change something.
	 */
	public static final class ChangingScript extends IllegalArgumentException {

		private final String _function;

		ChangingScript(String function) {
			super("The script changes data: '" + function + "' creates, sets, deletes or has another side effect.");
			_function = function;
		}

		/**
		 * The name of the first function in the script that has an effect; for a configured TL-Script
		 * function its name.
		 */
		public String getFunction() {
			return _function;
		}
	}

	/**
	 * Parses a script and checks the model elements it names and the types of its parts.
	 *
	 * @throws InvalidScript
	 *         When the script is not written correctly.
	 */
	public static Expr parse(String script) {
		SearchExpressionParser parser = new SearchExpressionParser(new StringReader(script));
		try {
			Expr expr = parser.expr();
			Token currentToken = parser.token;
			if (currentToken.kind != SearchExpressionParserConstants.EOF) {
				currentToken = parser.getNextToken();
			}
			if (currentToken.kind != SearchExpressionParserConstants.EOF) {
				throw new InvalidScript(Problem.SYNTAX, "Unexpected content after expression",
					currentToken.beginLine, currentToken.beginColumn);
			}
			ModelReferenceChecker.checkModelElements(expr);
			return expr;
		} catch (ParseException ex) {
			Token errorToken = ex.currentToken.next;
			throw new InvalidScript(Problem.SYNTAX, ex.getMessage(), errorToken.beginLine, errorToken.beginColumn);
		} catch (TokenMgrError ex) {
			throw new InvalidScript(Problem.LEXICAL, ex.getMessage(), 0, 0);
		} catch (I18NRuntimeException ex) {
			throw new InvalidScript(Problem.VALIDATION, Resources.getInstance().getString(ex.getErrorKey()), 0, 0);
		} catch (InvalidScript ex) {
			throw ex;
		} catch (RuntimeException ex) {
			throw new InvalidScript(Problem.VALIDATION, "Validation failed: " + ex.getMessage(), 0, 0);
		}
	}

	/**
	 * The expression of a script, after the checks of {@link #parse(String)}.
	 *
	 * @throws IllegalArgumentException
	 *         When the script is not written correctly; the message says why.
	 */
	public static SearchExpression expression(String script) {
		Expr expr = parse(script);
		try {
			return SearchBuilder.toSearchExpression(ModelService.getApplicationModel(), expr);
		} catch (I18NRuntimeException ex) {
			throw new IllegalArgumentException(Resources.getInstance().getString(ex.getErrorKey()), ex);
		}
	}

	/**
	 * Compiles an expression.
	 *
	 * @throws IllegalArgumentException
	 *         When it does not compile; the message says why.
	 */
	public static QueryExecutor compile(SearchExpression expression) {
		try {
			return QueryExecutor.compile(PersistencyLayer.getKnowledgeBase(), ModelService.getApplicationModel(),
				expression);
		} catch (I18NRuntimeException ex) {
			throw new IllegalArgumentException(Resources.getInstance().getString(ex.getErrorKey()), ex);
		}
	}

	/**
	 * Compiles a script that must not change anything.
	 *
	 * @throws ChangingScript
	 *         For a script with a side effect; it names the first function with an effect.
	 * @throws IllegalArgumentException
	 *         When the script is not written correctly or does not compile.
	 */
	public static QueryExecutor compileReadOnly(String script) {
		SearchExpression expression = expression(script);
		String effect = SideEffects.firstEffect(expression);
		if (effect != null) {
			throw new ChangingScript(effect);
		}
		return compile(expression);
	}

	/**
	 * Runs a compiled expression on the given arguments, discarding every modification it makes.
	 *
	 * @param executor
	 *        The compiled expression; a function receives the arguments, anything else ignores them.
	 * @param args
	 *        The arguments.
	 * @return The result.
	 * @throws RuntimeException
	 *         Whatever the expression throws; {@link #messageOf(RuntimeException)} says it.
	 */
	public static Object evaluate(QueryExecutor executor, Object... args) {
		Args scriptArgs = args.length == 0 ? Args.none() : Args.some(args);
		return PersistencyLayer.getKnowledgeBase().withoutModifications(() -> executor.executeWith(
			executor.context(true, null, null),
			scriptArgs));
	}

	/**
	 * Compiles a script that must not change anything and evaluates it.
	 *
	 * @throws ChangingScript
	 *         See {@link #compileReadOnly(String)}.
	 * @throws RuntimeException
	 *         When the script is not written correctly, or whatever it throws while it runs.
	 */
	public static Object evaluateReadOnly(String script) {
		return evaluate(compileReadOnly(script));
	}

	/**
	 * The sentence a failed evaluation is reported with: the {@link ExceptionUtil#reason(Throwable)
	 * reason} of the failure.
	 */
	public static String messageOf(RuntimeException failure) {
		return ExceptionUtil.reason(failure);
	}

}
