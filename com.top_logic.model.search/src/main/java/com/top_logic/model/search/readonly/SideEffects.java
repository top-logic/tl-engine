/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.readonly;

import java.util.List;

import com.top_logic.model.search.configured.ConfiguredTLScriptFunctions;
import com.top_logic.model.search.configured.QueryExecutorMethod;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.Update;
import com.top_logic.model.search.expr.compile.transform.HasSideEffects;
import com.top_logic.model.search.expr.visit.DefaultDescendingVisitor;

/**
 * What a script does besides computing its value, read from its compiled expression.
 *
 * <p>
 * Who runs a script written at run time is split by this answer: a reader such as
 * {@link ReadOnlyScripts#compileReadOnly(String)} takes a script without an effect, and who rolls
 * back what a script did has to know whether every effect is a write to the knowledge base, which is
 * all a rollback takes back. The effect of a single function is its
 * {@link GenericMethod#getSideEffect()}.
 * </p>
 *
 * <p>
 * <b>Why not the engine's {@link HasSideEffects}.</b> It answers for the outermost call of a
 * function only and does not look into the function's arguments, so {@code toString($x.delete())}
 * or {@code all(`m:T`).foreach(x -> $x.delete()).firstElement()} pass it as free of effects. The
 * compiler it was written for loses an optimization at worst; a read-only caller would run a
 * function with an effect outside the knowledge base - which nothing undoes - without anybody being
 * asked.
 * This class looks at every part of the expression.
 * </p>
 */
public final class SideEffects {

	private SideEffects() {
		// Static utility.
	}

	/**
	 * The name {@link #firstEffect(SearchExpression)} reports for setting an attribute named by a
	 * literal: the TL-Script function {@code set}, which compiles to an {@link Update}.
	 */
	public static final String SET = "set";

	/**
	 * Whether the expression has any effect: a write to the knowledge base, or a function that acts
	 * outside it.
	 */
	public static boolean any(SearchExpression expression) {
		return firstEffect(expression) != null;
	}

	/**
	 * The name of the first function in the expression that has an effect, or <code>null</code> if
	 * it has none.
	 *
	 * <p>
	 * For a call of a configured TL-Script function, it is the name of that function: whether it has
	 * an effect is read from its body and the bodies of the configured functions it calls.
	 * </p>
	 */
	public static String firstEffect(SearchExpression expression) {
		return expression.visit(FirstEffect.INSTANCE, null);
	}

	/**
	 * A function in the expression that acts outside the knowledge base, or <code>null</code> if
	 * every effect it has is a write to the knowledge base.
	 *
	 * <p>
	 * A rolled-back transaction takes back what such a script wrote, and nothing else: a sent mail, a
	 * call to another system - and every function that does not declare to write only to the
	 * knowledge base, see {@link GenericMethod#getSideEffect()}.
	 * </p>
	 *
	 * <p>
	 * A configured TL-Script function acts outside the knowledge base, if a function in its body
	 * does, also through further configured functions.
	 * </p>
	 *
	 * @return The name of the built-in function with the effect. If it is reached through a configured
	 *         function, the text also names the configured function called in the expression.
	 */
	public static String outsideKnowledgeBase(SearchExpression expression) {
		return expression.visit(OutsideKnowledgeBase.INSTANCE, null);
	}

	/**
	 * What calling the given function does.
	 *
	 * <p>
	 * For a call of a configured TL-Script function, the answer is read from the current bodies of
	 * the configured functions, see {@link ConfiguredTLScriptFunctions#getSideEffect(String)}: the
	 * compiled call itself does not know it, see {@link QueryExecutorMethod#getSideEffect()}.
	 * </p>
	 */
	private static SideEffect effectOf(GenericMethod function) {
		if (function instanceof QueryExecutorMethod) {
			ConfiguredTLScriptFunctions<?> functions = configuredFunctions();
			return functions == null ? SideEffect.OUTSIDE : functions.getSideEffect(function.getName());
		}
		return function.getSideEffect();
	}

	private static ConfiguredTLScriptFunctions<?> configuredFunctions() {
		ConfiguredTLScriptFunctions.Module module = ConfiguredTLScriptFunctions.Module.INSTANCE;
		return module.isActive() ? module.getImplementationInstance() : null;
	}

	/**
	 * The text naming the given function with an effect outside the knowledge base.
	 */
	private static String outsideName(GenericMethod function) {
		String name = function.getName();
		if (function instanceof QueryExecutorMethod) {
			ConfiguredTLScriptFunctions<?> functions = configuredFunctions();
			String builtIn = functions == null ? null : functions.getOutsideFunction(name);
			if (builtIn != null) {
				return builtIn + " (through the configured function " + name + ")";
			}
		}
		return name;
	}

	/** The first function in the expression that has an effect. */
	private static final class FirstEffect extends DefaultDescendingVisitor<String, Void> {

		static final FirstEffect INSTANCE = new FirstEffect();

		@Override
		protected String composeUpdate(Update expr, Void arg, String selfResult, String valueResult) {
			return SET;
		}

		@Override
		protected String composeGenericMethod(GenericMethod expr, Void arg, List<String> argumentsResult) {
			if (effectOf(expr) != SideEffect.NONE) {
				return expr.getName();
			}
			return combine(argumentsResult);
		}

		@Override
		protected String combine(String result1, String result2) {
			return result1 != null ? result1 : result2;
		}
	}

	/** The first function in the expression whose effect lies outside the knowledge base. */
	private static final class OutsideKnowledgeBase extends DefaultDescendingVisitor<String, Void> {

		static final OutsideKnowledgeBase INSTANCE = new OutsideKnowledgeBase();

		@Override
		protected String composeGenericMethod(GenericMethod expr, Void arg, List<String> argumentsResult) {
			if (effectOf(expr) == SideEffect.OUTSIDE) {
				return outsideName(expr);
			}
			return combine(argumentsResult);
		}

		@Override
		protected String combine(String result1, String result2) {
			return result1 != null ? result1 : result2;
		}
	}
}
