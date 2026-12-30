/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.readonly;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.ScriptParser;
import com.top_logic.model.search.expr.config.ScriptSyntaxException;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.ModelReferences;
import com.top_logic.model.search.expr.query.QueryExecutor;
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
	public static final class InvalidScript extends IllegalArgumentException implements I18NFailure {

		private final Problem _problem;

		private final int _line;

		private final int _column;

		private final ResKey _errorKey;

		InvalidScript(Problem problem, ResKey errorKey, int line, int column) {
			super(english(errorKey));
			_errorKey = errorKey;
			_problem = problem;
			_line = line;
			_column = column;
		}

		/**
		 * The message for a user; {@link #getMessage()} is the same in English.
		 */
		@Override
		public ResKey getErrorKey() {
			return _errorKey;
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
		try {
			Expr expr = ScriptParser.parseExpression(script);
			ModelReferences.checkModelElements(expr);
			return expr;
		} catch (ScriptSyntaxException ex) {
			throw invalidScript(ex);
		} catch (I18NRuntimeException ex) {
			throw new InvalidScript(Problem.VALIDATION, ex.getErrorKey(), 0, 0);
		} catch (RuntimeException ex) {
			throw new InvalidScript(Problem.VALIDATION, ResKey.text("Validation failed: " + ex.getMessage()), 0, 0);
		}
	}

	/**
	 * The error of a script that does not parse. Its message names the place, because many callers
	 * report the message only.
	 */
	private static InvalidScript invalidScript(ScriptSyntaxException ex) {
		Problem problem = switch (ex.getKind()) {
			case SYNTAX -> Problem.SYNTAX;
			case LEXICAL -> Problem.LEXICAL;
		};
		return new InvalidScript(problem, ex.getErrorKey(), Math.max(0, ex.getLine()), Math.max(0, ex.getColumn()));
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
			throw new IllegalArgumentException(english(ex.getErrorKey()), ex);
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
			throw new IllegalArgumentException(english(ex.getErrorKey()), ex);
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
	 *         Whatever the expression throws; {@link #messageOf(Throwable)} says it.
	 */
	public static Object evaluate(QueryExecutor executor, Object... args) {
		Args scriptArgs = args.length == 0 ? Args.none() : Args.some(args);
		return PersistencyLayer.getKnowledgeBase().withoutModifications(() -> executor.executeWith(
			executor.context(),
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
	 * The sentence a failure is reported to a language model with: the
	 * {@link ExceptionUtil#reasonKey(Throwable) reason} of the failure in English, whatever the
	 * language of the user is, because it becomes part of an English text.
	 *
	 * <p>
	 * A user gets the {@link ExceptionUtil#reasonKey(Throwable) reason} itself.
	 * </p>
	 */
	public static String messageOf(Throwable failure) {
		return english(ExceptionUtil.reasonKey(failure));
	}

	/** The message in English, or in another language if there is no English one. */
	private static String english(ResKey message) {
		if (ResourcesModule.Module.INSTANCE.isActive()) {
			return ResourcesModule.getInstance().getLogBundle().getString(message);
		}
		return ResKeyUtil.getTranslation(message, ResourcesModule.getLogLocale());
	}

}
