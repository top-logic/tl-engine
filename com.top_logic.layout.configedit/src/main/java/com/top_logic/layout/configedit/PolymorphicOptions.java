/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.copy.ConfigCopier;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.AbstractResourceProvider;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.layout.form.values.DeclarativeFormOptions;
import com.top_logic.layout.form.values.DerivedProperty;
import com.top_logic.layout.form.values.Fields;
import com.top_logic.layout.form.values.ScriptImplOptionMapping;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.provider.label.ClassLabelProvider;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.util.Resources;

/**
 * Adapter that looks up the polymorphic options for a {@link PropertyDescriptor} through
 * {@link ConfigPropertyOptions#optionProvider(PropertyDescriptor)} without requiring an
 * {@link com.top_logic.layout.form.values.edit.EditorFactory EditorFactory} / form context.
 *
 * <p>
 * Produces the same option list and {@link OptionMapping} that the declarative form editor would
 * use. The options are returned as opaque {@code Object}s; callers must consult the accompanying
 * {@link OptionMapping} to convert between options and stored configuration values. No assumption
 * is made about whether the options are {@link Class} objects, {@link ConfigurationItem}s, or
 * domain-specific values produced by an {@code @Options} function.
 * </p>
 */
public class PolymorphicOptions {

	private static final ClassLabelProvider CLASS_LABELS = new ClassLabelProvider();

	/**
	 * Result of resolving the polymorphic options for a property: the raw option list and the
	 * {@link OptionMapping} that translates between option and stored configuration value.
	 *
	 * @param options
	 *        The raw option list offered for the property.
	 * @param mapping
	 *        The {@link OptionMapping} translating between an option and the stored configuration
	 *        value.
	 * @param defaultOption
	 *        The option a new value is created as, {@code null} if the options name none - see
	 *        {@link #newOption()}.
	 */
	public record Choices(List<Object> options, OptionMapping mapping, Object defaultOption) {

		/** Empty {@link Choices} (no options, {@code null} mapping). */
		public static final Choices NONE = new Choices(List.of(), null);

		/**
		 * Creates {@link Choices} whose options name no default.
		 */
		public Choices(List<Object> options, OptionMapping mapping) {
			this(options, mapping, null);
		}

		/**
		 * The option a new value is created as: the {@link #defaultOption()} if it is one of the
		 * {@link #options()}, the first option otherwise.
		 *
		 * @return The option, {@code null} if there is none.
		 */
		public Object newOption() {
			if (defaultOption != null && options.contains(defaultOption)) {
				return defaultOption;
			}
			return options.isEmpty() ? null : options.get(0);
		}

		/** Whether the property has polymorphic options at all. */
		public boolean hasOptions() {
			return mapping != null;
		}
	}

	/**
	 * Computes the options available for the given polymorphic property on the given parent
	 * configuration.
	 *
	 * @param parentConfig
	 *        The configuration item owning the property; used as the model context for evaluating
	 *        argument references of {@code @Options} functions.
	 * @param property
	 *        The property whose options are requested.
	 */
	public static Choices compute(ConfigurationItem parentConfig, PropertyDescriptor property) {
		DerivedProperty<? extends Iterable<?>> provider = ConfigPropertyOptions.optionProvider(parentConfig, property);
		if (provider == null) {
			return Choices.NONE;
		}
		Iterable<?> computed = provider.get(parentConfig);
		List<Object> options = ConfigPropertyOptions.toList(computed);
		OptionMapping mapping = Fields.optionMapping(provider);
		return new Choices(options, mapping, defaultOf(computed));
	}

	/**
	 * The default the given options name, as an {@link OptionModel} does, e.g. the one of the
	 * highest {@link com.top_logic.basic.annotation.InApp#priority()} that
	 * {@link com.top_logic.layout.form.values.edit.AllInAppImplementations} offers; {@code null}
	 * for plain options.
	 */
	private static Object defaultOf(Iterable<?> options) {
		return options instanceof OptionModel<?> model ? model.getDefaultValue() : null;
	}

	/**
	 * Renders a human-readable label for an option value.
	 *
	 * <p>
	 * Used by the type-selector select field. Handles the common option types produced by
	 * {@link Fields#optionProvider(DeclarativeFormOptions)}: {@link Class} (default for polymorphic
	 * properties without {@code @Options}), {@link PolymorphicConfiguration} (default instances
	 * carrying an implementation class), or any other object (falls back to {@code toString()}).
	 * </p>
	 *
	 * <p>
	 * A class is labelled with its label and its name. The
	 * {@link ScriptImplOptionMapping#getAdditionalOptions() method and script option} of a
	 * {@link ScriptImplOptionMapping} are the exception: each is a class technically, but for the
	 * user it is the choice of a static method or a script, and it is labelled with its
	 * {@link ScriptImplOptionMapping#getOptionLabel(Object) label} only.
	 * </p>
	 *
	 * @param option
	 *        The option to label.
	 * @param mapping
	 *        The {@link OptionMapping} of the options the given option belongs to, {@code null}
	 *        if unknown.
	 */
	public static String labelFor(Object option, OptionMapping mapping) {
		if (mapping instanceof ScriptImplOptionMapping script) {
			ResKey label = script.getOptionLabel(option);
			if (label != null) {
				return Resources.getInstance().getString(label, ClassLabelProvider.simpleName((Class<?>) option));
			}
		}
		return labelFor(option);
	}

	/**
	 * Renders a human-readable label for an option value, without knowing the
	 * {@link OptionMapping} it belongs to.
	 *
	 * @see #labelFor(Object, OptionMapping)
	 */
	public static String labelFor(Object option) {
		if (option == null) {
			return "";
		}
		if (option instanceof Class<?> cls) {
			return CLASS_LABELS.getLabel(cls);
		}
		if (option instanceof PolymorphicConfiguration<?> cfg) {
			Class<?> impl = cfg.getImplementationClass();
			if (impl != null) {
				return CLASS_LABELS.getLabel(impl);
			}
		}
		return option.toString();
	}

	/**
	 * A {@link LabelProvider} resolving option keys to their {@link #labelFor(Object) labels}.
	 *
	 * <p>
	 * A key the given options do not name is labelled from the key itself, not left blank: the key
	 * is a type name, and a selector is given the type an entry actually has even where that type
	 * is no longer offered (see {@link ReactDropdownSelectControl}).
	 * </p>
	 *
	 * @see #keyLabelProvider(List, OptionMapping)
	 */
	public static ResourceProvider keyLabelProvider(List<?> options) {
		return keyLabelProvider(options, null);
	}

	/**
	 * A {@link ResourceProvider} resolving option keys to their
	 * {@link #labelFor(Object, OptionMapping) labels}, given the {@link OptionMapping} of the
	 * options.
	 *
	 * <p>
	 * An option key is explained by the {@link ClassLabelProvider#getTooltip(Object) tooltip} of
	 * the type it names, the documentation of the implementation class, which a selector of the
	 * type shows as tooltip of the option.
	 * </p>
	 *
	 * @see #keyLabelProvider(List)
	 */
	public static ResourceProvider keyLabelProvider(List<?> options, OptionMapping mapping) {
		return new KeyResourceProvider(options, mapping);
	}

	/**
	 * {@link ResourceProvider} of {@link PolymorphicOptions#keyLabelProvider(List, OptionMapping)}.
	 */
	private static final class KeyResourceProvider extends AbstractResourceProvider {

		private final List<?> _options;

		private final OptionMapping _mapping;

		KeyResourceProvider(List<?> options, OptionMapping mapping) {
			_options = options;
			_mapping = mapping;
		}

		@Override
		public String getLabel(Object value) {
			if (!(value instanceof String key) || key.isEmpty()) {
				return "";
			}
			Object option = optionForKey(_options, key);
			if (option != null) {
				return labelFor(option, _mapping);
			}
			return labelForTypeName(key);
		}

		@Override
		public String getTooltip(Object value) {
			if (!(value instanceof String key) || key.isEmpty()) {
				return null;
			}
			Class<?> type = typeOf(optionForKey(_options, key));
			if (type == null) {
				type = typeForName(key);
			}
			return type == null ? null : CLASS_LABELS.getTooltip(type);
		}
	}

	/**
	 * The key addressing the given option: the name of the type behind it.
	 *
	 * <p>
	 * A name rather than a position in the option list. A position means something only together
	 * with the list it indexes, so it changes when the list does - between two entries of the same
	 * collection, or between two renderings of the same entry - while a key is quoted in recorded
	 * scripts, sent back by the client, and must mean the same thing every time. A name also exists
	 * for a type the list does not offer at all, which is what lets a selector show the type an
	 * entry actually has.
	 * </p>
	 *
	 * @return The key, or {@code null} for an option that names no type.
	 */
	public static String keyFor(Object option) {
		Class<?> type = typeOf(option);
		return type == null ? null : type.getName();
	}

	/**
	 * Resolves a key back to the option it addresses, or {@code null} if none of the given options
	 * does.
	 */
	public static Object optionForKey(List<?> options, String key) {
		if (key == null) {
			return null;
		}
		for (Object option : options) {
			if (key.equals(keyFor(option))) {
				return option;
			}
		}
		return null;
	}

	/**
	 * The order a type selector offers the {@link #keyFor(Object) keys} of the given options in: by
	 * label, the {@link ScriptImplOptionMapping#getAdditionalOptions() method and script option}
	 * after the implementation classes, see
	 * {@link ScriptImplOptionMapping#additionalOptionsLast(Comparator)}.
	 *
	 * @param options
	 *        The options the keys address.
	 * @param mapping
	 *        The {@link OptionMapping} of the options, {@code null} if unknown.
	 * @param labels
	 *        The labels of the keys, see {@link #keyLabelProvider(List, OptionMapping)}.
	 */
	public static Comparator<Object> keyOrder(List<?> options, OptionMapping mapping, LabelProvider labels) {
		Comparator<Object> byLabel = LabelComparator.newCachingInstance(labels);
		if (mapping instanceof ScriptImplOptionMapping script) {
			Comparator<Object> optionOrder = script.additionalOptionsLast((left, right) -> 0);
			return Comparator
				.<Object, Object> comparing(key -> key instanceof String name ? optionForKey(options, name) : null,
					optionOrder)
				.thenComparing(byLabel);
		}
		return byLabel;
	}

	/**
	 * Gives a configuration the user creates in the editor a value for each mandatory polymorphic
	 * item property that its options name a {@link Choices#defaultOption() default} for.
	 *
	 * <p>
	 * A new value is created as the user would create it by picking the default type, e.g. a secret
	 * source as the {@link com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault
	 * implementation class default} of {@link com.top_logic.basic.credential.SecretSource}, and is
	 * given its own defaults in the same way. So the usual case needs no type picked by hand, while
	 * what the default type still requires, e.g. the name of the secret, is reported as missing
	 * like any other mandatory value. A property that already has a value, an optional property,
	 * and a property whose options name no default stay as they are.
	 * </p>
	 *
	 * @param item
	 *        The new configuration, not yet part of a stored configuration.
	 * @return The given configuration.
	 */
	public static <C extends ConfigurationItem> C withDefaults(C item) {
		fillDefaults(item, new HashSet<>());
		return item;
	}

	private static void fillDefaults(ConfigurationItem item, Set<Class<?>> path) {
		if (item == null || !path.add(item.descriptor().getConfigurationInterface())) {
			// A default containing a default of its own type would never end.
			return;
		}
		for (PropertyDescriptor property : item.descriptor().getProperties()) {
			if (property.kind() != PropertyKind.ITEM || !property.isMandatory() || item.value(property) != null) {
				continue;
			}
			Choices choices = compute(item, property);
			Object option = choices.defaultOption();
			if (!choices.hasOptions() || option == null || !choices.options().contains(option)) {
				continue;
			}
			ConfigurationItem value = (ConfigurationItem) choices.mapping().toSelection(option);
			fillDefaults(value, path);
			item.update(property, value);
		}
		path.remove(item.descriptor().getConfigurationInterface());
	}

	/**
	 * Fills the configuration created for a newly selected option with what was entered into the
	 * configuration it replaces.
	 *
	 * <p>
	 * Every property both configurations have is carried over, unless the new configuration sets
	 * it itself. The {@link PolymorphicConfiguration#getImplementationClass() implementation class}
	 * is never carried over: it is what the selected option decides. A configuration that takes its
	 * class from a default, as the one of a static method or a script does, would otherwise keep
	 * the class of the replaced configuration.
	 * </p>
	 *
	 * @param replaced
	 *        The configuration being replaced.
	 * @param replacement
	 *        The configuration {@link OptionMapping#toSelection(Object) created} for the selected
	 *        option.
	 */
	public static void carryOver(ConfigurationItem replaced, ConfigurationItem replacement) {
		List<PropertyDescriptor> properties = new ArrayList<>();
		for (PropertyDescriptor property : replaced.descriptor().getProperties()) {
			if (!PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME.equals(property.getPropertyName())) {
				properties.add(property);
			}
		}
		ConfigCopier.copyContent(new DefaultInstantiationContext(PolymorphicOptions.class), properties, replaced,
			replacement, true);
	}

	/**
	 * The key for the type the given configuration item currently has, using the
	 * {@link OptionMapping} to invert the mapping.
	 *
	 * <p>
	 * Answers even where the item's type is not among {@code options}: the key is the type's name,
	 * which does not depend on what is offered.
	 * </p>
	 */
	public static String keyForItem(List<?> options, OptionMapping mapping, Object item) {
		if (item == null || mapping == null) {
			return null;
		}
		return keyFor(mapping.asOption(options, item));
	}

	/**
	 * The type an option stands for, or {@code null} for an option that stands for none.
	 */
	private static Class<?> typeOf(Object option) {
		if (option instanceof Class<?> cls) {
			return cls;
		}
		if (option instanceof PolymorphicConfiguration<?> cfg) {
			return cfg.getImplementationClass();
		}
		return null;
	}

	/**
	 * The label for a type named by a key, resolved through the class where that is possible and
	 * left as the bare name where it is not.
	 */
	private static String labelForTypeName(String key) {
		Class<?> type = typeForName(key);
		// A key naming a type this application does not have: nothing better than the name itself
		// to say, and saying it beats saying nothing.
		return type == null ? key : CLASS_LABELS.getLabel(type);
	}

	/**
	 * The type a key names, {@code null} if this application has no such type.
	 */
	private static Class<?> typeForName(String key) {
		try {
			return Class.forName(key);
		} catch (ClassNotFoundException | LinkageError ex) {
			return null;
		}
	}

}
