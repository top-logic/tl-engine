/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.script.MethodReference;
import com.top_logic.basic.config.script.ScriptImplementationProvider;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.utility.DefaultListOptionModel;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.layout.form.values.edit.OptionMapping;

/**
 * {@link OptionMapping} for a property whose options are implementation classes, and that also
 * accepts a script or a static method as implementation.
 *
 * <p>
 * For a property that {@link ScriptImplementations#acceptsScript(PropertyDescriptor) accepts
 * scripts}, the options contain the {@link #getScriptOption() script option} besides the Java
 * implementation classes. For a property that
 * {@link ScriptImplementations#acceptsMethodReference(PropertyDescriptor) accepts method
 * references}, they contain the {@link #getMethodOption() method option}. Like a Java
 * implementation, each of these options is a class: the
 * {@link PolymorphicConfiguration#getImplementationClass() implementation class} of the script
 * configurations of the property, and {@link MethodReference}. It is therefore ordered and
 * identified like a Java implementation class, and a value maps back to it through its
 * implementation class as in {@link ImplOptionMapping}. Selecting the script option creates an
 * empty script configuration for the property, see
 * {@link ScriptImplementationProvider#createScriptConfig(PropertyDescriptor)}, selecting the method
 * option creates a {@link MethodReference} whose reference is entered afterwards, see
 * {@link ScriptImplementations#createMethodConfig(PropertyDescriptor)}. Selecting a Java
 * implementation class creates a configuration of the property's type, if that is more specific
 * than the configuration interface of the class, see {@link ImplOptionMapping#newConfig(Class, Class)}.
 * </p>
 *
 * @see #forProperty(PropertyDescriptor)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ScriptImplOptionMapping implements OptionMapping {

	private final PropertyDescriptor _property;

	private final Class<?> _scriptOption;

	private final Class<?> _methodOption;

	private ScriptImplOptionMapping(PropertyDescriptor property, Class<?> scriptOption, Class<?> methodOption) {
		_property = property;
		_scriptOption = scriptOption;
		_methodOption = methodOption;
	}

	/**
	 * Creates the {@link ScriptImplOptionMapping} for the given property.
	 *
	 * @param property
	 *        A property whose options are implementation classes.
	 * @return The option mapping for the given property, or <code>null</code>, if the property
	 *         neither {@link ScriptImplementations#acceptsMethodReference(PropertyDescriptor)
	 *         accepts method references}, nor
	 *         {@link ScriptImplementations#acceptsScript(PropertyDescriptor) accepts scripts} that
	 *         implement its interface.
	 */
	public static ScriptImplOptionMapping forProperty(PropertyDescriptor property) {
		Class<?> scriptOption;
		try {
			PolymorphicConfiguration<?> script = ScriptImplementations.createScriptConfig(property);
			scriptOption = script == null ? null : script.getImplementationClass();
		} catch (ConfigurationException ex) {
			// The interface cannot be implemented by a script, there is no script option.
			scriptOption = null;
		}
		Class<?> methodOption =
			ScriptImplementations.acceptsMethodReference(property) ? MethodReference.class : null;
		if (scriptOption == null && methodOption == null) {
			return null;
		}
		return new ScriptImplOptionMapping(property, scriptOption, methodOption);
	}

	/**
	 * The property whose options are mapped.
	 */
	public PropertyDescriptor getProperty() {
		return _property;
	}

	/**
	 * The option that stands for a script implementation of {@link #getProperty()}.
	 *
	 * <p>
	 * The option is the {@link PolymorphicConfiguration#getImplementationClass() implementation
	 * class} of the script configurations of the property.
	 * </p>
	 *
	 * @return The script option, <code>null</code> for a property that accepts no script.
	 */
	public Class<?> getScriptOption() {
		return _scriptOption;
	}

	/**
	 * The option that stands for a static method as implementation of {@link #getProperty()}.
	 *
	 * @return {@link MethodReference}, <code>null</code> for a property that accepts no method
	 *         reference.
	 */
	public Class<?> getMethodOption() {
		return _methodOption;
	}

	/**
	 * The options that are offered in addition to the Java implementation classes: the
	 * {@link #getMethodOption() method option} and the {@link #getScriptOption() script option},
	 * as far as the property accepts them.
	 */
	public List<Class<?>> getAdditionalOptions() {
		List<Class<?>> result = new ArrayList<>(2);
		if (_methodOption != null) {
			result.add(_methodOption);
		}
		if (_scriptOption != null) {
			result.add(_scriptOption);
		}
		return result;
	}

	/**
	 * The label of the {@link #getScriptOption() script option}.
	 *
	 * @see #getOptionLabel(Object)
	 */
	public ResKey getScriptOptionLabel() {
		return ResKey.forClass(_scriptOption);
	}

	/**
	 * The label of one of the {@link #getAdditionalOptions() additional options}.
	 *
	 * <p>
	 * Such an option is a class only technically. For the user, it is the choice of a kind of
	 * implementation, it is therefore labelled with the label of its class (e.g. "TL-Script" or
	 * "Java method") without the class name that labels of Java implementation classes carry.
	 * </p>
	 *
	 * @param option
	 *        An option of the property.
	 * @return The label, <code>null</code>, if the given option is a Java implementation class.
	 */
	public ResKey getOptionLabel(Object option) {
		if (isScriptOption(option) || isMethodOption(option)) {
			return ResKey.forClass((Class<?>) option);
		}
		return null;
	}

	/**
	 * Whether the given option is the {@link #getScriptOption() script option}.
	 */
	public boolean isScriptOption(Object option) {
		return option != null && option == _scriptOption;
	}

	/**
	 * Whether the given option is the {@link #getMethodOption() method option}.
	 */
	public boolean isMethodOption(Object option) {
		return option != null && option == _methodOption;
	}

	/**
	 * Orders options such that the {@link #getAdditionalOptions() additional options} follow the
	 * Java implementation classes: the classes in the given order, then the
	 * {@link #getMethodOption() method option}, then the {@link #getScriptOption() script option}.
	 *
	 * <p>
	 * The additional options are no implementations among others, but other kinds of
	 * implementation. Ordered by label, they would be displayed somewhere among the classes.
	 * </p>
	 *
	 * @param order
	 *        The order of the Java implementation classes.
	 */
	public Comparator<Object> additionalOptionsLast(Comparator<Object> order) {
		return Comparator.<Object> comparingInt(this::rank).thenComparing(order);
	}

	/**
	 * The options of the property: the given options extended by the
	 * {@link #getAdditionalOptions() additional options}.
	 *
	 * <p>
	 * The default of the result is the given default. Without one, and without any Java
	 * implementation class among the given options, the default is the {@link #getScriptOption()
	 * script option}: the {@link #getMethodOption() method option} is an alternative for developers
	 * and is chosen as default only for a property that accepts no script.
	 * </p>
	 *
	 * @param options
	 *        The Java implementation classes offered for the property.
	 * @param defaultValue
	 *        The option chosen for an empty mandatory property, <code>null</code> for the first
	 *        option in display order.
	 */
	public OptionModel<Object> withAdditionalOptions(Iterable<?> options, Object defaultValue) {
		List<Object> result = new ArrayList<>();
		boolean hasClasses = false;
		if (options != null) {
			for (Object option : options) {
				result.add(option);
				hasClasses |= rank(option) == 0;
			}
		}
		for (Class<?> additionalOption : getAdditionalOptions()) {
			if (!result.contains(additionalOption)) {
				result.add(additionalOption);
			}
		}
		Object resultDefault =
			defaultValue != null || hasClasses || _scriptOption == null ? defaultValue : _scriptOption;
		return new DefaultListOptionModel<>(result) {
			@Override
			public Object getDefaultValue() {
				return resultDefault;
			}
		};
	}

	private int rank(Object option) {
		if (isMethodOption(option)) {
			return 1;
		}
		if (isScriptOption(option)) {
			return 2;
		}
		return 0;
	}

	@Override
	public Object toSelection(Object option) {
		if (isScriptOption(option)) {
			try {
				return ScriptImplementations.createScriptConfig(_property);
			} catch (ConfigurationException ex) {
				// Cannot happen, the script option is only offered, if a script can be created.
				throw new ConfigurationError("Cannot create script implementation for: " + _property, ex);
			}
		}
		if (isMethodOption(option)) {
			return ScriptImplementations.createMethodConfig(_property);
		}
		if (option == null) {
			return null;
		}
		return ImplOptionMapping.newConfig((Class<?>) option, _property.getType());
	}

	@Override
	public Object asOption(Iterable<?> allOptions, Object selection) {
		return ImplOptionMapping.INSTANCE.asOption(allOptions, selection);
	}

}
