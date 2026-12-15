/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

import java.lang.reflect.Type;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyDescriptorImpl;
import com.top_logic.basic.config.TypedConfiguration;

/**
 * Format of a {@link PolymorphicConfiguration} property that is implemented either by a Java class,
 * by a static Java method, or by a script.
 *
 * <p>
 * A {@link ScriptImplementations#isClassName(CharSequence) class name} is read into the
 * configuration of that implementation class, a {@link MethodReference#isReference(CharSequence)
 * method reference} into a {@link MethodReference}, any other text is a script that the
 * {@link ScriptImplementationProvider} parses. Only method references and script configurations are
 * written in text form, configurations of Java implementation classes are written as elements.
 * </p>
 *
 * <p>
 * The {@link #getSpecification(Object) text} of a value that is neither a method reference nor a
 * script is the name of its implementation class: the configured class of a configuration of a
 * Java implementation, the class of an instance that was not created from a configuration. An
 * editor showing the property as text displays this name.
 * </p>
 *
 * <p>
 * The format is not declared but created for each property implementing a functional interface that
 * {@link ScriptImplementations#acceptsScript(PropertyDescriptor) accepts scripts} or
 * {@link ScriptImplementations#acceptsMethodReference(PropertyDescriptor) method references}, see
 * {@link PropertyDescriptorImpl}.
 * </p>
 *
 * <p>
 * The value of an {@link PropertyDescriptor#isInstanceValued() instance-valued} property is the
 * instance created from the configuration. The format reads the configuration, which is
 * instantiated when the owning configuration is created, and writes the
 * {@link ConfiguredInstance#getConfig() configuration} of an instance.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@FrameworkInternal
public final class ScriptImplementationFormat extends AbstractConfigurationValueProvider<Object> {

	private final PropertyDescriptor _property;

	private final ScriptImplementationProvider _provider;

	/**
	 * Creates a {@link ScriptImplementationFormat}.
	 *
	 * @param property
	 *        The property whose values are parsed.
	 * @param provider
	 *        The provider that {@link ScriptImplementationProvider#supports(PropertyDescriptor)
	 *        supports} the given property, <code>null</code> for a property that accepts no script.
	 */
	public ScriptImplementationFormat(PropertyDescriptor property, ScriptImplementationProvider provider) {
		super(PolymorphicConfiguration.class);
		_property = property;
		_provider = provider;
	}

	/**
	 * Whether the given configuration text is not handled by a {@link ScriptImplementationFormat}
	 * but by the implementation class handling of the configuration reader.
	 *
	 * @param format
	 *        The format of a property.
	 * @param text
	 *        The configured text.
	 * @return Whether the given format is a {@link ScriptImplementationFormat} and the given text
	 *         is empty or a class name.
	 */
	public static boolean isImplementationClass(ConfigurationValueProvider<?> format, CharSequence text) {
		return format instanceof ScriptImplementationFormat
			&& (text.toString().trim().isEmpty() || ScriptImplementations.isClassName(text));
	}

	@Override
	protected Object getValueNonEmpty(String propertyName, CharSequence propertyValue)
			throws ConfigurationException {
		if (ScriptImplementations.isClassName(propertyValue)) {
			return javaImplementation(propertyValue.toString().trim());
		}
		if (MethodReference.isReference(propertyValue)) {
			return methodReference(propertyValue.toString().trim());
		}
		if (_provider == null) {
			String scriptExclusion = ScriptImplementations.getScriptExclusionHint(_property);
			if (scriptExclusion != null) {
				throw new ConfigurationException(scriptExclusion + ".", propertyName, propertyValue);
			}
			// Reports the text as invalid class name.
			return javaImplementation(propertyValue.toString().trim());
		}
		return _provider.parse(_property, propertyValue);
	}

	/**
	 * Creates the configuration of the given method reference, which is resolved to report an
	 * invalid reference where it is configured.
	 */
	private PolymorphicConfiguration<?> methodReference(String reference)
			throws ConfigurationException {
		ScriptImplementations.checkMethodReferenceAccepted(_property, reference);
		Type implementedType = ScriptImplementations.getImplementedType(_property);
		MethodReference.resolve(implementedType, reference);
		return MethodReference.newConfig(implementedType, reference);
	}

	private PolymorphicConfiguration<?> javaImplementation(String className) throws ConfigurationException {
		ConfigurationDescriptor expectedDescriptor = _property.getValueDescriptor();
		PropertyDescriptor classProperty =
			expectedDescriptor.getProperty(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME);
		Class<?> implementationClass =
			(Class<?>) classProperty.getValueProvider().getValue(classProperty.getPropertyName(), className);
		return TypedConfiguration.createConfigItemForImplementationClass(implementationClass, expectedDescriptor,
			_property);
	}

	@Override
	public boolean isLegalValue(Object value) {
		PolymorphicConfiguration<?> config = config(value);
		if (config == null) {
			return false;
		}
		return ScriptImplementations.isMethodReference(_property, config)
			|| (_provider != null && _provider.isScript(config));
	}

	@Override
	protected String getSpecificationNonNull(Object value) {
		PolymorphicConfiguration<?> config = config(value);
		if (config == null) {
			return value.getClass().getName();
		}
		if (ScriptImplementations.isMethodReference(_property, config)) {
			String reference = ((MethodReference.Config<?>) config).getMethod();
			return reference == null ? "" : reference;
		}
		if (_provider != null && _provider.isScript(config)) {
			return _provider.getSpecification(config);
		}
		Class<?> implementationClass = config.getImplementationClass();
		return implementationClass == null ? "" : implementationClass.getName();
	}

	/**
	 * The configuration of the given value: the value itself, or the configuration of an instance
	 * of an {@link PropertyDescriptor#isInstanceValued() instance-valued} property.
	 *
	 * @return The configuration, or <code>null</code>, if the given value has no
	 *         {@link PolymorphicConfiguration}.
	 */
	private static PolymorphicConfiguration<?> config(Object value) {
		Object config = value instanceof ConfiguredInstance<?> instance ? instance.getConfig() : value;
		return config instanceof PolymorphicConfiguration<?> polymorphic ? polymorphic : null;
	}

	@Override
	public String toString() {
		return getClass().getSimpleName() + "(" + _property + ")";
	}

}
