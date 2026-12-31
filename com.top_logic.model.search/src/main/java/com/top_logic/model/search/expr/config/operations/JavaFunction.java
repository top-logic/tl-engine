/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.BoundFunction;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.dom.Expr;

/**
 * The Java method implementing a TL-Script function: everything the signature and the annotations of
 * the method tell about the function, and the call of the method.
 *
 * @see TLScriptFunctions
 */
final class JavaFunction {

	/**
	 * Computes the value of a single Java parameter for a call.
	 */
	private interface Binding {

		/**
		 * The value to pass to the Java parameter.
		 *
		 * @param arguments
		 *        The values of the script arguments.
		 * @param definitions
		 *        The context of the call, <code>null</code> when evaluated at compile time.
		 * @param usesSecurity
		 *        Whether the call is evaluated with the current user's access rights.
		 */
		Object value(Object[] arguments, EvalContext definitions, boolean usesSecurity);
	}

	/**
	 * Converts the value of a script argument to the type of a Java parameter.
	 */
	private interface Conversion {

		/** Passes the script value as it is. */
		Conversion NONE = (argument, definitions) -> argument;

		/**
		 * The converted value.
		 */
		Object convert(Object argument, EvalContext definitions);
	}

	private final String _name;

	private final Method _method;

	private final List<Parameter> _scriptParameters = new ArrayList<>();

	private final Binding[] _bindings;

	/** Indexes of the script arguments that receive a function. */
	private final List<Integer> _functionArguments = new ArrayList<>();

	private final boolean _sideEffectFree;

	private final SideEffect _sideEffect;

	private final boolean _canEvaluateAtCompileTime;

	private final String _declaredOperation;

	/** Decides about the properties of a single call, <code>null</code> if they do not depend on the call. */
	private final CallProperties _callProperties;

	private final boolean _ignoresSecurity;

	private final JavaResultType _resultType;

	private final boolean _filtersResult;

	/**
	 * Creates a {@link JavaFunction}.
	 *
	 * @param name
	 *        The name of the function in scripts.
	 * @param method
	 *        See {@link #getMethod()}.
	 */
	JavaFunction(String name, Method method) {
		_name = name;
		_method = method;

		boolean buildsExpression = buildsExpression();
		boolean hasSecurityParameter = false;
		boolean hasContextParameter = false;

		Parameter[] parameters = method.getParameters();
		_bindings = new Binding[parameters.length];
		for (int n = 0; n < parameters.length; n++) {
			Parameter p = parameters[n];
			if (p.getAnnotation(UsesSecurity.class) != null) {
				check(!buildsExpression, p, "must not be annotated with @" + UsesSecurity.class.getSimpleName()
					+ ": The method is called when the script is compiled.");
				check(p.getType() == boolean.class, p, "annotated with @" + UsesSecurity.class.getSimpleName()
					+ " must be of type boolean, not '" + p.getType().getName() + "'.");
				check(!hasSecurityParameter, p, "is not the only one annotated with @"
					+ UsesSecurity.class.getSimpleName() + ".");
				hasSecurityParameter = true;
				_bindings[n] = (arguments, definitions, usesSecurity) -> Boolean.valueOf(usesSecurity);
			} else if (p.getType() == EvalContext.class) {
				check(!buildsExpression, p, "must not be of type '" + EvalContext.class.getSimpleName()
					+ "': The method is called when the script is compiled.");
				hasContextParameter = true;
				_bindings[n] = (arguments, definitions, usesSecurity) -> definitions;
			} else if (buildsExpression && p.getType() == Expr.class) {
				// Passed by build().
				_bindings[n] = null;
			} else {
				_bindings[n] = addArgument(p, buildsExpression);
			}
		}

		RequiresOperation requiresOperation = method.getAnnotation(RequiresOperation.class);
		String declaredOperation = requiresOperation != null ? requiresOperation.value()
			: FunctionOperations.declaredOperation(method.getDeclaringClass());

		SideEffectFree sideEffectFree = method.getAnnotation(SideEffectFree.class);
		Effect effect = method.getAnnotation(Effect.class);
		if (buildsExpression) {
			// The built expression decides all this.
			check(declaredOperation == null, RequiresOperation.class);
			check(sideEffectFree == null, SideEffectFree.class);
			check(effect == null, Effect.class);
			declaredOperation = FunctionOperations.declaredOperation(method.getReturnType());
		}
		_declaredOperation = declaredOperation;
		if (declaredOperation != null) {
			// An unknown operation is a configuration error.
			FunctionOperations.resolve(name, declaredOperation);
		}

		_sideEffectFree = sideEffectFree != null;
		// The result of a function receiving the security flag or requiring an operation depends on
		// the current user, there is no context at compile time.
		_canEvaluateAtCompileTime = _sideEffectFree && sideEffectFree.canEvaluateAtCompileTime()
			&& !hasSecurityParameter && !hasContextParameter && declaredOperation == null;
		if (effect == null) {
			_sideEffect = _sideEffectFree ? SideEffect.NONE : SideEffect.OUTSIDE;
		} else if (_sideEffectFree) {
			throw new IllegalArgumentException("Method '" + this + "' annotated with @"
				+ SideEffectFree.class.getSimpleName() + " must not declare an effect with @"
				+ Effect.class.getSimpleName() + ".");
		} else {
			_sideEffect = effect.value();
		}

		CallDependent callDependent = method.getAnnotation(CallDependent.class);
		check(callDependent == null || !buildsExpression, CallDependent.class);
		_callProperties = callDependent == null ? null : newInstance(callDependent.value());

		Unfiltered unfiltered = method.getAnnotation(Unfiltered.class);
		check(unfiltered == null || !buildsExpression, Unfiltered.class);
		_filtersResult = unfiltered == null && JavaResultType.mayContainObjects(method.getReturnType());
		_ignoresSecurity = unfiltered != null && !hasSecurityParameter;

		ResultType resultType = method.getAnnotation(ResultType.class);
		check(resultType == null || !buildsExpression, ResultType.class);
		_resultType = resultType != null ? JavaResultType.declared(resultType)
			: JavaResultType.of(method.getGenericReturnType(), _scriptParameters);
	}

	private static CallProperties newInstance(Class<? extends CallProperties> type) {
		try {
			return ConfigUtil.getInstance(type);
		} catch (ConfigurationException ex) {
			throw new IllegalArgumentException(ex);
		}
	}

	private Binding addArgument(Parameter p, boolean buildsExpression) {
		int index = _scriptParameters.size();
		_scriptParameters.add(p);

		if (!p.isVarArgs()) {
			check(!buildsExpression || p.getType() == SearchExpression.class, p, expressionExpected());
			if (buildsExpression) {
				return null;
			}
			Conversion conversion = conversion(p, p.getParameterizedType(), index);
			return (arguments, definitions, usesSecurity) -> conversion.convert(arguments[index], definitions);
		}

		Class<?> elementClass = p.getType().getComponentType();
		check(!buildsExpression || elementClass == SearchExpression.class, p, expressionExpected());
		if (buildsExpression) {
			return null;
		}
		Conversion conversion = conversion(p, JavaResultType.elementType(p.getParameterizedType()), index);
		if (conversion == Conversion.NONE && elementClass == Object.class) {
			return (arguments, definitions, usesSecurity) -> Arrays.copyOfRange(arguments, index, arguments.length,
				Object[].class);
		}
		return (arguments, definitions, usesSecurity) -> {
			int size = arguments.length - index;
			Object result = Array.newInstance(elementClass, size);
			for (int n = 0; n < size; n++) {
				Array.set(result, n, conversion.convert(arguments[index + n], definitions));
			}
			return result;
		};
	}

	private static String expressionExpected() {
		return "must be of type '" + SearchExpression.class.getSimpleName()
			+ "': The method is called when the script is compiled.";
	}

	private Conversion conversion(Parameter p, Type type, int index) {
		Class<?> rawType = type instanceof ParameterizedType parameterized
			? (Class<?>) parameterized.getRawType() : type instanceof Class<?> classType ? classType : null;
		if (rawType == Function.class) {
			ValueConverter result = resultConverter(p, type, 1);
			return functionConversion(p, index,
				function -> (Function<Object, Object>) arg -> convert(result, function.apply(arg)));
		} else if (rawType == BiFunction.class) {
			ValueConverter result = resultConverter(p, type, 2);
			return functionConversion(p, index,
				function -> (BiFunction<Object, Object, Object>) (arg1, arg2) -> convert(result,
					function.apply(arg1, arg2)));
		} else if (rawType == Predicate.class) {
			return functionConversion(p, index, function -> (Predicate<Object>) function::test);
		} else if (rawType == BoundFunction.class) {
			return functionConversion(p, index, function -> function);
		}

		ValueConverter converter =
			ScriptConversions.fromScript(type, p, new ConversionSite.FunctionArgument(_name, scriptName(p)));
		if (converter == null) {
			return Conversion.NONE;
		}
		return (argument, definitions) -> converter.fromScript(argument);
	}

	private Conversion functionConversion(Parameter p, int index, Function<BoundFunction, Object> adapter) {
		_functionArguments.add(Integer.valueOf(index));
		boolean optional = p.getAnnotation(Mandatory.class) == null;
		return (argument, definitions) -> {
			if (argument == null && optional) {
				return null;
			}
			return adapter.apply(BoundFunction.bind(argument, definitions));
		};
	}

	/**
	 * The converter for the result of a function passed to the given parameter, <code>null</code> if
	 * no conversion is necessary.
	 */
	private ValueConverter resultConverter(Parameter p, Type functionType, int resultIndex) {
		if (!(functionType instanceof ParameterizedType parameterized)) {
			return null;
		}
		return ScriptConversions.fromScript(parameterized.getActualTypeArguments()[resultIndex],
			new ConversionSite.ArgumentResult(_name, scriptName(p)));
	}

	private static Object convert(ValueConverter converter, Object value) {
		return converter == null ? value : converter.fromScript(value);
	}

	private void check(boolean condition, Parameter p, String problem) {
		if (!condition) {
			throw new IllegalArgumentException("Parameter '" + p.getName() + "' of '" + this + "' " + problem);
		}
	}

	private void check(boolean condition, Class<?> annotation) {
		if (!condition) {
			throw new IllegalArgumentException("Method '" + this + "' builds an expression and must not be annotated"
				+ " with @" + annotation.getSimpleName() + ": The built expression decides this.");
		}
	}

	/**
	 * The implementing method.
	 */
	Method getMethod() {
		return _method;
	}

	/**
	 * The name of the given parameter in scripts.
	 */
	static String scriptName(Parameter p) {
		Name name = p.getAnnotation(Name.class);
		return name == null ? p.getName() : name.value();
	}

	/**
	 * The parameters of {@link #getMethod()} a script passes arguments to.
	 */
	List<Parameter> getScriptParameters() {
		return _scriptParameters;
	}

	/**
	 * Whether the {@link #getMethod() method} is called when a script is compiled, receives the
	 * argument expressions, and returns the expression to evaluate.
	 *
	 * @see #build(Expr, SearchExpression[])
	 */
	boolean buildsExpression() {
		return SearchExpression.class.isAssignableFrom(_method.getReturnType());
	}

	/**
	 * The type of the built expression, if the function {@link #buildsExpression() builds} a certain
	 * one, <code>null</code> otherwise.
	 */
	Class<? extends SearchExpression> getExpressionType() {
		Class<?> returnType = _method.getReturnType();
		if (buildsExpression() && !Modifier.isAbstract(returnType.getModifiers())) {
			return returnType.asSubclass(SearchExpression.class);
		}
		return null;
	}

	/**
	 * Whether a call with the given argument expressions is free of side effects.
	 *
	 * @see TLScriptMethod#isSideEffectFree()
	 */
	boolean isSideEffectFree(SearchExpression[] arguments) {
		return _sideEffectFree && (_callProperties == null || _callProperties.isSideEffectFree(arguments));
	}

	/**
	 * The effect of a call with the given argument expressions.
	 *
	 * @see TLScriptMethod#getSideEffect()
	 */
	SideEffect getSideEffect(SearchExpression[] arguments) {
		return _sideEffectFree && !isSideEffectFree(arguments) ? SideEffect.OUTSIDE : _sideEffect;
	}

	/**
	 * Whether neither the result nor the evaluation of a call depends on the rights the script is evaluated
	 * with.
	 *
	 * @see Unfiltered
	 */
	boolean ignoresSecurity() {
		return _ignoresSecurity;
	}

	/**
	 * The properties of a call depending on its arguments, <code>null</code> if there are none.
	 *
	 * @see CallDependent
	 */
	CallProperties getCallProperties() {
		return _callProperties;
	}

	/**
	 * Whether a call with the given argument values can be replaced by its result when the script is
	 * compiled.
	 *
	 * <p>
	 * A function passed as argument is not called without a context.
	 * </p>
	 */
	boolean canEvaluateAtCompileTime(Object[] arguments) {
		boolean allowed = _callProperties != null ? _callProperties.canEvaluateAtCompileTime(arguments)
			: _canEvaluateAtCompileTime;
		if (!allowed) {
			return false;
		}
		if (!_functionArguments.isEmpty()) {
			for (Object argument : arguments) {
				if (argument instanceof SearchExpression) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * The id of the operation the function declares to require, or <code>null</code>.
	 */
	String getDeclaredOperation() {
		return _declaredOperation;
	}

	/**
	 * Whether objects the current user must not discover are removed from the result of a call that
	 * uses security.
	 */
	boolean filtersResult() {
		return _filtersResult;
	}

	/**
	 * See {@link TLScriptMethod#getType(List)}.
	 */
	TLType getType(List<TLType> argumentTypes) {
		return _resultType.getType(argumentTypes);
	}

	/**
	 * Calls the function with the given argument values.
	 */
	Object call(Object[] arguments, EvalContext definitions, boolean usesSecurity) {
		Object[] parameters = new Object[_bindings.length];
		for (int n = 0; n < parameters.length; n++) {
			parameters[n] = _bindings[n].value(arguments, definitions, usesSecurity);
		}
		Object result;
		try {
			result = invoke(parameters);
		} catch (ConfigurationException ex) {
			throw new RuntimeException(ex);
		}
		return ScriptConversions.toScript(SearchExpression.normalizeValue(result), usesSecurity && _filtersResult);
	}

	/**
	 * Builds the expression for a call with the given argument expressions.
	 *
	 * @param source
	 *        The source of the call for error reporting, may be <code>null</code>.
	 * @throws ConfigurationException
	 *         If the arguments are invalid.
	 *
	 * @see #buildsExpression()
	 */
	SearchExpression build(Expr source, SearchExpression[] arguments) throws ConfigurationException {
		Parameter[] declared = _method.getParameters();
		Object[] parameters = new Object[declared.length];
		int index = 0;
		for (int n = 0; n < parameters.length; n++) {
			if (declared[n].getType() == Expr.class) {
				parameters[n] = source;
			} else if (declared[n].isVarArgs()) {
				SearchExpression[] rest = new SearchExpression[arguments.length - index];
				System.arraycopy(arguments, index, rest, 0, rest.length);
				parameters[n] = rest;
			} else {
				parameters[n] = arguments[index++];
			}
		}
		return (SearchExpression) invoke(parameters);
	}

	private Object invoke(Object[] parameters) throws ConfigurationException {
		try {
			return _method.invoke(null, parameters);
		} catch (InvocationTargetException ex) {
			// The function itself failed: report its failure, not the reflective call.
			Throwable cause = ex.getCause();
			if (cause instanceof RuntimeException runtimeException) {
				throw runtimeException;
			}
			if (cause instanceof Error error) {
				throw error;
			}
			if (cause instanceof ConfigurationException configurationException) {
				throw configurationException;
			}
			throw new RuntimeException(cause);
		} catch (IllegalAccessException | IllegalArgumentException ex) {
			throw new RuntimeException(ex);
		}
	}

	@Override
	public String toString() {
		return TLScriptMethod.Builder.signature(_method);
	}

}
