/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.config.operations;

import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.BoundFunction;
import com.top_logic.model.search.expr.CallReference;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.ExprPrinter;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.interpreter.SearchExpressionPart;
import com.top_logic.model.search.expr.trace.ScriptTracer;

/**
 * Base class for classes that have functions to call from TL-Script.
 * 
 * <p>
 * All "public static" in extensions of this class are offered as TL-Script methods.
 * </p>
 * 
 * <p>
 * The name of the methods prefixed by the {@link Class#getSimpleName() name} of the owner class are
 * the names of TL-Script functions. A different prefix than the name of the class can be determined
 * by using the {@link ScriptPrefix} annotation; a different name for suffix can be determined by
 * using the {@link Name} annotation at the method.
 * </p>
 * 
 * <p>
 * Each method parameter becomes a TL-Script parameter of the same name. A different name, e.g. a Java
 * keyword, can be given by using the {@link Name} annotation at the parameter.
 * <ol>
 * <li>To mark a parameter as mandatory, annotate the method parameter as {@link Mandatory
 * mandatory}.</li>
 * <li>It is possible to define a default value for a primitive parameter type using the
 * corresponding default annotation. For example, use {@link StringDefault} for strings and
 * {@link LongDefault} for long values.</li>
 * <li>An enum parameter defaults to its first constant. {@link FormattedDefault} selects another
 * constant by its name (the external name or the Java name of the constant), {@link NullDefault}
 * makes the parameter default to <code>null</code>. An explicitly passed <code>null</code> is
 * passed on as <code>null</code>.</li>
 * <li>When a parameter cannot be natively be converted from TL-Script values (e.g., long to
 * String), it is possible to annotate a {@link ValueConverter} using the annotation
 * {@link ScriptConversion}.</li>
 * </ol>
 * </p>
 *
 * <p>
 * A parameter of type {@link Function}, {@link BiFunction}, or {@link Predicate} receives a function of
 * the script, a parameter of type {@link BoundFunction} one with any number of arguments. The function can
 * only be called until the method returns. Its arguments and its result are converted like those of the
 * method itself. A failure of the function and a {@link ReadDenied denied read access} must not be caught,
 * unless the method defines a meaning for it.
 * A value passed instead of a function is a function that always returns this value, but a
 * <code>null</code> passed to a parameter that is not {@link Mandatory} arrives as <code>null</code>.
 * </p>
 *
 * <p>
 * A function whose last parameter accepts variable arguments (<code>T...</code>) can be called with any
 * number of arguments. Optional parameters before it can only be passed by name.
 * </p>
 *
 * <p>
 * Some parameters are not visible to the script: A <code>boolean</code> parameter annotated with
 * {@link UsesSecurity} receives whether the script is evaluated with the current user's access rights,
 * a parameter of type {@link EvalContext} the context of the evaluation. A call of a function with one
 * of these parameters is never evaluated when the script is compiled.
 * </p>
 *
 * <p>
 * Annotations of the method tell the compiler and the evaluation about the function:
 * </p>
 * <ul>
 * <li>{@link SideEffectFree} and {@link Effect} tell what a call does besides computing its result.</li>
 * <li>{@link RequiresOperation} names the operation the current user must hold to call the function.</li>
 * <li>{@link Unfiltered} hands the result to the script as it is. Without it, objects that the current user
 * must not discover are removed from the result.</li>
 * <li>{@link CallDependent} names a class deciding for each call, whether it is free of side effects and
 * whether it can be evaluated when the script is compiled.</li>
 * <li>{@link ResultType} names the model type of the result, if the Java type does not tell it.</li>
 * </ul>
 *
 * <p>
 * A message reporting a wrong argument names the call or its argument with {@link #CALL} or
 * {@link #argument(int)}.
 * </p>
 *
 * <p>
 * A method with a result of type {@link SearchExpression} is not called when the script is evaluated,
 * but when it is compiled. It receives the expressions of the arguments in parameters of type
 * {@link SearchExpression} and returns the expression to evaluate instead of the call. A parameter of
 * type {@link Expr} receives the source of the call for error messages, a
 * {@link ConfigurationException} reports invalid arguments. If a transformation of the script must
 * re-create the expression from its parts, the method declares the concrete type of the expression as
 * its result; only a single function may do this for a type.
 * </p>
 * 
 * <p>
 * A function reads attributes through {@link TLObject#tValue(TLStructuredTypePart)},
 * {@link TLObject#tValueByName(String)} or a generated getter. In an evaluation by a
 * {@link ScriptTracer}, each such read is recorded as a dependency of the calling script and answered
 * from the values currently edited in the form, without any cooperation of the function.
 * </p>
 * 
 * @impl This class is used in TLDoclet. It must be adapted, when this class is moved.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public abstract class TLScriptFunctions {

	private static final String NO_SOURCE = "<no-source>";

	/**
	 * Stands for the call of the function in an error message, e.g. as context of
	 * {@link SearchExpression#asInt(SearchExpressionPart, Object)}.
	 */
	protected static final CallReference CALL = CallReference.CALL;

	/**
	 * A call of the TL-Script function with the given name, for a function that builds an expression.
	 */
	protected static SearchExpression call(String function, SearchExpression... arguments)
			throws ConfigurationException {
		return SearchBuilder.getInstance().getFunction(function).build(null, arguments);
	}

	/**
	 * The failure of a function that builds an expression.
	 *
	 * @param problem
	 *        The message with the source of the call as its argument.
	 * @param call
	 *        The source of the call, <code>null</code> if there is none.
	 */
	protected static ConfigurationException error(ResKey1 problem, Expr call) {
		return new ConfigurationException(problem.fill(source(call)), null, null);
	}

	/**
	 * The source code of the given call for an error message.
	 */
	protected static String source(Expr call) {
		return call == null ? NO_SOURCE : ExprPrinter.toString(call);
	}

	/**
	 * Stands for the argument with the given index in an error message.
	 */
	protected static CallReference argument(int index) {
		return CallReference.argument(index);
	}

}

