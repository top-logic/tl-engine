/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationDescriptorBuilder;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.basic.config.annotation.Binding;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.format.BuiltInFormats;
import com.top_logic.basic.reflect.JavaTypeUtil;

/**
 * A method of an interface that a configuration implements with one configuration property per
 * method, e.g. a script implementation of a configured interface.
 *
 * <p>
 * The {@link #getPropertyName() property name} is the method name in hyphenated form, see
 * {@link ConfigurationDescriptorBuilder#getDefaultConfigurationName(String)}:
 * <code>supportsModel</code> becomes <code>supports-model</code>, <code>getModel</code> becomes
 * <code>get-model</code>. A {@link Name} annotation of the method sets another property name, like
 * for a property of a configuration interface. If several declarations of the method in the
 * interface hierarchy are annotated, the declaration of the most specific interface (the first
 * one in the order of {@link #getMethodProperties(Class, Collection)}) determines the name.
 * </p>
 *
 * <p>
 * The methods of an interface that are implemented through properties are computed by
 * {@link #getMethodProperties(Class, Collection)}:
 * </p>
 *
 * <ul>
 * <li>Every {@link JavaTypeUtil#getAbstractMethods(Class) abstract method} is a property, which
 * must be set to implement the interface.</li>
 * <li>Every default method is an optional property. If it is not set, the Java implementation of
 * the default method applies.</li>
 * <li>Static and private methods and the methods of {@link Object} are no properties.</li>
 * <li>Several declarations of a method in the interface hierarchy (re-declarations with a
 * covariant return type or bound type arguments) are one property, described by its
 * {@link JavaTypeUtil#isMoreSpecific(Method, Method) most specific} declaration.</li>
 * </ul>
 *
 * <p>
 * A method without parameters whose (resolved) return type has a plain value representation in the
 * typed configuration is implemented by a value property of that type, see
 * {@link #getValueType(Type)}. All other methods are implemented by the configuration of an
 * implementing provider, e.g. a script.
 * </p>
 *
 * <p>
 * An interface cannot be implemented through properties (the analysis fails with a
 * {@link ConfigurationException}), if
 * </p>
 *
 * <ul>
 * <li>two of its abstract methods are overloads with the same property name, i.e. they have the
 * same name and no {@link Name} annotation gives them different property names, or one of its
 * abstract methods is generic (declares type parameters), or</li>
 * <li>methods with different names have the same property name (e.g. <code>getUrl</code> and
 * <code>getURL</code>), or</li>
 * <li>the property name of a method is reserved for another property of the implementing
 * configuration.</li>
 * </ul>
 *
 * <p>
 * Overloaded and generic default methods are no properties, they keep their Java implementation.
 * Therefore, e.g. {@link java.util.Comparator} with its overloaded generic default methods
 * <code>thenComparing</code> can be implemented through its single abstract method
 * <code>compare</code>. This also holds for the default methods overloading an abstract method:
 * among the methods with the same property name, a single abstract method is the property, and
 * its default overloads (typically convenience variants delegating to it) keep their Java
 * implementation.
 * </p>
 *
 * <p>
 * A parameter annotated {@link ScriptHidden} is not passed to a script implementing the method,
 * see {@link #getScriptParameters(Method)}. A default method annotated {@link ScriptHidden} is no
 * property and keeps its Java implementation; an interface with an abstract method annotated
 * {@link ScriptHidden} cannot be implemented through properties.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class MethodProperty {

	private final String _propertyName;

	private final Method _method;

	private final boolean _abstract;

	private final List<Object> _signature;

	private final List<Integer> _scriptParameters;

	private final List<Method> _declarations;

	private final ScriptArgumentConverter[] _argumentConverters;

	/**
	 * The type of the values of the {@link Format} annotated to the method, <code>null</code>
	 * without such an annotation.
	 */
	private final Class<?> _formatValueType;

	private MethodProperty(String propertyName, Method method, boolean isAbstract, List<Object> signature,
			List<Integer> scriptParameters, List<Method> declarations) throws ConfigurationException {
		_propertyName = propertyName;
		_method = method;
		_abstract = isAbstract;
		_signature = signature;
		_scriptParameters = scriptParameters;
		_declarations = declarations;
		_argumentConverters = argumentConverters(method, declarations);

		Format format = method.getParameterCount() == 0 ? getAnnotation(Format.class) : null;
		_formatValueType = format == null ? null : ConfigUtil.getInstance(format.value()).getValueType();
	}

	private static ScriptArgumentConverter[] argumentConverters(Method method, List<Method> declarations)
			throws ConfigurationException {
		ScriptArgumentConverter[] result = new ScriptArgumentConverter[method.getParameterCount()];
		for (Method declaration : declarations) {
			Parameter[] parameters = declaration.getParameters();
			for (int n = 0; n < result.length; n++) {
				if (result[n] != null) {
					continue;
				}
				ScriptArgumentConversion annotation = parameters[n].getAnnotation(ScriptArgumentConversion.class);
				if (annotation != null) {
					result[n] = ConfigUtil.getInstance(annotation.value());
				}
			}
		}
		return result;
	}

	/**
	 * All declarations of {@link #getMethod()} in the analyzed interface and its super interfaces,
	 * the declaration of a sub interface before the ones of its super interfaces.
	 */
	public List<Method> getDeclarations() {
		return _declarations;
	}

	/**
	 * The annotation of the given type of {@link #getMethod()}.
	 *
	 * @param annotationType
	 *        The requested annotation type.
	 * @return The annotation of the most specific {@link #getDeclarations() declaration} of the
	 *         method carrying such an annotation, <code>null</code> if no declaration is
	 *         annotated.
	 */
	public <A extends Annotation> A getAnnotation(Class<A> annotationType) {
		for (Method declaration : _declarations) {
			A result = declaration.getAnnotation(annotationType);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/**
	 * Whether a script implementing {@link #getMethod()} is always evaluated without access
	 * checks.
	 *
	 * @return Whether a {@link #getDeclarations() declaration} of the method is annotated
	 *         {@link ScriptWithoutSecurity}.
	 */
	public boolean isWithoutSecurity() {
		return getAnnotation(ScriptWithoutSecurity.class) != null;
	}

	/**
	 * Whether the result of a script implementing {@link #getMethod()} is not filtered for the
	 * objects the current user may discover.
	 *
	 * @return Whether a {@link #getDeclarations() declaration} of the method is annotated
	 *         {@link ScriptIntermediateResult}.
	 */
	public boolean isIntermediateResult() {
		return getAnnotation(ScriptIntermediateResult.class) != null;
	}

	/**
	 * The converter of the argument of the given parameter to the value a script receives.
	 *
	 * @param parameter
	 *        The index of a parameter of {@link #getMethod()}.
	 * @return The converter annotated to the parameter in the most specific
	 *         {@link #getDeclarations() declaration} with a {@link ScriptArgumentConversion},
	 *         <code>null</code> if the argument is passed without annotated conversion.
	 */
	public ScriptArgumentConverter getArgumentConverter(int parameter) {
		return _argumentConverters[parameter];
	}

	/**
	 * Whether {@link #getMethod()} declares the format of the value implementing it, see
	 * {@link #getValueType(Type)}.
	 */
	public boolean hasValueFormat() {
		return _method.getParameterCount() == 0
			&& (getAnnotation(Format.class) != null || getAnnotation(InstanceFormat.class) != null);
	}

	/**
	 * The annotations of {@link #getMethod()} that describe the configuration property of the
	 * value implementing it, e.g. its {@link Format} and the annotations a configuration editor
	 * uses (options, label, control).
	 *
	 * <p>
	 * These are the annotations of all {@link #getDeclarations() declarations} of the method, for
	 * each annotation type the one of the most specific declaration, without the annotations that
	 * describe the method to the script implementation ({@link Name} and the annotations of this
	 * package).
	 * </p>
	 */
	public Map<Class<? extends Annotation>, Annotation> getValueAnnotations() {
		Map<Class<? extends Annotation>, Annotation> result = new LinkedHashMap<>();
		for (Method declaration : _declarations) {
			for (Annotation annotation : declaration.getAnnotations()) {
				Class<? extends Annotation> annotationType = annotation.annotationType();
				if (annotationType == Name.class || annotationType == Deprecated.class
					|| annotationType.getPackage() == MethodProperty.class.getPackage()) {
					continue;
				}
				result.putIfAbsent(annotationType, annotation);
			}
		}
		return result;
	}

	/**
	 * The parameters of {@link #getMethod()} that are passed to a script implementing it.
	 *
	 * @return The indexes of the parameters that no declaration of the method in the analyzed
	 *         interface annotates {@link ScriptHidden}, in ascending order.
	 *
	 * @see #getScriptParameters(Method)
	 */
	public List<Integer> getScriptParameters() {
		return _scriptParameters;
	}

	/**
	 * The name of the configuration property implementing {@link #getMethod()}.
	 */
	public String getPropertyName() {
		return _propertyName;
	}

	/**
	 * The most specific declaration of the implemented method.
	 *
	 * <p>
	 * Its return type is the most specific type all declarations of the method guarantee.
	 * </p>
	 */
	public Method getMethod() {
		return _method;
	}

	/**
	 * Whether the method is abstract in the analyzed interface, so that its property must be set.
	 *
	 * <p>
	 * Otherwise, the method has a default implementation that applies, if the property is not set.
	 * </p>
	 */
	public boolean isAbstract() {
		return _abstract;
	}

	/**
	 * The signature of the method in the analyzed interface.
	 *
	 * <p>
	 * All declarations of the method in the interface hierarchy, and therefore all methods a
	 * dynamic proxy may receive for it, have this signature.
	 * </p>
	 *
	 * @see JavaTypeUtil#getResolvedSignature(Class, Method)
	 */
	public List<Object> getSignature() {
		return _signature;
	}

	/**
	 * The type of the plain value implementing this method.
	 *
	 * <p>
	 * A method is implemented by a value, if it has no parameters, and its return type, resolved in
	 * the context of the implemented type, is a {@link #isValueType(Class) value type}. The
	 * implementation returns the configured value.
	 * </p>
	 *
	 * <p>
	 * A method without parameters is also implemented by a value, if it {@link #hasValueFormat()
	 * declares the format} of that value itself: with a {@link Format} annotation, the value has
	 * the {@link ConfigurationValueProvider#getValueType() type the format produces}, with an
	 * {@link InstanceFormat} annotation, the value is an instance of the return type created from
	 * its configuration. The other {@link #getValueAnnotations() annotations} of the method apply
	 * to the value property like the annotations of a property of a configuration interface. A
	 * configured value that is no value of the return type is converted by the result conversion of
	 * the method, see {@link ScriptConversion}.
	 * </p>
	 *
	 * @param implementedType
	 *        The implemented interface, possibly parameterized, that determines the return type of
	 *        a method declared with a type variable. May be <code>null</code>, then a type
	 *        variable return type is not resolved.
	 * @return The value type (a primitive type for a method returning a primitive), or
	 *         <code>null</code>, if the method is not implemented by a value.
	 */
	public Class<?> getValueType(Type implementedType) {
		if (_method.getParameterCount() > 0) {
			return null;
		}
		if (_formatValueType != null) {
			return _formatValueType;
		}
		if (getAnnotation(InstanceFormat.class) != null) {
			return _method.getReturnType();
		}
		Type returnType = _method.getGenericReturnType();
		if (implementedType != null) {
			returnType = JavaTypeUtil.resolve(implementedType, returnType);
		}
		Class<?> rawType;
		if (returnType instanceof Class<?> type) {
			rawType = type;
		} else if (returnType instanceof ParameterizedType parameterized) {
			rawType = (Class<?>) parameterized.getRawType();
		} else {
			// A type variable or generic array.
			return null;
		}
		return isValueType(rawType) ? rawType : null;
	}

	/**
	 * Whether a property of the given type holds a plain value in the typed configuration.
	 *
	 * <p>
	 * These are the types the configuration framework represents with a built-in format
	 * ({@link BuiltInFormats#isPrimitive(Class)}: primitives and their wrappers, {@link String},
	 * enumerations, {@link Class}, {@link java.util.Date}, and arrays of those), and other types
	 * that are no {@link ConfigurationItem}s but declare their {@link Format} or {@link Binding}
	 * themselves, e.g. {@link com.top_logic.basic.util.ResKey}. A property of such a type gets its
	 * format without annotation of the property.
	 * </p>
	 *
	 * @param type
	 *        The property type.
	 * @return Whether the given type is a value type.
	 */
	public static boolean isValueType(Class<?> type) {
		if (type == void.class || ConfigurationItem.class.isAssignableFrom(type)) {
			return false;
		}
		if (BuiltInFormats.isPrimitive(type)) {
			return true;
		}
		return type.isAnnotationPresent(Format.class) || type.isAnnotationPresent(Binding.class);
	}

	@Override
	public String toString() {
		return _propertyName + "(" + _method + ")";
	}

	/**
	 * The parameters of the given method that are passed to a script implementing it.
	 *
	 * <p>
	 * A parameter is not passed, if it is annotated {@link ScriptHidden} in the given declaration
	 * of the method, or in a declaration of a super interface that the given declaration
	 * overrides.
	 * </p>
	 *
	 * @param method
	 *        A method of an interface.
	 * @return The indexes of the passed parameters in the parameter list of the given method, in
	 *         ascending order.
	 */
	public static List<Integer> getScriptParameters(Method method) {
		return scriptParameters(method.getDeclaringClass(), method);
	}

	/**
	 * The indexes of the parameters of the given method that are not annotated {@link ScriptHidden}
	 * in any declaration of the method in the hierarchy of the given interface.
	 */
	private static List<Integer> scriptParameters(Class<?> context, Method method) {
		int count = method.getParameterCount();
		boolean[] hidden = new boolean[count];
		if (count > 0) {
			List<Object> signature = JavaTypeUtil.getResolvedSignature(context, method);
			for (Class<?> declaringInterface : hierarchy(context)) {
				for (Method declaration : declaringInterface.getDeclaredMethods()) {
					if (declaration.getParameterCount() != count || !declaration.getName().equals(method.getName())
						|| !isInstanceMethod(declaration)) {
						continue;
					}
					if (!JavaTypeUtil.getResolvedSignature(context, declaration).equals(signature)) {
						continue;
					}
					Parameter[] parameters = declaration.getParameters();
					for (int n = 0; n < count; n++) {
						if (parameters[n].isAnnotationPresent(ScriptHidden.class)) {
							hidden[n] = true;
						}
					}
				}
			}
		}
		List<Integer> result = new ArrayList<>(count);
		for (int n = 0; n < count; n++) {
			if (!hidden[n]) {
				result.add(Integer.valueOf(n));
			}
		}
		return result;
	}

	/**
	 * The methods of the given interface that are implemented through configuration properties.
	 *
	 * @param type
	 *        The interface to implement.
	 * @param reservedNames
	 *        Names of other properties of the implementing configuration, which must not be used
	 *        for methods.
	 * @return The method properties, first the {@link #isAbstract() abstract} ones, then the ones
	 *         of default methods, each in declaration order: the methods declared in the given
	 *         interface before the ones of its super interfaces.
	 * @throws ConfigurationException
	 *         If the given interface cannot be implemented through properties, see
	 *         {@link MethodProperty}.
	 */
	public static List<MethodProperty> getMethodProperties(Class<?> type, Collection<String> reservedNames)
			throws ConfigurationException {
		if (!type.isInterface()) {
			throw new IllegalArgumentException("Not an interface: " + type.getName());
		}

		Map<List<Object>, Method> abstractMethods = new LinkedHashMap<>();
		for (Method method : JavaTypeUtil.getAbstractMethods(type)) {
			abstractMethods.put(JavaTypeUtil.getResolvedSignature(type, method), method);
		}

		Map<List<Object>, Method> methods = new LinkedHashMap<>();
		Map<List<Object>, List<Method>> declarations = new HashMap<>();
		Map<List<Object>, String> annotatedNames = new HashMap<>();
		for (Class<?> declaringInterface : hierarchy(type)) {
			for (Method method : declaringInterface.getDeclaredMethods()) {
				if (!isInstanceMethod(method) || JavaTypeUtil.isObjectMethod(method)) {
					continue;
				}
				List<Object> signature = JavaTypeUtil.getResolvedSignature(type, method);
				Name name = method.getAnnotation(Name.class);
				if (name != null) {
					annotatedNames.putIfAbsent(signature, name.value());
				}
				declarations.computeIfAbsent(signature, x -> new ArrayList<>()).add(method);
				Method before = methods.get(signature);
				if (before == null || JavaTypeUtil.isMoreSpecific(method, before)) {
					methods.put(signature, method);
				}
			}
		}

		Map<String, List<MethodProperty>> byName = new LinkedHashMap<>();
		for (Map.Entry<List<Object>, Method> entry : methods.entrySet()) {
			List<Object> signature = entry.getKey();
			Method abstractMethod = abstractMethods.get(signature);
			boolean isAbstract = abstractMethod != null;
			Method method = isAbstract ? abstractMethod : entry.getValue();
			List<Method> methodDeclarations = declarations.get(signature);
			if (isHidden(methodDeclarations)) {
				if (isAbstract) {
					throw new ConfigurationException(
						I18NConstants.ERROR_HIDDEN_ABSTRACT_SCRIPT_METHOD__INTERFACE_METHOD.fill(type.getName(),
							method.toGenericString()));
				}
				// A hidden default method keeps its Java implementation.
				continue;
			}
			String propertyName = annotatedNames.get(signature);
			if (propertyName == null) {
				propertyName = ConfigurationDescriptorBuilder.getDefaultConfigurationName(method.getName());
			}
			byName.computeIfAbsent(propertyName, x -> new ArrayList<>())
				.add(new MethodProperty(propertyName, method, isAbstract, signature, scriptParameters(type, method),
					methodDeclarations));
		}

		List<MethodProperty> abstractProperties = new ArrayList<>();
		List<MethodProperty> defaultProperties = new ArrayList<>();
		for (Map.Entry<String, List<MethodProperty>> entry : byName.entrySet()) {
			String propertyName = entry.getKey();
			List<MethodProperty> group = entry.getValue();
			MethodProperty property = checkGroup(type, propertyName, group);
			if (property == null) {
				continue;
			}
			if (reservedNames.contains(propertyName)) {
				throw new ConfigurationException(
					I18NConstants.ERROR_RESERVED_METHOD_PROPERTY__INTERFACE_PROPERTY_METHOD.fill(type.getName(),
						propertyName, property.getMethod().getName()));
			}
			if (property.isAbstract()) {
				abstractProperties.add(property);
			} else {
				defaultProperties.add(property);
			}
		}
		abstractProperties.addAll(defaultProperties);
		return abstractProperties;
	}

	/**
	 * Checks the methods with the same property name.
	 *
	 * @return The property for the given methods: the single method, or the single abstract one
	 *         among overloads. <code>null</code>, if the methods are overloaded or generic default
	 *         methods that are not implemented through a property.
	 */
	private static MethodProperty checkGroup(Class<?> type, String propertyName, List<MethodProperty> group)
			throws ConfigurationException {
		Set<String> methodNames = new HashSet<>();
		for (MethodProperty property : group) {
			methodNames.add(property.getMethod().getName());
		}
		if (methodNames.size() > 1) {
			String methods = group.stream()
				.map(property -> property.getMethod().getName())
				.distinct()
				.collect(Collectors.joining(", "));
			throw new ConfigurationException(
				I18NConstants.ERROR_METHOD_PROPERTY_CLASH__INTERFACE_PROPERTY_METHODS.fill(type.getName(),
					propertyName, methods));
		}
		MethodProperty property;
		if (group.size() > 1) {
			MethodProperty abstractProperty = null;
			for (MethodProperty overload : group) {
				if (!overload.isAbstract()) {
					continue;
				}
				if (abstractProperty != null) {
					throw new ConfigurationException(
						I18NConstants.ERROR_OVERLOADED_SCRIPT_METHOD__INTERFACE_METHOD.fill(type.getName(),
							overload.getMethod().toGenericString()));
				}
				abstractProperty = overload;
			}
			if (abstractProperty == null) {
				// Overloaded default methods keep their Java implementation.
				return null;
			}
			// The default overloads of the abstract method keep their Java implementation.
			property = abstractProperty;
		} else {
			property = group.get(0);
		}
		if (property.getMethod().getTypeParameters().length > 0) {
			if (property.isAbstract()) {
				throw new ConfigurationException(
					I18NConstants.ERROR_GENERIC_SCRIPT_METHOD__INTERFACE_METHOD.fill(type.getName(),
						property.getMethod().toGenericString()));
			}
			// Generic default methods keep their Java implementation.
			return null;
		}
		return property;
	}

	private static boolean isHidden(List<Method> declarations) {
		for (Method declaration : declarations) {
			if (declaration.isAnnotationPresent(ScriptHidden.class)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isInstanceMethod(Method method) {
		int modifiers = method.getModifiers();
		return !method.isSynthetic() && !method.isBridge() && !Modifier.isStatic(modifiers)
			&& Modifier.isPublic(modifiers);
	}

	/**
	 * The given interface and all its super interfaces, each sub interface before its super
	 * interfaces (in the order of their declaration).
	 */
	private static List<Class<?>> hierarchy(Class<?> type) {
		List<Class<?>> result = new ArrayList<>();
		addHierarchy(result, new HashSet<>(), type);
		return result;
	}

	private static void addHierarchy(List<Class<?>> result, Set<Class<?>> seen, Class<?> type) {
		if (!seen.add(type)) {
			return;
		}
		result.add(type);
		for (Class<?> superInterface : type.getInterfaces()) {
			addHierarchy(result, seen, superInterface);
		}
	}

}
