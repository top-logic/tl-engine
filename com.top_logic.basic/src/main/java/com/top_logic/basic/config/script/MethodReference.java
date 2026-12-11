/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import com.google.common.primitives.Primitives;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigBuilder;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.constraint.algorithm.GenericValueDependency;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.reflect.JavaTypeUtil;
import com.top_logic.basic.util.ResKey;

/**
 * Implementation of a functional interface by a static Java method.
 *
 * <p>
 * A configuration property of type {@link PolymorphicConfiguration
 * PolymorphicConfiguration&lt;F&gt;} with a functional interface <code>F</code> (an interface with
 * exactly one {@link JavaTypeUtil#getAbstractMethods(Class) abstract method}) is implemented by
 * a static method that is referenced by the qualified name of its class and its name:
 * <code>filter="com.example.Filters#isDone"</code>, or in element form
 * <code>&lt;filter method="com.example.Filters#isDone"/&gt;</code>. The instance created from such
 * a configuration is a dynamic proxy of <code>F</code>. A call to the abstract method of
 * <code>F</code> calls the static method with the arguments of the call and returns its result. A
 * failure of the static method is thrown to the caller as it is. A <code>default</code> method of
 * <code>F</code> executes its Java body. Two implementations are equal, if they implement the same
 * interface with the same method.
 * </p>
 *
 * <p>
 * The referenced method is the only public static method with the given name of the given public
 * class, that can be called with the arguments of the abstract method of <code>F</code> and whose
 * result is a result of that method:
 * </p>
 *
 * <ul>
 * <li>It has as many parameters as the abstract method. The values of a variable arity parameter
 * of the abstract method are passed as array.</li>
 * <li>Each parameter type of the abstract method is assignable to the type of the corresponding
 * parameter of the static method, and the return type of the static method is assignable to the
 * return type of the abstract method. The types of the abstract method are resolved with the type
 * arguments of the {@link Config#getImplementedType() implemented type} (e.g.
 * <code>String</code> and <code>Integer</code> for a <code>Function&lt;String, Integer&gt;</code>),
 * all types are compared by their erasure. A primitive type and its wrapper type are assignable to
 * each other.</li>
 * <li>A static method without result only implements an abstract method without result. An
 * abstract method without result is implemented by a static method with any result, which is
 * dropped.</li>
 * </ul>
 *
 * <p>
 * The reference is resolved when the implementation is instantiated. A missing class, no matching
 * method, or more than one matching method is a configuration error. A reference given in text
 * form is already resolved when the configuration is read.
 * </p>
 *
 * <p>
 * This class is the option that a configuration editor offers for implementing a property by a
 * static method. It is instantiated through a factory method, not a configuration constructor.
 * </p>
 *
 * @see ScriptImplementations#acceptsMethodReference(com.top_logic.basic.config.PropertyDescriptor)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@Label("Java method")
public final class MethodReference {

	/**
	 * Separator between the class name and the method name of a reference.
	 */
	public static final char SEPARATOR = '#';

	private static final Object[] NO_ARGUMENTS = {};

	/**
	 * Configuration of a {@link MethodReference}.
	 *
	 * @param <T>
	 *        The implemented interface.
	 */
	public interface Config<T> extends PolymorphicConfiguration<T>, WithImplementedType {

		/** Configuration name of {@link #getMethod()}. */
		String METHOD = "method";

		@Override
		@ClassDefault(MethodReference.class)
		Class<? extends T> getImplementationClass();

		/**
		 * The static method implementing the interface: the qualified name of its class and its
		 * name, separated by <code>#</code>, e.g. <code>com.example.Filters#isDone</code>.
		 *
		 * <p>
		 * The method is public and static, takes the arguments of the method of the implemented
		 * interface and returns its result.
		 * </p>
		 */
		@Name(METHOD)
		@Mandatory
		@Constraint(value = ValidReference.class, args = @Ref(IMPLEMENTED_TYPE))
		String getMethod();

		/**
		 * @see #getMethod()
		 */
		void setMethod(String value);

	}

	/**
	 * Constraint of {@link Config#getMethod()}: the reference resolves to a method implementing the
	 * {@link Config#getImplementedType() implemented type}.
	 */
	public static class ValidReference extends GenericValueDependency<String, Type> {

		/** Singleton {@link ValidReference} instance. */
		public static final ValidReference INSTANCE = new ValidReference();

		private ValidReference() {
			super(String.class, Type.class);
		}

		@Override
		public boolean isChecked(int index) {
			return index == 0;
		}

		@Override
		protected void checkValue(PropertyModel<String> reference, PropertyModel<Type> implementedType) {
			String value = reference.getValue();
			Type type = implementedType.getValue();
			if (value == null || value.isBlank() || type == null) {
				return;
			}
			try {
				resolve(type, value);
			} catch (ConfigurationException ex) {
				reference.setProblemDescription(ex.getErrorKey());
			}
		}

	}

	private MethodReference() {
		// Factory only.
	}

	/**
	 * Creates the implementation of the {@link Config#getImplementedType() implemented interface}.
	 *
	 * @param context
	 *        The context of the instantiation, which receives the error of a reference that cannot
	 *        be resolved.
	 * @param config
	 *        The configuration of the reference.
	 * @return A dynamic proxy implementing the configured interface, <code>null</code>, if the
	 *         reference cannot be resolved.
	 */
	@CalledByReflection
	public static Object newInstance(InstantiationContext context, Config<?> config) {
		String reference = config.getMethod();
		Type implementedType = config.getImplementedType();
		try {
			if (implementedType == null) {
				throw new ConfigurationException(I18NConstants.ERROR_NO_IMPLEMENTED_TYPE__REFERENCE.fill(reference),
					Config.METHOD, reference);
			}
			return new Handler(config, resolve(implementedType, reference)).newProxy();
		} catch (ConfigurationException ex) {
			ResKey problem = config.location().withLocation(ex.getErrorKey());
			context.error(new ConfigurationException(problem, Config.METHOD, reference, ex).getMessage(), ex);
			return null;
		}
	}

	/**
	 * Whether the given configuration text has the form of a method reference.
	 *
	 * <p>
	 * A method reference starts with a {@link ScriptImplementations#isClassName(CharSequence)
	 * qualified class name} followed by <code>#</code> and a (possibly missing) Java identifier.
	 * Surrounding white space is ignored. Such a text is neither a class name nor a script.
	 * </p>
	 *
	 * @param text
	 *        The configured text.
	 * @return Whether the text is read as method reference. A reference without method name is
	 *         reported as error when it is {@link #resolve(Type, String) resolved}.
	 */
	public static boolean isReference(CharSequence text) {
		String reference = text.toString().trim();
		int separator = reference.indexOf(SEPARATOR);
		if (separator < 0 || !ScriptImplementations.isClassName(reference.substring(0, separator))) {
			return false;
		}
		String name = reference.substring(separator + 1);
		return name.isEmpty() || isIdentifier(name);
	}

	private static boolean isIdentifier(String name) {
		if (name.isEmpty() || !Character.isJavaIdentifierStart(name.charAt(0))) {
			return false;
		}
		for (int n = 1; n < name.length(); n++) {
			if (!Character.isJavaIdentifierPart(name.charAt(n))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Creates the configuration of a reference to the given method.
	 *
	 * @param implementedType
	 *        The implemented interface, see {@link Config#getImplementedType()}.
	 * @param reference
	 *        The reference, see {@link Config#getMethod()}. May be <code>null</code> for a
	 *        configuration to complete in an editor.
	 * @return The new configuration.
	 */
	public static Config<?> newConfig(Type implementedType, String reference) {
		Config<?> result = TypedConfiguration.newConfigItem(Config.class);
		result.setImplementedType(implementedType);
		if (reference != null) {
			result.setMethod(reference);
		}
		return result;
	}

	/**
	 * Creates the builder that a reference in element form is read into.
	 *
	 * @param implementedType
	 *        The implemented interface, see {@link Config#getImplementedType()}.
	 * @return The builder with the given implemented type.
	 */
	public static ConfigBuilder newBuilder(Type implementedType) {
		ConfigBuilder result = TypedConfiguration.createConfigBuilder(Config.class);
		result.update(result.descriptor().getProperty(WithImplementedType.IMPLEMENTED_TYPE), implementedType);
		return result;
	}

	/**
	 * Resolves the given reference to the static method implementing the given interface.
	 *
	 * @param implementedType
	 *        The implemented interface, possibly parameterized.
	 * @param reference
	 *        The reference, see {@link Config#getMethod()}.
	 * @return The referenced method together with the method it implements.
	 * @throws ConfigurationException
	 *         If the given type is no functional interface, the reference is malformed, its class
	 *         does not exist, or it has not exactly one matching method.
	 */
	public static Target resolve(Type implementedType, String reference) throws ConfigurationException {
		String text = reference == null ? "" : reference.trim();
		Class<?> implementedInterface = JavaTypeUtil.getRawClass(implementedType);
		List<Method> abstractMethods = implementedInterface.isInterface()
			? JavaTypeUtil.getAbstractMethods(implementedInterface) : List.of();
		if (abstractMethods.size() != 1) {
			throw error(I18NConstants.ERROR_NO_FUNCTIONAL_INTERFACE__TYPE_REFERENCE
				.fill(JavaTypeUtil.toTypeName(implementedType), text), text);
		}
		Method implemented = abstractMethods.get(0);

		int separator = text.indexOf(SEPARATOR);
		String className = separator < 0 ? "" : text.substring(0, separator);
		String methodName = text.substring(separator + 1);
		if (!ScriptImplementations.isClassName(className) || !isIdentifier(methodName)) {
			throw error(I18NConstants.ERROR_INVALID_METHOD_REFERENCE__REFERENCE.fill(text), text);
		}
		Class<?> owner;
		try {
			owner = Class.forName(className, false, MethodReference.class.getClassLoader());
		} catch (ClassNotFoundException | LinkageError ex) {
			throw new ConfigurationException(
				I18NConstants.ERROR_METHOD_REFERENCE_CLASS_NOT_FOUND__CLASS_REFERENCE.fill(className, text),
				Config.METHOD, text, ex);
		}

		Class<?>[] argumentTypes = argumentTypes(implementedType, implemented);
		Class<?> resultType = functionType(implementedType, implemented.getGenericReturnType());
		List<Method> matches = new ArrayList<>();
		List<MethodHandle> handles = new ArrayList<>();
		for (Method candidate : owner.getMethods()) {
			if (!candidate.getName().equals(methodName) || candidate.isSynthetic() || candidate.isBridge()
				|| !Modifier.isStatic(candidate.getModifiers())
				|| !matches(candidate, argumentTypes, resultType)) {
				continue;
			}
			try {
				handles.add(MethodHandles.publicLookup().unreflect(candidate));
			} catch (IllegalAccessException ex) {
				// Not accessible, e.g. a method of a class that is not public.
				continue;
			}
			matches.add(candidate);
		}
		if (matches.size() == 1) {
			return new Target(implementedInterface, implemented, matches.get(0),
				JavaTypeUtil.getResolvedSignature(implementedInterface, implemented), handles.get(0));
		}
		String signature = signature(methodName, argumentTypes, resultType);
		if (!matches.isEmpty()) {
			throw error(I18NConstants.ERROR_AMBIGUOUS_METHOD__CLASS_METHOD_SIGNATURE_CANDIDATES.fill(owner.getName(),
				text, signature, describe(matches)), text);
		}
		List<Method> sameName = new ArrayList<>();
		for (Method declared : owner.getDeclaredMethods()) {
			if (declared.getName().equals(methodName) && !declared.isSynthetic() && !declared.isBridge()) {
				sameName.add(declared);
			}
		}
		if (sameName.isEmpty()) {
			throw error(I18NConstants.ERROR_NO_SUCH_METHOD__CLASS_METHOD_SIGNATURE.fill(owner.getName(), methodName,
				signature), text);
		}
		throw error(I18NConstants.ERROR_NO_MATCHING_METHOD__CLASS_METHOD_SIGNATURE_METHODS.fill(owner.getName(),
			methodName, signature, describe(sameName)), text);
	}

	private static ConfigurationException error(ResKey problem, String reference) {
		return new ConfigurationException(problem, Config.METHOD, reference);
	}

	/**
	 * The types of the arguments the given method of the given interface is called with.
	 */
	private static Class<?>[] argumentTypes(Type implementedType, Method implemented) {
		Type[] parameterTypes = implemented.getGenericParameterTypes();
		Class<?>[] result = new Class<?>[parameterTypes.length];
		for (int n = 0; n < parameterTypes.length; n++) {
			result[n] = functionType(implementedType, parameterTypes[n]);
		}
		return result;
	}

	/**
	 * The erasure of the given parameter or return type of the method of the given interface.
	 *
	 * <p>
	 * A wildcard type argument of the implemented type stands for its lower bound, if it has one,
	 * otherwise for its upper bound, as in the function type of a wildcard-parameterized functional
	 * interface in Java.
	 * </p>
	 */
	private static Class<?> functionType(Type implementedType, Type type) {
		Type resolved = JavaTypeUtil.resolve(implementedType, type);
		if (resolved instanceof WildcardType wildcard && wildcard.getLowerBounds().length > 0) {
			resolved = wildcard.getLowerBounds()[0];
		}
		return JavaTypeUtil.getRawClass(resolved);
	}

	private static boolean matches(Method candidate, Class<?>[] argumentTypes, Class<?> resultType) {
		Class<?>[] parameterTypes = candidate.getParameterTypes();
		if (parameterTypes.length != argumentTypes.length) {
			return false;
		}
		for (int n = 0; n < parameterTypes.length; n++) {
			if (!isAssignable(parameterTypes[n], argumentTypes[n])) {
				return false;
			}
		}
		if (resultType == void.class) {
			return true;
		}
		Class<?> returnType = candidate.getReturnType();
		return returnType != void.class && isAssignable(resultType, returnType);
	}

	/**
	 * Whether a value of the given source type can be used as a value of the given target type, a
	 * primitive type being interchangeable with its wrapper type.
	 */
	private static boolean isAssignable(Class<?> target, Class<?> source) {
		return Primitives.wrap(target).isAssignableFrom(Primitives.wrap(source));
	}

	private static String signature(String name, Class<?>[] parameterTypes, Class<?> resultType) {
		StringBuilder result = new StringBuilder();
		result.append("static ");
		result.append(JavaTypeUtil.toTypeName(resultType));
		result.append(' ');
		result.append(name);
		result.append('(');
		for (int n = 0; n < parameterTypes.length; n++) {
			if (n > 0) {
				result.append(", ");
			}
			result.append(JavaTypeUtil.toTypeName(parameterTypes[n]));
		}
		result.append(')');
		return result.toString();
	}

	private static String describe(List<Method> methods) {
		return methods.stream().map(MethodReference::describe).collect(Collectors.joining("; "));
	}

	private static String describe(Method method) {
		String modifiers = Modifier.toString(method.getModifiers() & (Modifier.PUBLIC | Modifier.PROTECTED
			| Modifier.PRIVATE | Modifier.STATIC));
		String signature = signature(method.getName(), method.getParameterTypes(), method.getReturnType())
			.substring("static ".length());
		return modifiers.isEmpty() ? signature : modifiers + ' ' + signature;
	}

	/**
	 * A resolved {@link MethodReference}.
	 */
	public static final class Target {

		private final Class<?> _implementedInterface;

		private final Method _implemented;

		private final Method _method;

		private final List<Object> _signature;

		private final MethodHandle _call;

		Target(Class<?> implementedInterface, Method implemented, Method method, List<Object> signature,
				MethodHandle handle) {
			_implementedInterface = implementedInterface;
			_implemented = implemented;
			_method = method;
			_signature = signature;
			int arity = method.getParameterCount();
			_call = handle.asFixedArity().asType(MethodType.genericMethodType(arity))
				.asSpreader(Object[].class, arity);
		}

		/**
		 * The implemented interface.
		 */
		public Class<?> getImplementedInterface() {
			return _implementedInterface;
		}

		/**
		 * The abstract method of {@link #getImplementedInterface()} that is implemented.
		 */
		public Method getImplemented() {
			return _implemented;
		}

		/**
		 * The referenced static method.
		 */
		public Method getMethod() {
			return _method;
		}

		/**
		 * Whether the given method of the implemented interface (or of one of its super interfaces)
		 * is the implemented method.
		 */
		boolean implementsMethod(Method called) {
			return JavaTypeUtil.getResolvedSignature(_implementedInterface, called).equals(_signature);
		}

		/**
		 * Calls the referenced method.
		 *
		 * @param args
		 *        The arguments of the call of the implemented method, <code>null</code> for none.
		 * @return The result of the method, <code>null</code> for a method without result.
		 * @throws Throwable
		 *         The failure of the method.
		 */
		public Object call(Object[] args) throws Throwable {
			return (Object) _call.invokeExact(args == null ? NO_ARGUMENTS : args);
		}

		/**
		 * The reference in the form of {@link Config#getMethod()}.
		 */
		@Override
		public String toString() {
			return _method.getDeclaringClass().getName() + SEPARATOR + _method.getName();
		}

	}

	/**
	 * {@link ImplementationHandler} delegating the implemented method to the referenced method.
	 */
	private static final class Handler extends ImplementationHandler {

		private final Target _target;

		Handler(Config<?> config, Target target) {
			super(config, target.getImplementedInterface());
			_target = target;
		}

		@Override
		protected MethodImplementation lookup(Method method) {
			if (!_target.implementsMethod(method)) {
				return null;
			}
			boolean dropResult = method.getReturnType() == void.class;
			return (called, args) -> {
				Object result = _target.call(args);
				return dropResult ? null : result;
			};
		}

		@Override
		protected boolean isEqual(Object proxy, Object other) {
			if (proxy == other) {
				return true;
			}
			return handlerOf(other) instanceof Handler handler
				&& handler.getImplementedInterface() == getImplementedInterface()
				&& handler._target.getMethod().equals(_target.getMethod());
		}

		@Override
		protected int hashCode(Object proxy) {
			return Objects.hash(getImplementedInterface(), _target.getMethod());
		}

		@Override
		public String toString() {
			return _target.toString();
		}

	}

}
