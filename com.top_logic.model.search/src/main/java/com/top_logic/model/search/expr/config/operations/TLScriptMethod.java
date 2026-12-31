/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.lang.annotation.Annotation;
import java.lang.reflect.Executable;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ByteDefault;
import com.top_logic.basic.config.annotation.defaults.CharDefault;
import com.top_logic.basic.config.annotation.defaults.DoubleDefault;
import com.top_logic.basic.config.annotation.defaults.FloatDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.config.annotation.defaults.ShortDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.BoundFunction;
import com.top_logic.model.search.expr.CallReference;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.DefaultScriptDocumentation.DocumentationParameter;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.tool.boundsec.BoundCommandGroup;

import com.top_logic.util.error.TopLogicException;

/**
 * Reflection-based {@link GenericMethod TL-Script method} calling a static Java utility.
 * 
 * <p>
 * A parameter of the Java method annotated with {@link UsesSecurity} is not a script argument, but
 * receives the {@link #usesSecurity() security flag} of this expression, a parameter of type
 * {@link EvalContext} the context of the call.
 * </p>
 *
 * <p>
 * A Java method annotated with {@link RequiresOperation}, or declared in a class annotated with it,
 * may be called from a {@link #usesSecurity() secured} evaluation only by a user holding the named
 * operation on the security root, see
 * {@link FunctionOperations#check(boolean, String, BoundCommandGroup)}.
 * </p>
 */
public class TLScriptMethod extends GenericMethodWithSecurity {

	private final JavaFunction _function;

	/**
	 * Creates a {@link TLScriptMethod}.
	 */
	TLScriptMethod(String name, JavaFunction function, SearchExpression[] arguments, boolean usesSecurity) {
		super(name, arguments, usesSecurity);
		_function = function;
	}

	/**
	 * The called Java method.
	 */
	JavaFunction getFunction() {
		return _function;
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new TLScriptMethod(getName(), _function, arguments, usesSecurity());
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return _function.getType(argumentTypes);
	}

	@Override
	public boolean isSideEffectFree() {
		return _function.isSideEffectFree(getArguments());
	}

	@Override
	public SideEffect getSideEffect() {
		return _function.getSideEffect(getArguments());
	}

	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return _function.canEvaluateAtCompileTime(arguments) && super.canEvaluateAtCompileTime(arguments);
	}

	@Override
	public String getDeclaredOperation() {
		return _function.getDeclaredOperation();
	}

	@Override
	public Object getId() {
		return _function.getMethod();
	}

	@Override
	protected boolean dependsOnSecurity() {
		return !_function.ignoresSecurity() || getRequiredOperation() != null;
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		if (_function.getCallProperties() != null) {
			checkOperation();
			CallProperties.Computed result = compute(definitions);
			if (result != null) {
				return result.value();
			}
		}
		return super.internalEval(definitions, args);
	}

	private CallProperties.Computed compute(EvalContext definitions) {
		try {
			return _function.getCallProperties().compute(getArguments(), definitions);
		} catch (TopLogicException ex) {
			throw CallReference.resolve(ex, this);
		}
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		try {
			return _function.call(arguments, definitions, usesSecurity());
		} catch (TopLogicException ex) {
			throw CallReference.resolve(ex, this);
		}
	}

	/**
	 * Builder for {@link TLScriptMethod}.
	 */
	public static final class Builder extends AbstractSimpleMethodBuilder<SearchExpression> {

		/** Separator between class name and method name. */
		public static final char METHOD_SEPARATOR = '#';

		/** Start of the optional parameter type list following the method name. */
		public static final char PARAMETERS_START = '(';

		/** End of the optional parameter type list following the method name. */
		public static final char PARAMETERS_END = ')';

		/** Separator between the parameter types in the parameter type list. */
		public static final char PARAMETER_SEPARATOR = ',';

		/** Description of the type of a value that is not restricted. */
		private static final String ANY_TYPE = Object.class.getSimpleName();

		/** Suffix of the type of a parameter receiving any number of arguments. */
		private static final String VAR_ARGS = "...";

		/**
		 * Primitive types by their {@link Class#getName()}, which {@link Class#forName(String)} does
		 * not resolve.
		 */
		private static final Map<String, Class<?>> PRIMITIVE_TYPES = Map.of(
			boolean.class.getName(), boolean.class,
			byte.class.getName(), byte.class,
			char.class.getName(), char.class,
			short.class.getName(), short.class,
			int.class.getName(), int.class,
			long.class.getName(), long.class,
			float.class.getName(), float.class,
			double.class.getName(), double.class);

		private final Method _method;

		private final JavaFunction _function;

		private final ArgumentDescriptor _descriptor;

		private final List<DocumentationParameter> _documentationParams = new ArrayList<>();

		/**
		 * Configuration options for {@link TLScriptMethod.Builder}.
		 */
		@TagName("java")
		public interface Config extends AbstractSimpleMethodBuilder.Config<Builder> {
			/**
			 * The public static Java method to call.
			 *
			 * <p>
			 * The method is given either in the form <code>fully.qualified.ClassName#methodName</code>
			 * or with its parameter types in the form
			 * <code>fully.qualified.ClassName#methodName(p1,p2,...)</code>. The class name and each
			 * parameter type <code>pi</code> are given by the binary name of the type, e.g.
			 * <code>java.lang.String</code>, <code>int</code>, or <code>[Ljava.lang.String;</code> for
			 * an array. An empty parameter list <code>()</code> denotes a method without parameters.
			 * </p>
			 *
			 * <p>
			 * Only public, static, non-synthetic methods are considered. Without parameter types, the
			 * class must declare exactly one such method with the given name.
			 * </p>
			 *
			 * @implNote The binary name of a type is its {@link Class#getName()}.
			 */
			@Mandatory
			String getMethod();
			
			/**
			 * Setter for {@link #getMethod()}.
			 */
			void setMethod(String value);
		}

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config config) {
			super(context, config);

			String method = config.getMethod();

			try {
				_method = resolveMethod(method);

				_function = new JavaFunction(getName(), _method);

				ArgumentDescriptorBuilder descriptor = ArgumentDescriptor.builder();
				for (Parameter p : _function.getScriptParameters()) {
					String parameterName = JavaFunction.scriptName(p);
					DocumentationParameter docuParam = new DocumentationParameter(parameterName);
					docuParam.setDescription(parameterDescription(p));
					docuParam.setType(p.isVarArgs()
						? typeString(JavaResultType.elementType(p.getParameterizedType())) + VAR_ARGS
						: typeString(p.getParameterizedType()));
					if (p.isVarArgs()) {
						descriptor.varArgs();
						docuParam.setOptional(null);
					} else if (p.getAnnotation(Mandatory.class) != null) {
						descriptor.mandatory(parameterName);
						docuParam.setMandatory();
					} else {
						Object defaultValue = defaultValue(p);
						descriptor.optional(parameterName,
							() -> SearchExpressionFactory.literal(SearchExpression.normalizeValue(defaultValue)));
						docuParam.setOptional(asString(defaultValue));
					}
					_documentationParams.add(docuParam);
				}
				_descriptor = descriptor.build();
			} catch (ClassNotFoundException | SecurityException ex) {
				throw new RuntimeException(ex);
			}
		}

		/**
		 * Whether the given Java method can be called as TL-Script function.
		 *
		 * <p>
		 * A script function is a public, static, non-synthetic method.
		 * </p>
		 */
		public static boolean isScriptFunction(Method m) {
			int modifiers = m.getModifiers();
			return !m.isSynthetic() && Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers);
		}

		/**
		 * The given method in the form <code>fully.qualified.ClassName#methodName(p1,p2,...)</code>
		 * accepted by {@link Config#getMethod()}.
		 */
		public static String signature(Method m) {
			StringBuilder result = new StringBuilder();
			result.append(m.getDeclaringClass().getName());
			result.append(METHOD_SEPARATOR);
			result.append(m.getName());
			result.append(PARAMETERS_START);
			Class<?>[] parameterTypes = m.getParameterTypes();
			for (int n = 0; n < parameterTypes.length; n++) {
				if (n > 0) {
					result.append(PARAMETER_SEPARATOR);
				}
				result.append(parameterTypes[n].getName());
			}
			result.append(PARAMETERS_END);
			return result.toString();
		}

		/**
		 * Resolves the {@link #isScriptFunction(Method) script function} described by the given
		 * {@link Config#getMethod() method specification}.
		 */
		private static Method resolveMethod(String method) throws ClassNotFoundException {
			int sepIndex = method.indexOf(METHOD_SEPARATOR);
			if (sepIndex < 0) {
				throw new IllegalArgumentException("Method '" + method + "' has no class name, expected '"
					+ "fully.qualified.ClassName" + METHOD_SEPARATOR + "methodName'.");
			}
			String className = method.substring(0, sepIndex);
			String methodPart = method.substring(sepIndex + 1);

			int paramsStart = methodPart.indexOf(PARAMETERS_START);
			String methodName = paramsStart < 0 ? methodPart : methodPart.substring(0, paramsStart);

			Class<?> implClass = Class.forName(className);
			List<Method> candidates = Arrays.stream(implClass.getDeclaredMethods())
				.filter(m -> m.getName().equals(methodName))
				.filter(Builder::isScriptFunction)
				.toList();

			if (paramsStart < 0) {
				if (candidates.size() != 1) {
					throw new IllegalArgumentException("Method '" + method + "' must denote exactly one public"
						+ " static method, found: " + signatures(candidates) + ".");
				}
				return candidates.get(0);
			}

			if (methodPart.charAt(methodPart.length() - 1) != PARAMETERS_END) {
				throw new IllegalArgumentException("Parameter list of method '" + method + "' is not terminated by '"
					+ PARAMETERS_END + "'.");
			}
			Class<?>[] parameterTypes =
				parameterTypes(methodPart.substring(paramsStart + 1, methodPart.length() - 1));
			for (Method candidate : candidates) {
				if (Arrays.equals(candidate.getParameterTypes(), parameterTypes)) {
					return candidate;
				}
			}
			throw new IllegalArgumentException("No public static method '" + method + "', found: "
				+ signatures(candidates) + ".");
		}

		private static Class<?>[] parameterTypes(String parameterList) throws ClassNotFoundException {
			if (parameterList.isBlank()) {
				return new Class<?>[0];
			}
			String[] typeNames = parameterList.split(String.valueOf(PARAMETER_SEPARATOR), -1);
			Class<?>[] result = new Class<?>[typeNames.length];
			for (int n = 0; n < typeNames.length; n++) {
				String typeName = typeNames[n].strip();
				Class<?> primitive = PRIMITIVE_TYPES.get(typeName);
				result[n] = primitive != null ? primitive : Class.forName(typeName);
			}
			return result;
		}

		private static String signatures(List<Method> methods) {
			return methods.stream().map(Builder::signature).collect(Collectors.joining(", ", "[", "]"));
		}

		static String getLocalScriptName(Method m) {
			String scriptName = m.getName();
			Name nameAnnotation = m.getAnnotation(Name.class);
			if (nameAnnotation != null) {
				scriptName = nameAnnotation.value();
			}
			return scriptName;
		}

		private ResKey key(Executable exectuable) {
			// I18N are created using the default script name which is used as #getName()
			return ResKey.forClass(exectuable.getDeclaringClass())
				.suffix("." + getLocalScriptName(_method));
		}

		private HTMLFragment parameterDescription(Parameter p) {
			return new DefaultHtmlResKey(key(p.getDeclaringExecutable())
				.suffix(".param")
				.suffix("." + p.getName()).tooltipOptional());
		}

		private HTMLFragment methodDescription(Method m) {
			return new DefaultHtmlResKey(key(m).tooltipOptional());
		}

		private HTMLFragment returnDescription(Method m) {
			return new DefaultHtmlResKey(key(m).suffix(".return").optional());
		}

		private ResKey methodLabel(Method m) {
			return key(m);
		}

		private String typeString(Type type) {
			if (type instanceof Class<?> classType) {
				if (classType == SearchExpression.class) {
					// The value of the expression.
					return ANY_TYPE;
				}
				if (classType == BoundFunction.class) {
					return Function.class.getSimpleName();
				}
				return classType.getSimpleName();
			} else if (type instanceof ParameterizedType paramType && paramType.getRawType() instanceof Class<?> rawType) {
				List<String> arguments =
					Arrays.stream(paramType.getActualTypeArguments()).map(this::typeString).toList();
				if (rawType.isAssignableFrom(List.class)) {
					rawType = List.class;
				} else if (rawType.isAssignableFrom(Set.class)) {
					rawType = Set.class;
				} else if (rawType == BiFunction.class || rawType == Predicate.class) {
					// Tells the script author only that a function is expected.
					rawType = Function.class;
					arguments = List.of();
				}
				if (arguments.stream().allMatch(ANY_TYPE::equals)) {
					return typeString(rawType);
				}
				return typeString(rawType) + arguments.stream().collect(Collectors.joining(", ", "<", ">"));
			} else if (type instanceof WildcardType wildType) {
				return typeString(wildType.getUpperBounds()[0]);
			} else if (type instanceof TypeVariable<?> variable) {
				return typeString(variable.getBounds()[0]);
			} else if (type instanceof GenericArrayType arrayType) {
				return typeString(arrayType.getGenericComponentType()) + "[]";
			} else {
				return type.toString();
			}
		}

		private Object defaultValue(Parameter p) {
			Class<?> type = p.getType();
			if (type == double.class) {
				DoubleDefault defAnnotation = p.getAnnotation(DoubleDefault.class);
				return Double.valueOf(defAnnotation == null ? 0 : defAnnotation.value());
			} else if (type == Double.class) {
				DoubleDefault defAnnotation = p.getAnnotation(DoubleDefault.class);
				return defAnnotation == null ? null : Double.valueOf(defAnnotation.value());
			} else if (type == float.class) {
				FloatDefault defAnnotation = p.getAnnotation(FloatDefault.class);
				return Float.valueOf(defAnnotation == null ? 0 : defAnnotation.value());
			} else if (type == Float.class) {
				FloatDefault defAnnotation = p.getAnnotation(FloatDefault.class);
				return defAnnotation == null ? null : Float.valueOf(defAnnotation.value());
			} else if (type == int.class) {
				IntDefault defAnnotation = p.getAnnotation(IntDefault.class);
				return Integer.valueOf(defAnnotation == null ? 0 : defAnnotation.value());
			} else if (type == Integer.class) {
				IntDefault defAnnotation = p.getAnnotation(IntDefault.class);
				return defAnnotation == null ? null : Integer.valueOf(defAnnotation.value());
			} else if (type == long.class) {
				LongDefault defAnnotation = p.getAnnotation(LongDefault.class);
				return Long.valueOf(defAnnotation == null ? 0 : defAnnotation.value());
			} else if (type == Long.class) {
				LongDefault defAnnotation = p.getAnnotation(LongDefault.class);
				return defAnnotation == null ? null : Long.valueOf(defAnnotation.value());
			} else if (type == boolean.class) {
				BooleanDefault defAnnotation = p.getAnnotation(BooleanDefault.class);
				return Boolean.valueOf(defAnnotation == null ? false : defAnnotation.value());
			} else if (type == Boolean.class) {
				BooleanDefault defAnnotation = p.getAnnotation(BooleanDefault.class);
				return defAnnotation == null ? null : Boolean.valueOf(defAnnotation.value());
			} else if (type == char.class) {
				CharDefault defAnnotation = p.getAnnotation(CharDefault.class);
				return Character.valueOf(defAnnotation == null ? 0 : defAnnotation.value());
			} else if (type == Character.class) {
				CharDefault defAnnotation = p.getAnnotation(CharDefault.class);
				return defAnnotation == null ? null : Character.valueOf(defAnnotation.value());
			} else if (type == short.class) {
				ShortDefault defAnnotation = p.getAnnotation(ShortDefault.class);
				return Short.valueOf(defAnnotation == null ? 0 : defAnnotation.value());
			} else if (type == Short.class) {
				ShortDefault defAnnotation = p.getAnnotation(ShortDefault.class);
				return defAnnotation == null ? null : Short.valueOf(defAnnotation.value());
			} else if (type == byte.class) {
				ByteDefault defAnnotation = p.getAnnotation(ByteDefault.class);
				return Byte.valueOf(defAnnotation == null ? 0 : defAnnotation.value());
			} else if (type == Byte.class) {
				ByteDefault defAnnotation = p.getAnnotation(ByteDefault.class);
				return defAnnotation == null ? null : Byte.valueOf(defAnnotation.value());
			} else if (type == String.class) {
				StringDefault defAnnotation = p.getAnnotation(StringDefault.class);
				return defAnnotation == null ? null : defAnnotation.value();
			} else if (type == SearchExpression.class || type == Object.class) {
				return anyDefault(p);
			} else if (type.isEnum()) {
				return enumDefault(p);
			} else {
				return null;
			}
		}

		/**
		 * The value passed to an omitted parameter that accepts any value.
		 */
		private Object anyDefault(Parameter p) {
			for (Annotation annotation : p.getAnnotations()) {
				if (annotation instanceof BooleanDefault def) {
					return Boolean.valueOf(def.value());
				} else if (annotation instanceof StringDefault def) {
					return def.value();
				} else if (annotation instanceof IntDefault def) {
					return Integer.valueOf(def.value());
				} else if (annotation instanceof LongDefault def) {
					return Long.valueOf(def.value());
				} else if (annotation instanceof DoubleDefault def) {
					return Double.valueOf(def.value());
				}
			}
			return null;
		}

		/**
		 * The default value of an enum parameter, following the rules of an enum property of a
		 * typed configuration.
		 *
		 * <p>
		 * A parameter annotated with {@link NullDefault} defaults to <code>null</code>, a parameter
		 * annotated with {@link FormattedDefault} to the constant with the given name (see
		 * {@link ConfigUtil#getEnum(Class, String)}), an unannotated parameter to the first
		 * constant.
		 * </p>
		 */
		private Object enumDefault(Parameter p) {
			@SuppressWarnings("unchecked")
			Class<? extends Enum<?>> enumType = (Class<? extends Enum<?>>) p.getType();
			if (p.getAnnotation(NullDefault.class) != null) {
				return null;
			}
			FormattedDefault formattedDefault = p.getAnnotation(FormattedDefault.class);
			if (formattedDefault != null) {
				try {
					return ConfigUtil.getEnum(enumType, formattedDefault.value());
				} catch (ConfigurationException ex) {
					throw new IllegalArgumentException("Invalid default '" + formattedDefault.value()
						+ "' of parameter '" + p.getName() + "' of '" + signature(_method) + "': "
						+ ex.getMessage(), ex);
				}
			}
			return enumType.getEnumConstants()[0];
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return _descriptor;
		}

		@Override
		public SearchExpression build(Expr expr, SearchExpression[] args) throws ConfigurationException {
			if (_function.buildsExpression()) {
				return _function.build(expr, args);
			}
			if (_function.getCallProperties() != null) {
				_function.getCallProperties().check(expr, args);
			}
			return new TLScriptMethod(getName(), _function, args, true);
		}

		/**
		 * {@inheritDoc}
		 *
		 * <p>
		 * A method that returns the expression to evaluate has no identifier: the type of the
		 * expression identifies its builder.
		 * </p>
		 *
		 * @see #getExpressionType()
		 */
		@Override
		public Object getId() {
			return _function.buildsExpression() ? null : _method;
		}

		@Override
		public Class<? extends SearchExpression> getExpressionType() {
			if (!_function.buildsExpression()) {
				return TLScriptMethod.class;
			}
			return _method.getReturnType().asSubclass(SearchExpression.class);
		}

		@Override
		public String getDeclaredOperation() {
			return _function.getDeclaredOperation();
		}

		/**
		 * Documentation for the TL-Script function.
		 */
		public HTMLFragment documentation() {
			return new DefaultScriptDocumentation(getName(), _documentationParams)
				.setLabel(methodLabel(_method))
				.setDescription(methodDescription(_method))
				.setReturnType(typeString(_method.getGenericReturnType()))
				.setReturnDescription(returnDescription(_method));
		}
	}

}
