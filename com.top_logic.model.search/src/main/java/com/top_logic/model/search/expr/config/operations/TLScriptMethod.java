/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.DefaultScriptDocumentation.DocumentationParameter;
import com.top_logic.tool.boundsec.BoundCommandGroup;

/**
 * Reflection-based {@link GenericMethod TL-Script method} calling a static Java utility.
 * 
 * <p>
 * A parameter of the Java method annotated with {@link UsesSecurity} is not a script argument, but
 * receives the {@link #usesSecurity() security flag} of this expression.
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

	/**
	 * Marker for {@link #_securityIndex}, if the Java method has no {@link UsesSecurity} parameter.
	 */
	private static final int NO_SECURITY_PARAMETER = -1;

	private final Method _java;

	private final Converter[] _conversions;

	/**
	 * Index of the {@link UsesSecurity} parameter in the parameter list of {@link #_java}, or
	 * {@link #NO_SECURITY_PARAMETER}.
	 */
	private final int _securityIndex;

	private final boolean _sideEffectFree;

	private final SideEffect _sideEffect;

	private final boolean _canEvaluateAtCompileTime;

	/**
	 * The id of the operation the Java method {@link RequiresOperation declares} to require, or
	 * <code>null</code>.
	 */
	private final String _declaredOperation;

	/**
	 * Creates a {@link TLScriptMethod}.
	 */
	protected TLScriptMethod(String name, Method java, boolean sideEffectFree, SideEffect sideEffect,
			boolean canEvaluateAtCompileTime, String declaredOperation, Converter[] conversions, int securityIndex,
			SearchExpression[] arguments, boolean usesSecurity) {
		super(name, arguments, usesSecurity);
		_java = java;
		_declaredOperation = declaredOperation;
		_canEvaluateAtCompileTime = canEvaluateAtCompileTime;
		_conversions = conversions;
		_securityIndex = securityIndex;
		_sideEffectFree = sideEffectFree;
		_sideEffect = sideEffect;
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new TLScriptMethod(getName(), _java, _sideEffectFree, _sideEffect, _canEvaluateAtCompileTime,
			_declaredOperation, _conversions, _securityIndex, arguments, usesSecurity());
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return null;
	}

	@Override
	public boolean isSideEffectFree() {
		return _sideEffectFree;
	}

	@Override
	public SideEffect getSideEffect() {
		return _sideEffect;
	}

	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return _canEvaluateAtCompileTime && super.canEvaluateAtCompileTime(arguments);
	}

	@Override
	public String getDeclaredOperation() {
		return _declaredOperation;
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		for (Converter conversion : _conversions) {
			conversion.convert(arguments);
		}
		try {
			return ScriptConversions.toScript(_java.invoke(null, parameters(arguments)), usesSecurity());
		} catch (InvocationTargetException ex) {
			// The function itself failed: report its failure, not the reflective call.
			Throwable cause = ex.getCause();
			if (cause instanceof RuntimeException runtimeException) {
				throw runtimeException;
			}
			if (cause instanceof Error error) {
				throw error;
			}
			throw new RuntimeException(cause);
		} catch (IllegalAccessException | IllegalArgumentException ex) {
			throw new RuntimeException(ex);
		}
	}

	/**
	 * The parameters of the Java method call for the given (converted) script arguments.
	 */
	private Object[] parameters(Object[] arguments) {
		if (_securityIndex == NO_SECURITY_PARAMETER) {
			return arguments;
		}
		Object[] parameters = new Object[arguments.length + 1];
		System.arraycopy(arguments, 0, parameters, 0, _securityIndex);
		parameters[_securityIndex] = Boolean.valueOf(usesSecurity());
		System.arraycopy(arguments, _securityIndex, parameters, _securityIndex + 1,
			arguments.length - _securityIndex);
		return parameters;
	}

	/**
	 * Builder for {@link TLScriptMethod}.
	 */
	public static final class Builder extends AbstractSimpleMethodBuilder<TLScriptMethod> {

		/** Separator between class name and method name. */
		public static final char METHOD_SEPARATOR = '#';

		/** Start of the optional parameter type list following the method name. */
		public static final char PARAMETERS_START = '(';

		/** End of the optional parameter type list following the method name. */
		public static final char PARAMETERS_END = ')';

		/** Separator between the parameter types in the parameter type list. */
		public static final char PARAMETER_SEPARATOR = ',';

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

		private final ArgumentDescriptor _descriptor;

		private final Converter[] _conversions;

		private final int _securityIndex;

		private final boolean _sideEffectFree;

		private final SideEffect _sideEffect;

		private final boolean _canEvaluateAtCompileTime;

		private final String _declaredOperation;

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

				ArgumentDescriptorBuilder descriptor = ArgumentDescriptor.builder();
				Parameter[] parameters = _method.getParameters();
				List<Converter> conversions = new ArrayList<>();
				int securityIndex = NO_SECURITY_PARAMETER;
				for (int n = 0; n < parameters.length; n++) {
					Parameter p = parameters[n];
					if (p.getAnnotation(UsesSecurity.class) != null) {
						if (p.getType() != boolean.class) {
							throw new IllegalArgumentException("Parameter '" + p.getName() + "' of '" + method
								+ "' annotated with @" + UsesSecurity.class.getSimpleName()
								+ " must be of type boolean, not '" + p.getType().getName() + "'.");
						}
						if (securityIndex != NO_SECURITY_PARAMETER) {
							throw new IllegalArgumentException("Method '" + method + "' has more than one parameter"
								+ " annotated with @" + UsesSecurity.class.getSimpleName() + ".");
						}
						securityIndex = n;
						continue;
					}

					// Index of the parameter in the script arguments.
					int argIndex = securityIndex == NO_SECURITY_PARAMETER ? n : n - 1;
					DocumentationParameter docuParam = new DocumentationParameter(p.getName());
					docuParam.setDescription(parameterDescription(p));
					docuParam.setType(typeString(p.getParameterizedType()));
					{
						ValueConverter converter = ScriptConversions.fromScript(p.getParameterizedType(), p,
							new ConversionSite.FunctionArgument(getName(), p.getName()));

						if (converter != null) {
							conversions.add(new Converter(argIndex, converter));
						}

						if (p.getAnnotation(Mandatory.class) != null) {
							descriptor.mandatory(p.getName());
							docuParam.setMandatory();
						} else {
							Object defaultValue = defaultValue(p);
							descriptor.optional(p.getName(),
								() -> SearchExpressionFactory.literal(SearchExpression.normalizeValue(defaultValue)));
							docuParam.setOptional(asString(defaultValue));
						}
					}
					_documentationParams.add(docuParam);
				}
				_descriptor = descriptor.build();
				_conversions = conversions.toArray(new Converter[0]);
				_securityIndex = securityIndex;

				RequiresOperation requiresOperation = _method.getAnnotation(RequiresOperation.class);
				_declaredOperation = requiresOperation != null ? requiresOperation.value()
					: FunctionOperations.declaredOperation(_method.getDeclaringClass());
				if (_declaredOperation != null) {
					// An unknown operation is a configuration error.
					FunctionOperations.resolve(getName(), _declaredOperation);
				}

				SideEffectFree sideEffectFree = _method.getAnnotation(SideEffectFree.class);
				if (sideEffectFree != null) {
					_sideEffectFree = true;
					// The result of a function receiving the security flag or requiring an
					// operation depends on the current user.
					_canEvaluateAtCompileTime = sideEffectFree.canEvaluateAtCompileTime()
						&& securityIndex == NO_SECURITY_PARAMETER && _declaredOperation == null;
				} else {
					_sideEffectFree = false;
					_canEvaluateAtCompileTime = false;
				}

				Effect effect = _method.getAnnotation(Effect.class);
				if (effect == null) {
					_sideEffect = _sideEffectFree ? SideEffect.NONE : SideEffect.OUTSIDE;
				} else if (_sideEffectFree) {
					throw new IllegalArgumentException("Method '" + method + "' annotated with @"
						+ SideEffectFree.class.getSimpleName() + " must not declare an effect with @"
						+ Effect.class.getSimpleName() + ".");
				} else {
					_sideEffect = effect.value();
				}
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
				return classType.getSimpleName();
			} else if (type instanceof ParameterizedType paramType) {
				Type rawType = paramType.getRawType();
				if (rawType instanceof Class rawClassType) {
					if (rawClassType.isAssignableFrom(List.class)) {
						String typeString = typeString(List.class);
						String contentType = typeString(paramType.getActualTypeArguments()[0]);
						if (!"Object".equals(contentType)) {
							typeString += "<" + contentType + ">";
						}
						return typeString;
					}
					if (rawClassType.isAssignableFrom(Set.class)) {
						String typeString = typeString(Set.class);
						String contentType = typeString(paramType.getActualTypeArguments()[0]);
						if (!"Object".equals(contentType)) {
							typeString += "<" + contentType + ">";
						}
						return typeString;
					}
				}
				return type.toString();
			} else if(type instanceof WildcardType wildType) {
				Type[] upperBounds = wildType.getUpperBounds();
				if (upperBounds.length == 0) {
					return typeString(Object.class);
				} else {
					return typeString(upperBounds[0]);
				}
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
			} else if (type.isEnum()) {
				return enumDefault(p);
			} else {
				return null;
			}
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
		public TLScriptMethod build(Expr expr, SearchExpression[] args) throws ConfigurationException {
			return new TLScriptMethod(getName(), _method, _sideEffectFree, _sideEffect, _canEvaluateAtCompileTime,
				_declaredOperation, _conversions, _securityIndex, args, true);
		}

		@Override
		public Object getId() {
			return _method;
		}

		@Override
		public String getDeclaredOperation() {
			return _declaredOperation;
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

	@Override
	public Object getId() {
		return _java;
	}

	private static class Converter {
		private final int _index;

		private final ValueConverter _conversion;

		/**
		 * Creates a {@link TLScriptMethod.Converter}.
		 */
		public Converter(int index, ValueConverter converter) {
			_index = index;
			_conversion = converter;
		}

		public void convert(Object[] args) {
			args[_index] = _conversion.fromScript(args[_index]);
		}
	}
}
