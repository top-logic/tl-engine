/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.script.ImplementationHandler;
import com.top_logic.basic.config.script.MethodProperty;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.script.ScriptArgumentConverter;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.config.script.WithImplementedType;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.basic.reflect.JavaTypeUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.ScriptImplementationLabels;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.ConversionSite;
import com.top_logic.model.search.expr.config.operations.ScriptConversions;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.expr.query.ScriptSecurity;
import com.top_logic.model.search.script.ImplicitVariables.Environment;
import com.top_logic.model.search.script.ImplicitVariables.Variables;

/**
 * Implementation of a Java interface by TL-Script expressions, one per method.
 *
 * <p>
 * The configuration of a script implementation of an interface <code>F</code> has the descriptor
 * of the {@link ScriptImplementationType} of <code>F</code>: one property per method of
 * <code>F</code>, an {@link Expr expression} or, for a method without parameters returning a plain
 * value, a value. The instance created from such a configuration is a dynamic proxy implementing
 * <code>F</code> and {@link ConfiguredInstance}. A call to a method of <code>F</code> executes the
 * expression of the method with the call arguments (the elements of a variable argument array are
 * passed as separate arguments). The script result is converted to the return type of the method,
 * resolved in the context of the {@link Config#getImplementedType() implemented type}, see
 * {@link #resultConverter(Type, Method)}. A method implemented by a value returns the configured
 * value. A default method of <code>F</code> without expression or value executes its Java
 * implementation.
 * </p>
 *
 * <p>
 * A method with a {@link ScriptEnvironment} parameter is implemented by a script that is no
 * function: it uses the values of the environment and the other arguments of the call as variables
 * it does not declare, see {@link ImplicitVariables}.
 * </p>
 *
 * <p>
 * The arguments are passed to the script unfiltered, they are values the calling application code
 * provides. Like for any {@link QueryExecutor}, the scripts are evaluated with the access rights of
 * the current user and the script result is filtered for objects the current user must not
 * discover, unless the configuration switches this off for all scripts of the implementation, see
 * {@link WithScriptSecurity#isWithoutSecurity()}. The result of a method whose result is an
 * {@link MethodProperty#isIntermediateResult() intermediate value} of a computation is not filtered,
 * while the access checks within its script stay active.
 * </p>
 *
 * <p>
 * This class is the option that a configuration editor offers for implementing a property in
 * TL-Script, see {@link com.top_logic.layout.form.values.ScriptImplOptionMapping}. Its label is a
 * resource of the module's resource bundle <code>modelSearchMessages</code>, since the class is
 * instantiated through a factory method, not a configuration constructor.
 * </p>
 *
 * @see TLScriptImplementationProvider
 * @see ScriptImplementationType
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class ScriptImplementation {

	/**
	 * Base configuration of a {@link ScriptImplementation}.
	 *
	 * <p>
	 * A script configuration has the descriptor of a {@link ScriptImplementationType}, which
	 * extends this interface with the method properties of the implemented interface.
	 * </p>
	 *
	 * <p>
	 * A script configuration knows the configuration {@link ConfigPart#container() containing} it,
	 * which names the variables of a script evaluated in a {@link ScriptEnvironment}.
	 * </p>
	 *
	 * @param <T>
	 *        The implemented interface.
	 */
	public interface Config<T>
			extends PolymorphicConfiguration<T>, WithImplementedType, WithScriptSecurity, ConfigPart {

		@Override
		@ClassDefault(ScriptImplementation.class)
		Class<? extends T> getImplementationClass();

	}

	private ScriptImplementation() {
		// Factory only.
	}

	/**
	 * Creates the implementation of the {@link Config#getImplementedType() implemented
	 * interface}.
	 *
	 * @param context
	 *        The context of the instantiation.
	 * @param config
	 *        The configuration of the script, a configuration of a {@link ScriptImplementationType}.
	 * @return A dynamic proxy implementing the configured interface.
	 */
	@CalledByReflection
	public static Object newInstance(InstantiationContext context, Config<?> config) {
		ScriptImplementationType type = ScriptImplementationType.forDescriptor(config.descriptor());
		if (type == null) {
			throw new IllegalArgumentException("Not the configuration of a script implementation: " + config);
		}
		Type implementedType = config.getImplementedType();
		if (implementedType == null) {
			implementedType = type.getImplementedType();
		}
		boolean withoutSecurity = config.isWithoutSecurity();
		Map<List<Object>, MethodImplementation> implementations = new LinkedHashMap<>();
		for (MethodProperty method : type.getMethods()) {
			PropertyDescriptor property = type.getProperty(method);
			if (type.isValue(method)) {
				if (!config.valueSet(property)) {
					continue;
				}
				Object value = config.value(property);
				String specification = specification(property, value);
				if (convertsValue(method)) {
					value = convertResult(resultConverter(implementedType, method), value);
				}
				implementations.put(method.getSignature(),
					new MethodImplementation(method, specification, null, null, null, value));
				continue;
			}
			Expr expression = (Expr) config.value(property);
			if (expression == null) {
				continue;
			}
			try {
				checkArity(implementedType, method, expression);
			} catch (ConfigurationException ex) {
				context.error(ex.getMessage(), ex);
				continue;
			}
			boolean unchecked = isWithoutSecurity(implementedType, method, withoutSecurity);
			boolean intermediate = method.isIntermediateResult();
			Environment environment = ImplicitVariables.environment(method);
			EnvironmentValues environmentValues;
			QueryExecutor query;
			if (environment == null) {
				environmentValues = null;
				query = compile(expression, unchecked);
			} else {
				Variables variables = environment.variables(context, config);
				environmentValues = new EnvironmentValues(environment, variables.environmentNames());
				query = compile(variables, property, expression, unchecked);
			}
			implementations.put(method.getSignature(),
				new MethodImplementation(method, ExprFormat.INSTANCE.getSpecification(expression),
					scriptCall(query, intermediate), environmentValues,
					resultConverter(implementedType, method, query, intermediate), null));
		}
		return new Handler(config, type.getImplementedInterface(), implementations).newProxy();
	}

	/**
	 * The call of the given script of a script implementation.
	 *
	 * <p>
	 * The result of a script is filtered for the objects the current user may discover, see
	 * {@link QueryExecutor#executeWith(EvalContext, Args)}, unless it is an intermediate result of a
	 * computation whose final result the caller secures, see
	 * {@link QueryExecutor#executeIntermediate(Object...)}. The access checks within the script
	 * apply in both cases. A script without access checks is neither checked nor filtered.
	 * </p>
	 *
	 * @param query
	 *        The compiled script.
	 * @param intermediate
	 *        Whether the result of the script is not filtered, see
	 *        {@link MethodProperty#isIntermediateResult()}.
	 */
	private static ScriptCall scriptCall(QueryExecutor query, boolean intermediate) {
		return intermediate ? query::executeIntermediate : query::execute;
	}

	/**
	 * Whether the configured value of the given method is converted to the return value of the
	 * method.
	 *
	 * <p>
	 * A value of a property with the type the method returns needs no conversion. A value whose
	 * format the method declares itself, or a value of a method with an annotated
	 * {@link ScriptConversion}, is converted like a script result, see
	 * {@link #resultConverter(Type, MethodProperty)}.
	 * </p>
	 */
	private static boolean convertsValue(MethodProperty method) {
		return method.getAnnotation(Format.class) != null || method.getAnnotation(ScriptConversion.class) != null;
	}

	/**
	 * Whether the script of the given method is evaluated without access checks.
	 *
	 * <p>
	 * This is the single place deciding the security of a script of a script implementation,
	 * whatever executes it. A script is evaluated without access checks, if
	 * </p>
	 *
	 * <ul>
	 * <li>the configuration of the implementation says so for all its scripts, see
	 * {@link WithScriptSecurity#isWithoutSecurity()}, or</li>
	 * <li>the method requires it ({@link MethodProperty#isWithoutSecurity()}), or</li>
	 * <li>the method returns a function implementing an interface whose method requires it (see
	 * {@link #functionType(Type, MethodProperty)}): the returned function is part of the script and
	 * is evaluated like the script that produced it.</li>
	 * </ul>
	 *
	 * @param implementedType
	 *        The implemented interface, possibly parameterized.
	 * @param method
	 *        The method implemented by the script.
	 * @param configured
	 *        The option {@link WithScriptSecurity#isWithoutSecurity()} of the configuration.
	 */
	public static boolean isWithoutSecurity(Type implementedType, MethodProperty method, boolean configured) {
		if (configured || method.isWithoutSecurity()) {
			return true;
		}
		ScriptImplementationType functionType = functionType(implementedType, method);
		return functionType != null && isWithoutSecurity(functionType.getImplementedType(),
			functionType.getFunctionalMethod(), false);
	}

	/**
	 * The functional interface that a function returned by a script of the given method
	 * implements.
	 *
	 * <p>
	 * If the return type of a method, resolved in the context of the implemented type, is an
	 * interface with exactly one abstract method that can be implemented by a script, a script of
	 * the method may return a function instead of an implementation of that interface. The
	 * function is then called like a script configured for the interface, see
	 * {@link #resultConverter(Type, MethodProperty, QueryExecutor)}. This does not hold for a method
	 * with an annotated {@link ScriptConversion}, which converts every script result itself.
	 * </p>
	 *
	 * @param implementedType
	 *        The implemented interface, possibly parameterized.
	 * @param method
	 *        The method implemented by a script.
	 * @return The type of the functional interface the method returns, or <code>null</code>, if
	 *         the method does not return such an interface.
	 */
	public static ScriptImplementationType functionType(Type implementedType, MethodProperty method) {
		if (method.getAnnotation(ScriptConversion.class) != null) {
			return null;
		}
		Type resultType = method.getMethod().getGenericReturnType();
		if (implementedType != null) {
			resultType = JavaTypeUtil.resolve(implementedType, resultType);
		}
		Class<?> resultClass;
		try {
			resultType = JavaTypeUtil.eraseTypeVariables(resultType);
			resultClass = JavaTypeUtil.getRawClass(resultType);
		} catch (RuntimeException ex) {
			// No class type, e.g. a wildcard.
			return null;
		}
		if (resultClass == null || !resultClass.isInterface()
			|| !ScriptImplementations.isScriptImplementable(resultClass)) {
			return null;
		}
		ScriptImplementationType result;
		try {
			result = ScriptImplementationType.of(resultType);
		} catch (ConfigurationException ex) {
			return null;
		}
		MethodProperty functionalMethod = result.getFunctionalMethod();
		if (functionalMethod == null || result.isValue(functionalMethod)) {
			return null;
		}
		return result;
	}

	/**
	 * Checks that the given script takes no more parameters than the given method passes
	 * arguments.
	 *
	 * <p>
	 * A script with fewer parameters ignores the surplus arguments. A script with more parameters
	 * would evaluate to a function instead of a result, which is only meaningful, if the method
	 * returns a {@link #functionType(Type, MethodProperty) functional interface} that the function
	 * implements. A method passing the values of a variable arity parameter is not checked, since
	 * the number of its arguments depends on the call.
	 * </p>
	 *
	 * @param implementedType
	 *        The implemented interface, possibly parameterized.
	 * @param method
	 *        The method implemented by the script.
	 * @param expression
	 *        The script.
	 * @throws ConfigurationException
	 *         If the script is a function with more parameters than the method passes arguments.
	 */
	public static void checkArity(Type implementedType, MethodProperty method, Expr expression)
			throws ConfigurationException {
		List<Integer> scriptParameters = method.getScriptParameters();
		if (parameterCount(expression) <= scriptParameters.size() || functionType(implementedType, method) != null) {
			return;
		}
		Method implemented = method.getMethod();
		if (implemented.isVarArgs()
			&& scriptParameters.contains(Integer.valueOf(implemented.getParameterCount() - 1))) {
			// The number of passed arguments depends on the call.
			return;
		}
		String expected = scriptParameters.stream()
			.map(parameter -> ScriptImplementationLabels.argumentName(implemented, parameter.intValue()))
			.collect(Collectors.joining(", ", "(", ")"));
		Class<?> implementedInterface =
			implementedType == null ? implemented.getDeclaringClass() : JavaTypeUtil.getRawClass(implementedType);
		String script = ExprFormat.INSTANCE.getSpecification(expression);
		throw new ConfigurationException(
			I18NConstants.ERROR_TOO_MANY_SCRIPT_PARAMETERS__TYPE_PROPERTY_METHOD_EXPECTED_SCRIPT.fill(
				implementedInterface.getName(), method.getPropertyName(), implemented.getName(), expected, script),
			method.getPropertyName(), script);
	}

	/**
	 * Checks the script of a function with a fixed number of arguments like
	 * {@link #checkArity(Type, MethodProperty, Expr)} and reports a violation to the given context.
	 *
	 * @param context
	 *        The context to report the error to.
	 * @param implementedType
	 *        The implemented function type, possibly parameterized. May be <code>null</code>.
	 * @param method
	 *        The single abstract method of the function, which the script implements.
	 * @param expression
	 *        The script. May be <code>null</code>.
	 */
	public static void checkArity(InstantiationContext context, Type implementedType, Method method,
			Expr expression) {
		if (expression == null) {
			return;
		}
		try {
			ScriptImplementationType type = ScriptImplementationType.of(method.getDeclaringClass());
			checkArity(implementedType, type.getFunctionalMethod(), expression);
		} catch (ConfigurationException ex) {
			context.error(ex.getMessage(), ex);
		}
	}

	/**
	 * The number of parameters of the function the given script consists of, <code>0</code> for a
	 * script that is no function.
	 */
	static int parameterCount(Expr expression) {
		int result = 0;
		Expr inner = expression;
		while (true) {
			if (inner instanceof Expr.Wrapped wrapped) {
				inner = wrapped.getExpr();
			} else if (inner instanceof Expr.Define function) {
				result++;
				inner = function.getExpr();
			} else {
				return result;
			}
		}
	}

	/**
	 * Compiles a script of a script implementation.
	 *
	 * @param expression
	 *        The script.
	 * @param withoutSecurity
	 *        Whether the script is evaluated without access checks, see
	 *        {@link WithScriptSecurity#isWithoutSecurity()}.
	 * @return The executor of the script.
	 */
	public static QueryExecutor compile(Expr expression, boolean withoutSecurity) {
		QueryExecutor result = QueryExecutor.compile(expression);
		if (withoutSecurity) {
			result.disableSecurity();
		}
		return result;
	}

	/**
	 * Compiles a script of a method with a {@link ScriptEnvironment}, which sees the given variables
	 * without declaring them.
	 *
	 * @param variables
	 *        The variables of the script.
	 * @param methodProperty
	 *        The property of the script implementation holding the script.
	 * @param expression
	 *        The script.
	 * @param withoutSecurity
	 *        Whether the script is evaluated without access checks.
	 * @return The executor taking the values of the variables in their order.
	 * @throws ConfigurationError
	 *         If the script declares a parameter or uses an undefined variable, see
	 *         {@link ImplicitVariables#checkScript(Expr, List)}. The error names the property and
	 *         the location of the configuration holding the script.
	 */
	private static QueryExecutor compile(Variables variables, PropertyDescriptor methodProperty, Expr expression,
			boolean withoutSecurity) {
		QueryExecutor result;
		try {
			result = ImplicitVariables.compile(expression, variables.all(), variables.hint());
		} catch (ConfigurationError ex) {
			String property = variables.property() == null ? methodProperty.getPropertyName()
				: variables.property().getPropertyName();
			ResKey problem = ImplicitVariables.scriptError(variables.holder(), property, ex.getErrorKey());
			if (variables.holder() != null) {
				// A script given in text form has no location of its own.
				problem = I18NConstants.ERROR_INVALID_SCRIPT_AT__PROBLEM_LOCATION.fill(problem,
					variables.holder().location().toString());
			}
			throw new ConfigurationError(problem, ex);
		}
		if (withoutSecurity) {
			result.disableSecurity();
		}
		return result;
	}

	/**
	 * The text form of the value of the given property.
	 */
	private static String specification(PropertyDescriptor property, Object value) {
		@SuppressWarnings("unchecked")
		ConfigurationValueProvider<Object> format = (ConfigurationValueProvider<Object>) property.getValueProvider();
		if (format == null || property.isInstanceValued()) {
			// The format of a configured instance serializes its configuration, not the instance.
			return String.valueOf(value);
		}
		return format.getSpecification(value);
	}

	/**
	 * The conversion of the script result to the return type of a method implemented by a
	 * script.
	 *
	 * @param implementedType
	 *        The implemented interface, possibly parameterized. May be <code>null</code>, then the
	 *        return type of the method is resolved to the bounds of its type variables.
	 * @param method
	 *        The method of the implemented interface (or one of its super interfaces) whose result
	 *        is converted. A {@link ScriptConversion} annotation of the method takes precedence over the conversion for its return type.
	 * @return The converter of the script result, or <code>null</code>, if the result needs no
	 *         conversion or the method returns nothing.
	 *
	 * @see ScriptConversions#fromScript(Type, java.lang.reflect.AnnotatedElement, ConversionSite)
	 */
	public static ValueConverter resultConverter(Type implementedType, Method method) {
		return resultConverter(implementedType, method, method);
	}

	/**
	 * The conversion of the script result (or the configured value) to the return type of the given
	 * method of a script implementation.
	 *
	 * @param implementedType
	 *        The implemented interface, possibly parameterized.
	 * @param method
	 *        The implemented method. A {@link ScriptConversion} annotation of one of its
	 *        {@link MethodProperty#getDeclarations() declarations} takes precedence over the
	 *        conversion for its return type.
	 * @return The converter, or <code>null</code>, if the result needs no conversion or the method
	 *         returns nothing.
	 *
	 * @see #resultConverter(Type, Method)
	 */
	public static ValueConverter resultConverter(Type implementedType, MethodProperty method) {
		Method annotated = method.getMethod();
		for (Method declaration : method.getDeclarations()) {
			if (declaration.isAnnotationPresent(ScriptConversion.class)) {
				annotated = declaration;
				break;
			}
		}
		return resultConverter(implementedType, method.getMethod(), annotated);
	}

	/**
	 * The conversion of the result of the given script to the return type of the method it
	 * implements.
	 *
	 * <p>
	 * If the method returns a {@link #functionType(Type, MethodProperty) functional interface} and
	 * the script result is a function, the function becomes an implementation of that interface:
	 * a call to the method of the interface calls the function with the arguments of the call,
	 * exactly like a script configured for the interface (arguments in Java order without hidden
	 * parameters, argument and result conversions). The function keeps the values of the variables
	 * of the script that produced it, and is evaluated with the access checks of that script. Every
	 * other script result is converted as described in {@link #resultConverter(Type, MethodProperty)}.
	 * </p>
	 *
	 * @param implementedType
	 *        The implemented interface, possibly parameterized.
	 * @param method
	 *        The implemented method.
	 * @param script
	 *        The compiled script implementing the method.
	 * @return The converter, or <code>null</code>, if the result needs no conversion or the method
	 *         returns nothing.
	 */
	public static ValueConverter resultConverter(Type implementedType, MethodProperty method, QueryExecutor script) {
		return resultConverter(implementedType, method, script, method.isIntermediateResult());
	}

	/**
	 * The conversion of the result of the given script like
	 * {@link #resultConverter(Type, MethodProperty, QueryExecutor)}.
	 *
	 * @param intermediate
	 *        Whether the result of the script is an intermediate result that is not filtered for the
	 *        objects the current user may discover. This also holds for the result of a function
	 *        the script returns.
	 */
	private static ValueConverter resultConverter(Type implementedType, MethodProperty method, QueryExecutor script,
			boolean intermediate) {
		ValueConverter converter = resultConverter(implementedType, method);
		ScriptImplementationType functionType = functionType(implementedType, method);
		if (functionType == null) {
			return converter;
		}
		return result -> {
			if (result instanceof SearchExpression function) {
				return functionImplementation(functionType, script, function, intermediate);
			}
			return convertResult(converter, result);
		};
	}

	/**
	 * Creates the implementation of the given functional interface by a function a script
	 * returned.
	 *
	 * <p>
	 * A function in TL-Script has at least one parameter. If the implemented method has none, the
	 * function gets <code>null</code> as its single argument.
	 * </p>
	 *
	 * @param type
	 *        The implemented functional interface.
	 * @param script
	 *        The script that produced the function.
	 * @param function
	 *        The function value, which keeps the variable bindings of its creation.
	 * @param intermediate
	 *        Whether the result of the script that produced the function is an intermediate result.
	 *        The result of the function is then not filtered either, as it is for a function
	 *        implementing a method whose result is {@link MethodProperty#isIntermediateResult()
	 *        intermediate} itself.
	 */
	private static Object functionImplementation(ScriptImplementationType type, QueryExecutor script,
			SearchExpression function, boolean intermediate) {
		MethodProperty method = type.getFunctionalMethod();
		Type implementedType = type.getImplementedType();
		boolean securityEnabled = script.isSecurityEnabled();
		boolean unfiltered = intermediate || method.isIntermediateResult();
		boolean filtered = securityEnabled && !unfiltered;
		ScriptCall call = arguments -> {
			EvalContext context = script.context();
			Args args = arguments.length == 0 ? Args.some((Object) null) : Args.some(arguments);
			Object result = ScriptSecurity.evaluate(securityEnabled, () -> function.evalWith(context, args));
			return filtered ? SearchExpression.filterSecurity(result, context.getSecurityReport()) : result;
		};
		MethodImplementation implementation = new MethodImplementation(method, function.toString(), call, null,
			resultConverter(implementedType, method, script, unfiltered), null);
		return new Handler(null, type.getImplementedInterface(),
			Collections.singletonMap(method.getSignature(), implementation)).newProxy();
	}

	private static ValueConverter resultConverter(Type implementedType, Method method, AnnotatedElement annotated) {
		Class<?> returnType = method.getReturnType();
		if (returnType == void.class) {
			return null;
		}
		Type resultType = method.getGenericReturnType();
		Class<?> implementedInterface = method.getDeclaringClass();
		if (implementedType != null) {
			resultType = JavaTypeUtil.resolve(implementedType, resultType);
			implementedInterface = JavaTypeUtil.getRawClass(implementedType);
		}
		return ScriptConversions.fromScript(resultType, annotated,
			new ConversionSite.MethodResult(implementedInterface, method));
	}

	/**
	 * Converts a script result with a converter of {@link #resultConverter(Type, Method)}.
	 *
	 * @param converter
	 *        The converter, may be <code>null</code>.
	 * @param result
	 *        The script result.
	 * @return The converted value.
	 */
	public static Object convertResult(ValueConverter converter, Object result) {
		return converter == null ? result : converter.fromScript(result);
	}

	/**
	 * Converts the arguments of a Java call to the arguments passed to the script.
	 *
	 * <p>
	 * The script receives the arguments of the given parameters in their Java order. The values of
	 * a variable arity parameter are passed as separate arguments.
	 * </p>
	 *
	 * @param method
	 *        The called method.
	 * @param property
	 *        The implemented method, which determines the parameters whose arguments are passed to
	 *        the script ({@link MethodProperty#getScriptParameters()}) and the conversion of each
	 *        argument ({@link MethodProperty#getArgumentConverter(int)}, followed by
	 *        {@link ScriptConversions#toScript(Object, boolean)}).
	 * @param environment
	 *        The environment of the script, <code>null</code> for a script that is a function of
	 *        its arguments. The values of the environment are passed first, in place of the
	 *        argument holding the environment.
	 * @param args
	 *        The arguments of the call, <code>null</code> for no arguments.
	 * @return The script arguments.
	 */
	static Object[] scriptArguments(Method method, MethodProperty property, EnvironmentValues environment,
			Object[] args) {
		if (args == null) {
			return new Object[0];
		}
		int last = args.length - 1;
		List<Object> result = new ArrayList<>(args.length);
		if (environment != null) {
			environment.addValues(result, args);
		}
		for (Integer parameter : property.getScriptParameters()) {
			int index = parameter.intValue();
			if (environment != null && environment.isEnvironment(index)) {
				continue;
			}
			Object argument = args[index];
			ScriptArgumentConverter converter = property.getArgumentConverter(index);
			if (index == last && method.isVarArgs() && argument instanceof Object[] varArgs) {
				for (Object varArg : varArgs) {
					result.add(toScript(converter, varArg));
				}
			} else {
				result.add(toScript(converter, argument));
			}
		}
		return result.toArray();
	}

	private static Object toScript(ScriptArgumentConverter converter, Object argument) {
		Object value = converter == null ? argument : converter.toScript(argument);
		return ScriptConversions.toScript(value, false);
	}

	/**
	 * The call of a script with the arguments of a Java call.
	 */
	@FunctionalInterface
	private interface ScriptCall {

		/**
		 * Evaluates the script with the given script arguments.
		 */
		Object call(Object[] arguments);

	}

	/**
	 * The values of the {@link ScriptEnvironment} of a script.
	 *
	 * @param environment
	 *        The environment parameter of the implemented method.
	 * @param names
	 *        The names of the values the script was compiled with, in their order.
	 */
	private record EnvironmentValues(Environment environment, List<String> names) {

		/**
		 * Whether the parameter with the given index holds the environment.
		 */
		boolean isEnvironment(int parameter) {
			return environment.parameter() == parameter;
		}

		/**
		 * Adds the current values of the environment passed with the given call arguments.
		 */
		void addValues(List<Object> result, Object[] args) {
			Object value = args[environment.parameter()];
			for (String name : names) {
				result.add(ScriptConversions.toScript(
					value == null ? null : environment.binding().value(value, name), false));
			}
		}

	}

	/**
	 * The script or value implementing a method.
	 *
	 * @param method
	 *        The implemented method.
	 * @param specification
	 *        The text form of the script or value.
	 * @param script
	 *        The call of the script, <code>null</code> for a method implemented by a value.
	 * @param environment
	 *        The environment whose values the script sees as variables, <code>null</code> for a
	 *        script that is a function of its arguments.
	 * @param resultConverter
	 *        The conversion of the script result.
	 * @param value
	 *        The value returned by a method implemented by a value.
	 */
	private record MethodImplementation(MethodProperty method, String specification, ScriptCall script,
			EnvironmentValues environment, ValueConverter resultConverter, Object value)
			implements ImplementationHandler.MethodImplementation {

		@Override
		public Object invoke(Method called, Object[] args) {
			if (script == null) {
				return value;
			}
			Object result = script.call(scriptArguments(called, method, environment, args));
			if (called.getReturnType() == void.class) {
				return null;
			}
			return convertResult(resultConverter, result);
		}

	}

	/**
	 * {@link ImplementationHandler} of a script implementation.
	 */
	private static final class Handler extends ImplementationHandler {

		private final Map<List<Object>, ScriptImplementation.MethodImplementation> _bySignature;

		Handler(Config<?> config, Class<?> implementedInterface,
				Map<List<Object>, ScriptImplementation.MethodImplementation> bySignature) {
			super(config, implementedInterface);
			_bySignature = bySignature;
		}

		@Override
		protected ImplementationHandler.MethodImplementation lookup(Method method) {
			return _bySignature.get(JavaTypeUtil.getResolvedSignature(getImplementedInterface(), method));
		}

		@Override
		public String toString() {
			StringBuilder result = new StringBuilder();
			result.append("TL-Script ");
			result.append(getImplementedInterface().getName());
			result.append("(");
			boolean first = true;
			for (ScriptImplementation.MethodImplementation implementation : _bySignature.values()) {
				if (!first) {
					result.append(", ");
				}
				first = false;
				if (_bySignature.size() > 1) {
					result.append(implementation.method().getPropertyName());
					result.append(": ");
				}
				result.append(implementation.specification());
			}
			result.append(")");
			return result.toString();
		}
	}

}
