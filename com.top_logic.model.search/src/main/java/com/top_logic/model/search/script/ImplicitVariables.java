/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.script.MethodProperty;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.ScriptImplementationLabels;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.dom.Expr.Define;
import com.top_logic.model.search.expr.config.dom.Expr.Wrapped;
import com.top_logic.model.search.expr.config.dom.FreeVariables;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Scripts that see the values they work on as variables they do not declare.
 *
 * <p>
 * Such a script is evaluated with its values bound to implicitly defined variables, never with
 * positional arguments. A script declaring a parameter (a function <code>x -&gt; ...</code> as its
 * top-level expression) would therefore not compute a value but yield a function, and nothing it
 * describes would happen. Such a script is rejected as a configuration error when it is compiled.
 * </p>
 *
 * <p>
 * So is a script using a variable that is neither one of the variables it sees nor defined by the
 * script itself: the check works on the parsed script, so the error is reported when the script is
 * compiled, also where it is not compiled against the application model.
 * </p>
 *
 * <p>
 * A script implementing a method with a {@link ScriptEnvironment} parameter is such a script, see
 * {@link #variables(ConfigurationItem, PropertyDescriptor)} for its variables.
 * </p>
 */
public final class ImplicitVariables {

	private static final Map<Class<?>, EnvironmentBinding> BINDINGS = new ConcurrentHashMap<>();

	private ImplicitVariables() {
		// Static utilities only.
	}

	/**
	 * Compiles a script with implicitly defined variables.
	 *
	 * @param script
	 *        The script, using the variables without declaring them.
	 * @param variables
	 *        The names of the variables, in the order of their values on evaluation, see
	 *        {@link QueryExecutor#compile(Expr, List)}.
	 * @return The executor taking the values of the variables, in the order of their names.
	 * @throws ConfigurationError
	 *         If the script is not valid, see {@link #checkScript(Expr, List)}.
	 */
	public static QueryExecutor compile(Expr script, List<String> variables) {
		return compile(script, variables, null);
	}

	/**
	 * Compiles a script with implicitly defined variables, see {@link #compile(Expr, List)}.
	 *
	 * @param hint
	 *        What the author does to make a missing value available as variable, see
	 *        {@link EnvironmentBinding#undefinedVariableHint()}. {@code null} for no hint.
	 */
	public static QueryExecutor compile(Expr script, List<String> variables, ResKey hint) {
		checkScript(script, variables, hint);
		return QueryExecutor.compile(script, variables);
	}

	/**
	 * Compiles an optional script, see {@link #compile(Expr, List)}.
	 *
	 * @return The executor, {@code null} for no script.
	 */
	public static QueryExecutor compileOptional(Expr script, List<String> variables) {
		return compileOptional(script, variables, null);
	}

	/**
	 * Compiles an optional script, see {@link #compile(Expr, List, ResKey)}.
	 *
	 * @return The executor, {@code null} for no script.
	 */
	public static QueryExecutor compileOptional(Expr script, List<String> variables, ResKey hint) {
		if (script == null) {
			return null;
		}
		return compile(script, variables, hint);
	}

	/**
	 * Checks that the given script is a valid script with implicitly defined variables: it declares
	 * no parameter and uses no undefined variable.
	 *
	 * @param script
	 *        The script to check.
	 * @param variables
	 *        The variables the script sees.
	 * @throws ConfigurationError
	 *         If the script declares a parameter, see {@link #checkNoParameter(Expr, List)}, or uses
	 *         an undefined variable, see {@link #checkVariables(Expr, Collection)}.
	 */
	public static void checkScript(Expr script, List<String> variables) {
		checkScript(script, variables, null);
	}

	/**
	 * Checks a script with implicitly defined variables, see {@link #checkScript(Expr, List)}.
	 *
	 * @param hint
	 *        What the author does to make a missing value available as variable, see
	 *        {@link EnvironmentBinding#undefinedVariableHint()}. {@code null} for no hint.
	 */
	public static void checkScript(Expr script, List<String> variables, ResKey hint) {
		checkNoParameter(script, variables);
		checkVariables(script, variables, hint);
	}

	/**
	 * Checks that the given script uses no variable except the given ones and those it defines
	 * itself.
	 *
	 * <p>
	 * This check also applies to a script that is a function by contract, which
	 * {@link #checkNoParameter(Expr, List)} would reject.
	 * </p>
	 *
	 * @param script
	 *        The script to check.
	 * @param variables
	 *        The variables the script sees.
	 * @throws ConfigurationError
	 *         If the script uses an undefined variable, see {@link FreeVariables}.
	 */
	public static void checkVariables(Expr script, Collection<String> variables) {
		checkVariables(script, variables, null);
	}

	/**
	 * Checks the variables a script uses, see {@link #checkVariables(Expr, Collection)}.
	 *
	 * @param hint
	 *        What the author does to make a missing value available as variable, see
	 *        {@link EnvironmentBinding#undefinedVariableHint()}. {@code null} for no hint.
	 */
	public static void checkVariables(Expr script, Collection<String> variables, ResKey hint) {
		Set<String> undefined = FreeVariables.undefined(script, variables);
		if (undefined.isEmpty()) {
			return;
		}
		ResKey problem = variables.isEmpty()
			? I18NConstants.ERROR_UNDEFINED_VARIABLES_WITHOUT_VARIABLES__UNDEFINED.fill(dollarNames(undefined))
			: I18NConstants.ERROR_UNDEFINED_VARIABLES__UNDEFINED_VARIABLES.fill(dollarNames(undefined),
				dollarNames(variables));
		throw new ConfigurationError(
			hint == null ? problem : I18NConstants.ERROR_WITH_HINT__PROBLEM_HINT.fill(problem, hint));
	}

	/**
	 * Checks that the given script does not declare a parameter.
	 *
	 * <p>
	 * The script receives its values as variables and is evaluated without positional arguments. A
	 * top-level function would therefore make its result a function instead of a value. This also
	 * holds for a script without any variables.
	 * </p>
	 *
	 * @param script
	 *        The script to check.
	 * @param variables
	 *        The variables the script sees, for the error message.
	 * @throws ConfigurationError
	 *         If the top-level expression of the script is a function.
	 */
	public static void checkNoParameter(Expr script, List<String> variables) {
		Expr top = script;
		while (top instanceof Wrapped wrapped) {
			top = wrapped.getExpr();
		}
		if (top instanceof Define function) {
			if (variables.isEmpty()) {
				throw new ConfigurationError(
					I18NConstants.ERROR_SCRIPT_PARAMETER_WITHOUT_VARIABLES__PARAMETER.fill(function.getName()));
			}
			throw new ConfigurationError(
				I18NConstants.ERROR_SCRIPT_PARAMETER__PARAMETER_VARIABLES.fill(function.getName(),
					dollarNames(variables)));
		}
	}

	private static String dollarNames(Collection<String> variables) {
		StringBuilder result = new StringBuilder();
		for (String name : variables) {
			if (result.length() > 0) {
				result.append(", ");
			}
			result.append('$').append(name);
		}
		return result.toString();
	}

	/**
	 * The given problem of the script in the given property, naming the property and, for a
	 * {@link NamedConfiguration}, the configured object.
	 *
	 * @param holder
	 *        The configuration holding the script, {@code null} for a script that is not part of
	 *        a configuration.
	 * @param property
	 *        The name of the property holding the script.
	 * @param problem
	 *        The problem of the script.
	 */
	public static ResKey scriptError(ConfigurationItem holder, String property, ResKey problem) {
		if (holder instanceof NamedConfiguration named && named.getName() != null) {
			return I18NConstants.ERROR_INVALID_SCRIPT_OF__PROPERTY_NAME_PROBLEM.fill(property, named.getName(),
				problem);
		}
		return I18NConstants.ERROR_INVALID_SCRIPT__PROPERTY_PROBLEM.fill(property, problem);
	}

	/**
	 * The variables the script in the given property of a script implementation sees without
	 * declaring them.
	 *
	 * @param script
	 *        The configuration of a script implementation, see {@link ScriptImplementationType}.
	 * @param property
	 *        A property of the given configuration.
	 * @return The names of the variables, in the order of their values on evaluation. {@code null},
	 *         if the given property holds no script of a method with a {@link ScriptEnvironment}
	 *         parameter: a script that receives its values as arguments.
	 * @throws ConfigurationError
	 *         If the configuration holding the script names its variables inconsistently.
	 */
	public static List<String> variables(ConfigurationItem script, PropertyDescriptor property) {
		ScriptImplementationType type = ScriptImplementationType.forDescriptor(script.descriptor());
		if (type == null) {
			return null;
		}
		for (MethodProperty method : type.getMethods()) {
			if (type.getProperty(method) == property) {
				Environment environment = environment(method);
				return environment == null ? null : environment.variables(script).all();
			}
		}
		return null;
	}

	/**
	 * The environment of scripts implementing the given method.
	 *
	 * @param method
	 *        A method of an implemented interface.
	 * @return The environment declared by a {@link ScriptEnvironment} parameter of the given
	 *         method, {@code null}, if the method has no such parameter.
	 */
	static Environment environment(MethodProperty method) {
		for (Method declaration : method.getDeclarations()) {
			Environment result = environment(declaration);
			if (result != null) {
				return result;
			}
		}
		return environment(method.getMethod());
	}

	/**
	 * The environment of scripts implementing the given method, {@code null}, if the method has no
	 * {@link ScriptEnvironment} parameter.
	 */
	public static Environment environment(Method method) {
		Parameter[] parameters = method.getParameters();
		for (int n = 0; n < parameters.length; n++) {
			ScriptEnvironment annotation = parameters[n].getAnnotation(ScriptEnvironment.class);
			if (annotation != null) {
				return new Environment(method, n, binding(annotation.value()));
			}
		}
		return null;
	}

	private static EnvironmentBinding binding(Class<? extends EnvironmentBinding> type) {
		return BINDINGS.computeIfAbsent(type, key -> {
			try {
				return type.getConstructor().newInstance();
			} catch (ReflectiveOperationException ex) {
				throw new ConfigurationError("Cannot create the environment binding '" + type.getName() + "'.", ex);
			}
		});
	}

	/**
	 * The property of the given configuration that holds the given part.
	 *
	 * @return The property whose value is the given part or contains it, {@code null}, if there is
	 *         no such property.
	 */
	static PropertyDescriptor holdingProperty(ConfigurationItem holder, ConfigurationItem part) {
		for (PropertyDescriptor property : holder.descriptor().getProperties()) {
			if (property.isDerived() || property.hasContainerAnnotation()) {
				continue;
			}
			Object value = holder.value(property);
			if (value == part) {
				return property;
			}
			if (value instanceof Map<?, ?> entries) {
				value = entries.values();
			}
			if (value instanceof Collection<?> entries) {
				for (Object entry : entries) {
					if (entry == part) {
						return property;
					}
				}
			} else if (value instanceof Object[] entries) {
				for (Object entry : entries) {
					if (entry == part) {
						return property;
					}
				}
			}
		}
		return null;
	}

	/**
	 * The {@link ScriptEnvironment} parameter of a method.
	 *
	 * @param method
	 *        The method declaring the parameter.
	 * @param parameter
	 *        The index of the environment among the parameters of the method.
	 * @param binding
	 *        How the environment is named and read.
	 */
	public record Environment(Method method, int parameter, EnvironmentBinding binding) {

		/**
		 * The variables of a script implementing the method.
		 *
		 * @param script
		 *        The configuration of the script implementation. The configuration containing it
		 *        names the values of the environment; a script that is not part of a configuration
		 *        sees an empty environment.
		 * @throws ConfigurationError
		 *         If the configuration holding the script names the variables inconsistently.
		 */
		public Variables variables(ConfigurationItem script) {
			return variables(null, script);
		}

		/**
		 * The variables of a script implementing the method that is being instantiated.
		 *
		 * @param context
		 *        The context instantiating the script, {@code null} outside an instantiation.
		 * @param script
		 *        The configuration of the script implementation.
		 * @throws ConfigurationError
		 *         If the configuration holding the script names the variables inconsistently.
		 *
		 * @see #variables(ConfigurationItem)
		 */
		public Variables variables(InstantiationContext context, ConfigurationItem script) {
			ConfigurationItem holder = script instanceof ConfigPart part ? part.container() : null;
			PropertyDescriptor property = holder == null ? null : holdingProperty(holder, script);

			List<String> declared = new ArrayList<>();
			for (Integer index : MethodProperty.getScriptParameters(method)) {
				if (index.intValue() != parameter) {
					declared.add(ScriptImplementationLabels.argumentName(method, index.intValue()));
				}
			}
			if (property == null) {
				return new Variables(null, null, Collections.emptyList(), declared, binding.undefinedVariableHint());
			}
			List<String> environmentNames = context == null ? binding.environmentNames(holder, property)
				: binding.environmentNames(context, holder, property);
			return new Variables(holder, property, environmentNames,
				binding.parameterNames(holder, property, declared), binding.undefinedVariableHint());
		}

	}

	/**
	 * The variables of a script evaluated in an {@link Environment}.
	 *
	 * @param holder
	 *        The configuration holding the script, {@code null} for a script that is not part of a
	 *        configuration.
	 * @param property
	 *        The property of the holder holding the script, {@code null} without a holder.
	 * @param environmentNames
	 *        The names of the values of the environment.
	 * @param parameterNames
	 *        The names of the variables holding the other arguments of the method.
	 * @param hint
	 *        What the author does to make a missing value available as variable, see
	 *        {@link EnvironmentBinding#undefinedVariableHint()}. {@code null} for no hint.
	 */
	public record Variables(ConfigurationItem holder, PropertyDescriptor property, List<String> environmentNames,
			List<String> parameterNames, ResKey hint) {

		/**
		 * All variables, in the order of their values on evaluation: the values of the environment,
		 * followed by the arguments.
		 */
		public List<String> all() {
			List<String> result = new ArrayList<>(environmentNames.size() + parameterNames.size());
			result.addAll(environmentNames);
			result.addAll(parameterNames);
			return result;
		}

	}

}
