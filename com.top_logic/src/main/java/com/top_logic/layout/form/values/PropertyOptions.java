/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable.Property;
import com.top_logic.basic.config.AlgorithmSpec;
import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultConfigConstructorScheme;
import com.top_logic.basic.config.NamePath;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.func.GenericFunction;
import com.top_logic.basic.func.IGenericFunction;
import com.top_logic.basic.reflect.JavaTypeUtil;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.utility.DefaultListOptionModel;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.layout.form.values.edit.IdentityOptionMapping;
import com.top_logic.layout.form.values.edit.InvalidOptionMapping;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.form.values.edit.OptionMappingProvider;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay.ItemDisplayType;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;

/**
 * Options and derived values of a configuration property, computed from its annotations.
 * 
 * @see DeclarativeFormOptions
 */
public class PropertyOptions {

	/**
	 * {@link Property} annotated to {@link DerivedProperty} returned by
	 * {@link #optionProvider(DeclarativeFormOptions)} holding the {@link OptionMapping}.
	 * 
	 * @see #optionMapping(DerivedProperty)
	 */
	public static final Property<OptionMapping> OPTION_MAPPING =
		TypedAnnotatable.property(OptionMapping.class, "option-mapping", IdentityOptionMapping.INSTANCE);

	private static final Class<?>[] SIGNATURE = { DeclarativeFormOptions.class };

	/**
	 * Computes a derived options property for the given {@link PropertyDescriptor} either from
	 * {@link Options} annotation, from its {@link PropertyDescriptor#getAllowedValues() allowed
	 * values}, or generically from type index lookup.
	 * 
	 * <p>
	 * The generic options of an instance configuration property are its implementation classes
	 * that are {@link JavaTypeUtil#isCompatibleImplementation(Class, Type) compatible} with the
	 * {@link ConfigUtil#getGenericInstanceType(PropertyDescriptor) generic instance type} of the
	 * property.
	 * If the property accepts method references or scripts, they additionally contain the
	 * {@link ScriptImplOptionMapping#getAdditionalOptions() method and script option}, and the
	 * {@link #optionMapping(DerivedProperty) option mapping} is a {@link ScriptImplOptionMapping}.
	 * The same holds for implementation classes an {@link Options} function computes for the
	 * property, i.e. options with an {@link ImplOptionMapping}.
	 * </p>
	 * 
	 * <p>
	 * The {@link OptionModel#getDefaultValue() default} of the generic options, the type a new value
	 * or a new collection element is created as, is the {@link ImplementationClassDefault} of the
	 * property, see {@link #implementationClassDefault(AnnotationCustomizations, PropertyDescriptor)}.
	 * </p>
	 * 
	 * @see #optionMapping(DerivedProperty)
	 */
	public static DerivedProperty<? extends Iterable<?>> optionProvider(DeclarativeFormOptions options) {
		PropertyDescriptor property = options.getProperty();
		ConfigurationDescriptor descriptor = property.getDescriptor();
		String location = "options for '" + property.getPropertyName() + "'";
		AnnotationCustomizations customizations = options.getCustomizations();
		Options optionsAnnotation = customizations.getAnnotation(property, Options.class);
		if (optionsAnnotation == null) {
			List<?> allowedValues = property.getAllowedValues();
			if (allowedValues != null) {
				// The fixed list of allowed values, see AllowedValues.
				Function0<List<?>> fun = new Function0<>() {
					@Override
					public List<?> apply() {
						return allowedValues;
					}
				};
				NamePath[] noPaths = {};
				AlgorithmSpec spec = AlgorithmSpec.create(fun, noPaths);
				DerivedProperty derivedProp = DerivedProperty.createDerivedProperty(Iterable.class,
					descriptor, spec, property, location);
				derivedProp.set(OPTION_MAPPING, IdentityOptionMapping.INSTANCE);
				return derivedProp;
			}

			PropertyKind kind = property.kind();
			if ((kind == PropertyKind.ITEM || kind == PropertyKind.ARRAY || kind == PropertyKind.LIST
				|| kind == PropertyKind.MAP)
				&& (itemDisplay(customizations, property) == ItemDisplay.ItemDisplayType.POLYMORPHIC)) {
				final Class<?> instanceType = property.getInstanceType();
				final Class<?> defaultOption = implementationClassDefault(customizations, property);

				OptionMapping optionMapping;
				IGenericFunction<OptionModel<Class<?>>> fun;
				if (instanceType == null) {
					// Pure configurations, options are config items.
					fun = new Function0<>() {
						@Override
						public OptionModel<Class<?>> apply() {
							// Sortieren!
							Collection<Class<?>> configTypes =
								TypeIndex.getInstance()
									.getSpecializations(property.getElementType(), true, true, false);
							
							return withDefault(filterHidden(customizations, configTypes), defaultOption);
						}
					};
					optionMapping = ItemOptionMapping.INSTANCE;
				} else {
					// Instance configuration, options are implementation classes, and the method
					// and script option, if the property accepts them.
					ScriptImplOptionMapping scriptMapping = ScriptImplOptionMapping.forProperty(property);
					fun = new Function0<>() {
						@Override
						public OptionModel<Class<?>> apply() {
							List<Class<?>> implTypes = implementationOptions(customizations, property);
							if (scriptMapping != null) {
								@SuppressWarnings({ "unchecked", "rawtypes" })
								OptionModel<Class<?>> withAdditional =
									(OptionModel) scriptMapping.withAdditionalOptions(implTypes,
										implTypes.contains(defaultOption) ? defaultOption : null);
								return withAdditional;
							}

							return withDefault(implTypes, defaultOption);
						}
					};
					optionMapping = scriptMapping != null ? scriptMapping : ImplOptionMapping.INSTANCE;
				}

				OptionModel<Class<?>> optionModel = fun.invoke();
				Iterator<Class<?>> iterator = optionModel.iterator();
				if (!iterator.hasNext()) {
					// No options found at all.
					return null;
				}

				NamePath[] noPaths = {};
				AlgorithmSpec spec = AlgorithmSpec.create(fun, noPaths);
				DerivedProperty derivedProp = DerivedProperty.createDerivedProperty(Iterable.class,
					descriptor, spec, property, location);
				derivedProp.set(OPTION_MAPPING, optionMapping);
				return derivedProp;
			}
			return null;
		}
		Class<? extends IGenericFunction<? extends Iterable<?>>> functionClass = optionsAnnotation.fun();
		Ref[] argumentsSpec = optionsAnnotation.args();

		@SuppressWarnings("unchecked")
		IGenericFunction<? extends Iterable<?>> function =
			getInstance(options, IGenericFunction.class, functionClass);
		OptionMapping optionMapping = getOptionMapping(optionsAnnotation, function, options);
		if (optionMapping instanceof ImplOptionMapping) {
			// The options are implementation classes. A property that accepts method references
			// or scripts additionally offers their options, as for its generic options.
			ScriptImplOptionMapping scriptMapping = ScriptImplOptionMapping.forProperty(property);
			if (scriptMapping != null) {
				function = new WithScriptOption(function, scriptMapping);
				optionMapping = scriptMapping;
			}
		}
		AlgorithmSpec spec = AlgorithmSpec.create(function, argumentsSpec);
		DerivedProperty derivedValue =
			DerivedProperty.createDerivedProperty(Iterable.class, descriptor, spec, property, location);
		derivedValue.set(OPTION_MAPPING, optionMapping);
		return derivedValue;
	}

	/**
	 * Option function adding the method and script option of a property that accepts them to the
	 * implementation classes an {@link Options} function computes for it.
	 *
	 * @see ScriptImplOptionMapping
	 */
	private static final class WithScriptOption extends GenericFunction<Iterable<?>> {

		private final IGenericFunction<? extends Iterable<?>> _options;

		private final ScriptImplOptionMapping _mapping;

		WithScriptOption(IGenericFunction<? extends Iterable<?>> options, ScriptImplOptionMapping mapping) {
			_options = options;
			_mapping = mapping;
		}

		@Override
		public int getArgumentCount() {
			return _options instanceof GenericFunction<?> generic ? generic.getArgumentCount() : 0;
		}

		@Override
		public boolean hasVarArgs() {
			return _options instanceof GenericFunction<?> generic ? generic.hasVarArgs() : true;
		}

		@Override
		public Iterable<?> invoke(Object... args) {
			Iterable<?> options = _options.invoke(args);
			Object defaultValue = options instanceof OptionModel<?> model ? model.getDefaultValue() : null;
			return _mapping.withAdditionalOptions(options, defaultValue);
		}

		@Override
		public boolean equals(Object obj) {
			return obj instanceof WithScriptOption other && other._options.equals(_options)
				&& other._mapping.getAdditionalOptions().equals(_mapping.getAdditionalOptions());
		}

		@Override
		public int hashCode() {
			return _options.hashCode() * 31 + _mapping.getAdditionalOptions().hashCode();
		}
	}

	private static OptionMapping getOptionMapping(Options optionsAnnotation, IGenericFunction<?> function,
			DeclarativeFormOptions options) {
		Class<? extends OptionMapping> mappingFun = optionsAnnotation.mapping();
		OptionMapping optionMapping;
		if (mappingFun == InvalidOptionMapping.class) {
			if (function instanceof OptionMappingProvider) {
				optionMapping = ((OptionMappingProvider) function).getOptionMapping();
			} else {
				optionMapping = IdentityOptionMapping.INSTANCE;
			}
		} else {
			optionMapping = getInstance(options, OptionMapping.class, mappingFun);
		}
		return optionMapping;
	}

	private static ArrayList<Class<?>> filterHidden(AnnotationCustomizations customizations,
			Collection<Class<?>> configTypes) {
		ArrayList<Class<?>> result = new ArrayList<>();
		for (Class<?> type : configTypes) {
			if (isHidden(customizations, type)) {
				continue;
			}
			result.add(type);
		}
		return result;
	}

	/**
	 * The option a new value of the given polymorphic property is created as: the
	 * {@link ImplementationClassDefault} declared at the property, or else at the
	 * {@link PropertyDescriptor#getInstanceType() instance type} of its configurations.
	 *
	 * <p>
	 * For a collection property, the annotation names the type of a new element.
	 * </p>
	 *
	 * @return The implementation class (or configuration interface of a pure configuration), or
	 *         <code>null</code> if none is declared.
	 */
	public static Class<?> implementationClassDefault(AnnotationCustomizations customizations, PropertyDescriptor property) {
		ImplementationClassDefault annotation = customizations.getAnnotation(property, ImplementationClassDefault.class);
		if (annotation == null) {
			annotation = TypedConfigUtil.instanceTypeImplementationClassDefault(property);
		}
		return annotation == null ? null : annotation.value();
	}

	/**
	 * The implementation classes offered for a property holding polymorphic configurations of an
	 * instance type.
	 *
	 * <p>
	 * These are the public, concrete specializations of the {@link PropertyDescriptor#getInstanceType()
	 * instance type} the {@link TypeIndex} knows, that are not {@link Hidden}, fit the type arguments
	 * of the property and can be created from configuration. An {@link Options} function offering a
	 * selection of them starts from this list.
	 * </p>
	 *
	 * @param customizations
	 *        The customizations through which {@link Hidden} is resolved.
	 * @param property
	 *        The property holding polymorphic configurations.
	 * @return The implementation classes, in the order of the {@link TypeIndex}.
	 */
	public static List<Class<?>> implementationOptions(AnnotationCustomizations customizations,
			PropertyDescriptor property) {
		Class<?> instanceType = property.getInstanceType();
		Type genericInstanceType = ConfigUtil.getGenericInstanceType(property);
		Collection<Class<?>> implClasses =
			TypeIndex.getInstance().getSpecializations(instanceType, true, false, false);

		ArrayList<Class<?>> implTypes = new ArrayList<>(implClasses.size());
		for (Class<?> implType : implClasses) {
			if (isHidden(customizations, implType)) {
				continue;
			}
			if (!JavaTypeUtil.isCompatibleImplementation(implType, genericInstanceType)) {
				// Does not fit the type arguments of the property.
				continue;
			}

			try {
				DefaultConfigConstructorScheme.getFactory(implType);
			} catch (NoClassDefFoundError | ConfigurationException ex) {
				// Ignore problematic class.
				continue;
			}

			implTypes.add(implType);
		}
		return implTypes;
	}

	/**
	 * The given type options with the given {@link OptionModel#getDefaultValue() default}.
	 *
	 * @param options
	 *        The types offered.
	 * @param defaultOption
	 *        The default, e.g. the
	 *        {@link #implementationClassDefault(AnnotationCustomizations, PropertyDescriptor)} of
	 *        the property. It is the default of the result only if it is one of the given options,
	 *        otherwise the result names no default.
	 */
	public static OptionModel<Class<?>> withDefault(List<Class<?>> options, Class<?> defaultOption) {
		if (defaultOption == null || !options.contains(defaultOption)) {
			return new DefaultListOptionModel<>(options);
		}
		return new DefaultListOptionModel<>(options) {
			@Override
			public Class<?> getDefaultValue() {
				return defaultOption;
			}
		};
	}

	private static boolean isHidden(AnnotationCustomizations customizations, Class<?> type) {
		Hidden annotation = customizations.getAnnotation(type, Hidden.class);
		return annotation != null && annotation.value();
	}

	/**
	 * Returns the {@link OptionMapping} for the derived options property created by
	 * {@link #optionProvider(DeclarativeFormOptions)}.
	 * 
	 * @see #optionProvider(DeclarativeFormOptions)
	 */
	public static OptionMapping optionMapping(DerivedProperty<? extends Iterable<?>> optionProvider) {
		return optionProvider.get(OPTION_MAPPING);
	}

	/**
	 * Creates a {@link DerivedProperty} that takes it's value from the given
	 * {@link IGenericFunction}.
	 *
	 * @param <T>
	 *        The value type of the created property.
	 * @param options
	 *        The property the created property is derived for, and its context.
	 * @param descriptor
	 *        {@link ConfigurationDescriptor} describing the base item on which the created property
	 *        operates on.
	 * @param type
	 *        The dynamic type describing the type of the created property.
	 * @param functionClass
	 *        The algorithm computing the value.
	 * @param argumentsSpec
	 *        Description of the arguments passed to the compute function.
	 * @param location
	 *        Description of the context in which the property is created (for error messages).
	 * @return The newly created property.
	 */
	public static <T> DerivedProperty<T> getDerivedValue(DeclarativeFormOptions options,
			ConfigurationDescriptor descriptor,
			Class<T> type, Class<? extends IGenericFunction<? extends T>> functionClass,
			Ref[] argumentsSpec, String location) {
		IGenericFunction<? extends T> function = getInstance(options, IGenericFunction.class, functionClass);
		AlgorithmSpec spec = AlgorithmSpec.create(function, argumentsSpec);

		return DerivedProperty.createDerivedProperty(type, descriptor, spec, options.getProperty(), location);
	}

	private static <T> T getInstance(DeclarativeFormOptions options, Class<T> expectedType, Class<?> functionClass) {
		T function;
		try {
			function = contextInstance(expectedType, functionClass, options);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError("Cannot instantiate options function.", ex);
		}
		return function;
	}

	private static <T> T contextInstance(Class<T> expectedType, Class<?> functionClass, DeclarativeFormOptions options)
			throws ConfigurationException {
		return ConfigUtil.getInstance(expectedType, null, functionClass, SIGNATURE, options);
	}

	/**
	 * Creates a {@link LabelProvider} for the {@link PropertyDescriptor} described by the given
	 * {@link DeclarativeFormOptions}.
	 */
	public static LabelProvider optionLabelsOrNull(DeclarativeFormOptions options) {
		OptionLabels labels = options.getCustomizations().getAnnotation(options.getProperty(), OptionLabels.class);
		if (labels == null) {
			return null;
		}

		try {
			return contextInstance(LabelProvider.class, labels.value(), options);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError("Option provider cannot be resolved.", ex);
		}
	}

	/**
	 * The annotated {@link com.top_logic.layout.form.values.edit.annotation.ItemDisplay.ItemDisplayType} of
	 * the given {@link PropertyDescriptor}.
	 */
	public static ItemDisplay.ItemDisplayType itemDisplay(AnnotationCustomizations customizations, PropertyDescriptor property) {
		ItemDisplayType result = itemDisplayOrNull(customizations, property);
		if (result == null) {
			return ItemDisplay.ItemDisplayType.POLYMORPHIC;
		}
		return result;
	}

	/**
	 * The explicit value configured through {@link ItemDisplay}, or <code>null</code>, if no
	 * annotation is given.
	 */
	public static ItemDisplay.ItemDisplayType itemDisplayOrNull(AnnotationCustomizations customizations,
			PropertyDescriptor property) {
		ItemDisplay displayAnnotation = customizations.getAnnotation(property, ItemDisplay.class);
		if (displayAnnotation == null) {
			return null;
		}
		return displayAnnotation.value();
	}

}
