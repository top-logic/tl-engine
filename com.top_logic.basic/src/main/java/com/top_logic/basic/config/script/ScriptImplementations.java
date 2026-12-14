/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.config.ConfigBuilder;
import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultConfigConstructorScheme;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyDescriptorImpl;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.JavaTypeUtil;

/**
 * Access to the {@link ScriptImplementationProvider} and to the decisions the configuration
 * framework bases on it.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class ScriptImplementations {

	/**
	 * Separator of the segments of a qualified class name.
	 */
	private static final char PACKAGE_SEPARATOR = '.';

	/**
	 * Character that a class name segment does not start with, although Java allows it.
	 *
	 * <p>
	 * Scripts refer to variables with this prefix, so that a variable access with a property name
	 * is not mistaken as class name.
	 * </p>
	 */
	private static final char SCRIPT_VARIABLE_PREFIX = '$';

	private static volatile ScriptImplementationProvider _installed;

	/**
	 * Lazy holder of the provider found through the {@link ServiceLoader}.
	 */
	private static final class Holder {
		static final ScriptImplementationProvider PROVIDER = lookup(ScriptImplementations.class.getClassLoader());
	}

	private ScriptImplementations() {
		// Utility class.
	}

	/**
	 * The {@link ScriptImplementationProvider} of the application.
	 *
	 * @return The provider registered through the {@link ServiceLoader} mechanism, or the one set
	 *         with {@link #installProvider(ScriptImplementationProvider)}, or <code>null</code>, if
	 *         there is none.
	 */
	public static ScriptImplementationProvider getProvider() {
		ScriptImplementationProvider installed = _installed;
		if (installed != null) {
			return installed;
		}
		return Holder.PROVIDER;
	}

	/**
	 * Looks up the {@link ScriptImplementationProvider} registered through the
	 * {@link ServiceLoader} mechanism.
	 *
	 * @param classLoader
	 *        The class loader to search service registrations in.
	 * @return The registered provider, or <code>null</code>, if there is none.
	 * @throws IllegalStateException
	 *         If more than one provider is registered.
	 */
	public static ScriptImplementationProvider lookup(ClassLoader classLoader) {
		Iterator<ScriptImplementationProvider> providers =
			ServiceLoader.load(ScriptImplementationProvider.class, classLoader).iterator();
		if (!providers.hasNext()) {
			return null;
		}
		ScriptImplementationProvider result = providers.next();
		if (providers.hasNext()) {
			List<String> names = new ArrayList<>();
			names.add(result.getClass().getName());
			while (providers.hasNext()) {
				names.add(providers.next().getClass().getName());
			}
			throw new IllegalStateException(
				"At most one " + ScriptImplementationProvider.class.getName() + " may be registered, found: " + names);
		}
		return result;
	}

	/**
	 * Installs a provider that takes precedence over the one found by the {@link ServiceLoader}.
	 *
	 * <p>
	 * Only {@link ConfigurationDescriptor}s that are created afterwards are affected, since a
	 * descriptor decides about script implementations of its properties when it is built.
	 * </p>
	 *
	 * @param provider
	 *        The provider to use, or <code>null</code> to use the one found by the
	 *        {@link ServiceLoader} again.
	 * @return The provider installed before, or <code>null</code>, if there was none.
	 */
	@FrameworkInternal
	public static ScriptImplementationProvider installProvider(ScriptImplementationProvider provider) {
		ScriptImplementationProvider before = _installed;
		_installed = provider;
		return before;
	}

	/**
	 * Whether the given property accepts script implementations.
	 *
	 * @param property
	 *        The property to check, may be <code>null</code>.
	 * @return Whether the {@link #getProvider() provider} {@link ScriptImplementationProvider#supports(PropertyDescriptor)
	 *         supports} the given property.
	 */
	public static boolean acceptsScript(PropertyDescriptor property) {
		return property instanceof PropertyDescriptorImpl && ((PropertyDescriptorImpl) property).acceptsScript();
	}

	/**
	 * Whether the given property accepts a {@link MethodReference} as value.
	 *
	 * <p>
	 * This is the case for a property whose values (or entries) are plain
	 * {@link PolymorphicConfiguration}s of a functional interface, or instances created from them,
	 * whether or not there is a {@link #getProvider() provider} and whether or not the property
	 * {@link #acceptsScript(PropertyDescriptor) accepts scripts}.
	 * </p>
	 *
	 * @param property
	 *        The property to check, may be <code>null</code>.
	 * @return Whether a static method can be configured as implementation of the given property.
	 */
	public static boolean acceptsMethodReference(PropertyDescriptor property) {
		return property instanceof PropertyDescriptorImpl
			&& ((PropertyDescriptorImpl) property).acceptsMethodReference();
	}

	/**
	 * Reports a {@link MethodReference#isReference(CharSequence) method reference} configured for a
	 * property that accepts none.
	 *
	 * @param property
	 *        The property whose value is read.
	 * @param text
	 *        The configured text.
	 * @throws ConfigurationException
	 *         If the given text is a method reference and the given property does not
	 *         {@link #acceptsMethodReference(PropertyDescriptor) accept method references}.
	 */
	public static void checkMethodReferenceAccepted(PropertyDescriptor property, CharSequence text)
			throws ConfigurationException {
		if (MethodReference.isReference(text) && !acceptsMethodReference(property)) {
			String reference = text.toString().trim();
			throw new ConfigurationException(I18NConstants.ERROR_NO_METHOD_REFERENCE_ACCEPTED__PROPERTY_REFERENCE
				.fill(property.getPropertyName(), reference), property.getPropertyName(), reference);
		}
	}

	/**
	 * Whether the implementation of the given property is chosen among Java implementation classes
	 * and other kinds of implementations (a script, a {@link MethodReference}).
	 *
	 * @param property
	 *        The property to check, may be <code>null</code>.
	 * @return Whether the property {@link #acceptsScript(PropertyDescriptor) accepts scripts} or
	 *         {@link #acceptsMethodReference(PropertyDescriptor) method references}.
	 */
	public static boolean hasImplementationChoice(PropertyDescriptor property) {
		return acceptsScript(property) || acceptsMethodReference(property);
	}

	/**
	 * The interface implemented by a value of the given property, with the type arguments the
	 * property gives.
	 *
	 * @param property
	 *        A property whose values are polymorphic configurations of an interface, or instances
	 *        created from them.
	 * @return The {@link ConfigUtil#getGenericInstanceType(PropertyDescriptor) generic instance
	 *         type} of the property (the type argument of {@link PolymorphicConfiguration} in the
	 *         generic type of the property or of its entries, or the generic type of an
	 *         instance-valued property), without wildcard and type variables, see
	 *         {@link WithImplementedType#getImplementedType()}.
	 */
	public static Type getImplementedType(PropertyDescriptor property) {
		Type type = JavaTypeUtil.upperBound(ConfigUtil.getGenericInstanceType(property));
		type = JavaTypeUtil.eraseTypeVariables(type);
		if (!JavaTypeUtil.getRawClass(type).isInterface()) {
			return property.getInstanceType();
		}
		return type;
	}

	/**
	 * Whether the given interface may be implemented by a script.
	 *
	 * @param type
	 *        The interface to check.
	 * @return <code>false</code>, if the given interface or one of its super interfaces is
	 *         annotated {@link NoScriptImplementation}.
	 */
	public static boolean isScriptImplementable(Class<?> type) {
		return getScriptExclusion(type) == null;
	}

	/**
	 * The interface that excludes the given interface from being implemented by a script.
	 *
	 * @param type
	 *        The interface to check.
	 * @return The given interface or the super interface of it that is annotated
	 *         {@link NoScriptImplementation}, <code>null</code> if there is none.
	 */
	public static Class<?> getScriptExclusion(Class<?> type) {
		if (type.isAnnotationPresent(NoScriptImplementation.class)) {
			return type;
		}
		for (Class<?> superInterface : type.getInterfaces()) {
			Class<?> exclusion = getScriptExclusion(superInterface);
			if (exclusion != null) {
				return exclusion;
			}
		}
		return null;
	}

	/**
	 * The explanation to add to the error reported for a value of the given property that is no
	 * valid Java implementation, if a script is not an option for the property.
	 *
	 * @param property
	 *        The property whose value is read, may be <code>null</code>.
	 * @return The explanation, <code>null</code> if neither the property nor its interface is
	 *         excluded from being implemented by a script. It names a static method as the other
	 *         Java implementation, if the property
	 *         {@link #acceptsMethodReference(PropertyDescriptor) accepts method references}.
	 *
	 * @see NoScriptImplementation
	 */
	public static String getScriptExclusionHint(PropertyDescriptor property) {
		if (property == null) {
			return null;
		}
		Class<?> instanceType = property.getInstanceType();
		if (instanceType == null || !instanceType.isInterface()) {
			return null;
		}
		StringBuilder result = new StringBuilder();
		result.append("Property '");
		result.append(property.getPropertyName());
		result.append("' accepts no script, only an implementation class");
		if (acceptsMethodReference(property)) {
			result.append(" or a static method");
		}
		if (property.getAnnotation(NoScriptImplementation.class) != null) {
			return result.toString();
		}
		Class<?> exclusion = getScriptExclusion(instanceType);
		if (exclusion == null) {
			return null;
		}
		result.append(": the interface '");
		result.append(instanceType.getName());
		result.append("' cannot be implemented by a script");
		if (exclusion != instanceType) {
			result.append(" (it extends '");
			result.append(exclusion.getName());
			result.append("')");
		}
		return result.toString();
	}

	/**
	 * The configuration type of a single value of the given property.
	 *
	 * <p>
	 * A script configuration for the given property must be an instance of this type: the
	 * {@link PropertyDescriptor#getType() type} of a {@link PropertyKind#ITEM} property, the
	 * {@link PropertyDescriptor#getElementType() element type} of a {@link PropertyKind#LIST} or
	 * {@link PropertyKind#ARRAY} property, and {@link PolymorphicConfiguration} for a property
	 * whose values are {@link PropertyDescriptor#isInstanceValued() instances}, since those are
	 * created from a {@link PolymorphicConfiguration}.
	 * </p>
	 *
	 * @param property
	 *        A property whose values are polymorphic configurations or instances created from
	 *        them.
	 * @return The configuration type of a value of the property.
	 */
	public static Class<?> getValueConfigType(PropertyDescriptor property) {
		if (property.isInstanceValued()) {
			return PolymorphicConfiguration.class;
		}
		return property.getElementType();
	}

	/**
	 * Creates the builder for a script implementation of the given property configured in element
	 * form, i.e. by an element (or JSON object) without implementation class.
	 *
	 * @param property
	 *        The property whose value is read, may be <code>null</code>.
	 * @param defaultDescriptor
	 *        The descriptor that an element without implementation class is read into, if it is
	 *        no script implementation.
	 * @return The builder created by the {@link ScriptImplementationProvider}, or
	 *         <code>null</code>, if the given property does not accept scripts in element form, or
	 *         has a concrete default implementation class that the element configures.
	 * @throws ConfigurationException
	 *         If creating the builder fails, e.g. because the implemented interface cannot be
	 *         implemented by a script.
	 *
	 * @see ScriptImplementationProvider#createScriptBuilder(PropertyDescriptor)
	 */
	public static ConfigBuilder createScriptBuilder(PropertyDescriptor property,
			ConfigurationDescriptor defaultDescriptor) throws ConfigurationException {
		if (!acceptsScript(property)) {
			return null;
		}
		PropertyDescriptor classProperty = defaultDescriptor.getProperty(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME);
		if (classProperty == null) {
			return null;
		}
		Class<?> implementationClass = (Class<?>) classProperty.getDefaultValue();
		if (implementationClass != null && !implementationClass.isInterface()
			&& DefaultConfigConstructorScheme.getFactory(implementationClass).isConcrete()) {
			return null;
		}
		return getProvider().createScriptBuilder(property);
	}

	/**
	 * Creates the builder for a {@link MethodReference} of the given property configured in element
	 * form, i.e. by an element (or JSON object) without implementation class that gives a
	 * {@link MethodReference.Config#METHOD method}.
	 *
	 * @param property
	 *        The property whose value is read, may be <code>null</code>.
	 * @param defaultDescriptor
	 *        The descriptor that an element without implementation class is read into, if it is
	 *        neither a script implementation nor a method reference.
	 * @return The builder of the method reference, or <code>null</code>, if the given property does
	 *         not {@link #acceptsMethodReference(PropertyDescriptor) accept method references}, or
	 *         the configuration such an element is read into otherwise (the
	 *         {@link #createScriptBuilder(PropertyDescriptor, ConfigurationDescriptor) script
	 *         configuration} or the configuration of the default implementation class) has a
	 *         property {@link MethodReference.Config#METHOD} itself.
	 */
	public static ConfigBuilder createMethodBuilder(PropertyDescriptor property,
			ConfigurationDescriptor defaultDescriptor) {
		if (!acceptsMethodReference(property)) {
			return null;
		}
		try {
			ConfigBuilder scriptBuilder = createScriptBuilder(property, defaultDescriptor);
			ConfigurationDescriptor other =
				scriptBuilder != null ? scriptBuilder.descriptor() : defaultImplementationDescriptor(defaultDescriptor);
			if (other.getProperty(MethodReference.Config.METHOD) != null) {
				return null;
			}
		} catch (ConfigurationException ex) {
			// Neither a script nor a default implementation is an option.
		}
		return MethodReference.newBuilder(getImplementedType(property));
	}

	/**
	 * The descriptor an element without implementation class is read into, see
	 * {@link #createMethodBuilder(PropertyDescriptor, ConfigurationDescriptor)}.
	 */
	private static ConfigurationDescriptor defaultImplementationDescriptor(ConfigurationDescriptor defaultDescriptor)
			throws ConfigurationException {
		PropertyDescriptor classProperty =
			defaultDescriptor.getProperty(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME);
		Class<?> implementationClass = classProperty == null ? null : (Class<?>) classProperty.getDefaultValue();
		if (implementationClass == null) {
			return defaultDescriptor;
		}
		Class<?> configInterface =
			DefaultConfigConstructorScheme.getFactory(implementationClass).getConfigurationInterface();
		if (configInterface.isAssignableFrom(defaultDescriptor.getConfigurationInterface())) {
			return defaultDescriptor;
		}
		return TypedConfiguration.getConfigurationDescriptor(configInterface);
	}

	/**
	 * Creates a new {@link MethodReference} for the given property, as starting point for editing.
	 *
	 * @param property
	 *        The property to create a value for, may be <code>null</code>.
	 * @return The configuration without reference, or <code>null</code>, if the given property does
	 *         not {@link #acceptsMethodReference(PropertyDescriptor) accept method references}.
	 */
	public static MethodReference.Config<?> createMethodConfig(PropertyDescriptor property) {
		if (!acceptsMethodReference(property)) {
			return null;
		}
		return MethodReference.newConfig(getImplementedType(property), null);
	}

	/**
	 * Whether the given value is a {@link MethodReference} that is fully described by its
	 * {@link MethodReference.Config#getMethod() reference} when configured for the given property.
	 *
	 * @param property
	 *        The property holding the value.
	 * @param value
	 *        A value of the property.
	 * @return Whether the given value is the configuration that reading its reference in text form
	 *         for the given property creates.
	 */
	public static boolean isMethodReference(PropertyDescriptor property, Object value) {
		return acceptsMethodReference(property) && value instanceof MethodReference.Config<?> config
			&& config.descriptor().getConfigurationInterface() == MethodReference.Config.class
			&& config.getImplementationClass() == MethodReference.class
			&& getImplementedType(property).equals(config.getImplementedType());
	}

	/**
	 * The method of the implemented interface that the given property of the given script
	 * configuration implements.
	 *
	 * @param script
	 *        A configuration item.
	 * @param property
	 *        A property of the given configuration item.
	 * @return The implemented method, or <code>null</code>, if there is no
	 *         {@link ScriptImplementationProvider}, or the given property is no script of a method
	 *         of a script configuration.
	 *
	 * @see ScriptImplementationProvider#getImplementedMethod(ConfigurationItem, PropertyDescriptor)
	 */
	public static Method getImplementedMethod(ConfigurationItem script, PropertyDescriptor property) {
		ScriptImplementationProvider provider = getProvider();
		if (provider == null) {
			return null;
		}
		return provider.getImplementedMethod(script, property);
	}

	/**
	 * Creates a new script implementation for the given property, as starting point for editing.
	 *
	 * @param property
	 *        The property to create a value for, may be <code>null</code>.
	 * @return The script configuration created by the {@link ScriptImplementationProvider}, or
	 *         <code>null</code>, if the given property does not {@link #acceptsScript(PropertyDescriptor)
	 *         accept scripts}.
	 * @throws ConfigurationException
	 *         If the interface of the given property cannot be implemented by a script.
	 *
	 * @see ScriptImplementationProvider#createScriptConfig(PropertyDescriptor)
	 */
	public static PolymorphicConfiguration<?> createScriptConfig(PropertyDescriptor property)
			throws ConfigurationException {
		if (!acceptsScript(property)) {
			return null;
		}
		return getProvider().createScriptConfig(property);
	}

	/**
	 * Whether the given value of the given property is written as element without implementation
	 * class and without configuration interface annotation.
	 *
	 * <p>
	 * This is the case, if reading such an element creates a configuration of the same type with
	 * the same implementation class, i.e. if the value has the descriptor of the
	 * {@link #createScriptBuilder(PropertyDescriptor, ConfigurationDescriptor) script builder} of
	 * the property, its implementation class is the default of that descriptor, and it has the
	 * values the provider sets in the builder.
	 * </p>
	 *
	 * @param property
	 *        The property whose value is written.
	 * @param value
	 *        The value to write.
	 * @return Whether the type of the given value is implied by the property.
	 */
	public static boolean isImpliedScriptElement(PropertyDescriptor property, ConfigurationItem value) {
		return getImpliedScriptProperties(property, value) != null;
	}

	/**
	 * The properties of the given value of the given property that are not written, because the
	 * reader derives their values from the property.
	 *
	 * @param property
	 *        The property whose value is written.
	 * @param value
	 *        The value to write.
	 * @return The names of the properties the
	 *         {@link #createScriptBuilder(PropertyDescriptor, ConfigurationDescriptor) script
	 *         builder} of the property sets. <code>null</code>, if the type of the given value is
	 *         not {@link #isImpliedScriptElement(PropertyDescriptor, ConfigurationItem) implied by
	 *         the property}.
	 */
	public static Set<String> getImpliedScriptProperties(PropertyDescriptor property, ConfigurationItem value) {
		if (!(value instanceof PolymorphicConfiguration<?>)) {
			return null;
		}
		if (value instanceof MethodReference.Config<?>) {
			return impliedProperties(createMethodBuilder(property, property.getDefaultDescriptor()), value);
		}
		if (!acceptsScript(property)) {
			return null;
		}
		ConfigBuilder builder;
		try {
			builder = createScriptBuilder(property, property.getDefaultDescriptor());
		} catch (ConfigurationException ex) {
			return null;
		}
		return impliedProperties(builder, value);
	}

	/**
	 * The properties the given builder sets, if the given value has the type and the values of the
	 * builder, <code>null</code> otherwise.
	 */
	private static Set<String> impliedProperties(ConfigBuilder builder, ConfigurationItem value) {
		if (builder == null) {
			return null;
		}
		ConfigurationDescriptor descriptor = value.descriptor();
		if (builder.descriptor() != descriptor) {
			return null;
		}
		Set<String> result = new HashSet<>();
		for (PropertyDescriptor builderProperty : descriptor.getProperties()) {
			if (builder.valueSet(builderProperty)) {
				if (!Objects.equals(builder.value(builderProperty), value.value(builderProperty))) {
					return null;
				}
				result.add(builderProperty.getPropertyName());
			}
		}
		PropertyDescriptor classProperty = descriptor.getProperty(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME);
		if (!Objects.equals(value.value(classProperty), classProperty.getDefaultValue())) {
			return null;
		}
		return result;
	}

	/**
	 * Whether the given configuration text is the qualified name of an implementation class.
	 *
	 * <p>
	 * A class name consists of at least two Java identifiers separated by dots, the last of them
	 * possibly naming a nested class with <code>$</code>, e.g. <code>a.b.C</code> or
	 * <code>a.b.C$D</code>. A segment does not start with <code>$</code>. Surrounding white space
	 * is ignored. A class name followed by <code>#</code> and a method name is a
	 * {@link MethodReference#isReference(CharSequence) method reference}. All other texts of a
	 * property that {@link #acceptsScript(PropertyDescriptor) accepts scripts} are script sources.
	 * </p>
	 *
	 * @param text
	 *        The configured text.
	 * @return Whether the text names a class.
	 */
	public static boolean isClassName(CharSequence text) {
		String name = text.toString().trim();
		int length = name.length();
		int segments = 0;
		int start = 0;
		while (start <= length) {
			int end = name.indexOf(PACKAGE_SEPARATOR, start);
			if (end < 0) {
				end = length;
			}
			if (!isClassNameSegment(name, start, end)) {
				return false;
			}
			segments++;
			start = end + 1;
		}
		return segments > 1;
	}

	private static boolean isClassNameSegment(String name, int start, int end) {
		if (start >= end) {
			return false;
		}
		char first = name.charAt(start);
		if (first == SCRIPT_VARIABLE_PREFIX || !Character.isJavaIdentifierStart(first)) {
			return false;
		}
		for (int n = start + 1; n < end; n++) {
			if (!Character.isJavaIdentifierPart(name.charAt(n))) {
				return false;
			}
		}
		return true;
	}

}
