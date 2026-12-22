/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.layout.form.values.DeclarativeFormOptions;
import com.top_logic.layout.form.values.DerivedProperty;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.layout.form.values.ScriptImplOptionMapping;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.provider.label.ClassLabelProvider;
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
	 * @param optionLabels
	 *        The labels of the options the property declares, see
	 *        {@link com.top_logic.layout.form.values.edit.annotation.OptionLabels}, {@code null}
	 *        for the default labels - see {@link #labelOf(Object)}.
	 * @param defaultOption
	 *        The option a value is created as where the user has no choice to make, {@code null}
	 *        if the options name none - see {@link #validDefault()}.
	 */
	public record Choices(List<Object> options, OptionMapping mapping, LabelProvider optionLabels,
			Object defaultOption) {

		/** Empty {@link Choices} (no options, {@code null} mapping). */
		public static final Choices NONE = new Choices(List.of(), null);

		/**
		 * Creates {@link Choices} whose options are labelled as by default and name no default.
		 */
		public Choices(List<Object> options, OptionMapping mapping) {
			this(options, mapping, null, null);
		}

		/**
		 * The {@link #defaultOption()}, if it is one of the {@link #options()}.
		 *
		 * <p>
		 * A declared default that is not offered, e.g. because it is hidden, is no default: a value
		 * is not created as a type the user is not offered.
		 * </p>
		 *
		 * @return The default option, {@code null} if there is none among the options.
		 *
		 * @see PolymorphicOptions#withDefaults(ConfigurationItem)
		 */
		public Object validDefault() {
			if (!hasOptions() || defaultOption == null || !options.contains(defaultOption)) {
				return null;
			}
			return defaultOption;
		}

		/** Whether the property has polymorphic options at all. */
		public boolean hasOptions() {
			return mapping != null;
		}

		/**
		 * Whether there is something to choose: more than one option.
		 */
		public boolean offersChoice() {
			return hasOptions() && options.size() > 1;
		}

		/**
		 * Whether a value shows the type it was created as.
		 *
		 * <p>
		 * Where there is a choice, and where the options choose between a Java implementation, a
		 * static method and a script, also where that is the only option: the type says how the
		 * value is implemented.
		 * </p>
		 */
		public boolean showsType() {
			return offersChoice() || (hasOptions() && mapping instanceof ScriptImplOptionMapping);
		}

		/**
		 * The label of the given option: by the {@link #optionLabels() labels} the property
		 * declares, if any, by {@link PolymorphicOptions#labelFor(Object, OptionMapping)}
		 * otherwise.
		 */
		public String labelOf(Object option) {
			if (optionLabels != null) {
				return optionLabels.getLabel(option);
			}
			return labelFor(option, mapping);
		}

		/**
		 * The configuration created for the given option, a copy of what the {@link #mapping()}
		 * creates for it.
		 *
		 * <p>
		 * Always a copy: an option may stand for a configuration that serves as template - an entry
		 * of a catalog, say - and is handed out by the mapping as it is. Picking it twice must
		 * create two independent values.
		 * </p>
		 */
		public ConfigurationItem create(Object option) {
			ConfigurationItem template = (ConfigurationItem) mapping.toSelection(option);
			return template == null ? null : TypedConfiguration.copy(template);
		}

		/**
		 * The configuration the given option stands for, as far as it is known without the effort
		 * of {@link #create(Object) creating} it, see {@link OptionMapping#previewSelection(Object)}.
		 *
		 * <p>
		 * For inspecting the value of an option that is not picked, e.g. its key. Not to be inserted
		 * anywhere: it may be shared, and it may lack what {@link #create(Object)} fills in.
		 * </p>
		 */
		public ConfigurationItem preview(Object option) {
			return (ConfigurationItem) mapping.previewSelection(option);
		}

		/**
		 * The label of the type of the given value.
		 *
		 * <p>
		 * A value whose type is a class among the options is labelled as that class by the
		 * {@link #mapping()}, so that a value implemented by a script or a static method is labelled
		 * as such. The {@link #optionLabels() labels} the property declares for its options are not
		 * used: they label the choice of a value to create, not the type of a value. Any other value
		 * is labelled by its implementation class, see
		 * {@link PolymorphicOptions#typeLabel(ConfigurationItem)}: also a value created from an
		 * option that stands for a template rather than for a type.
		 * </p>
		 */
		public String typeLabel(ConfigurationItem value) {
			Class<?> type = typeOption(value);
			if (type != null) {
				return labelFor(type, mapping);
			}
			return PolymorphicOptions.typeLabel(value);
		}

		/**
		 * The tooltip of the type of the given value, see {@link #typeLabel(ConfigurationItem)} and
		 * {@link PolymorphicOptions#typeTooltip(Object)}.
		 */
		public String typeTooltip(ConfigurationItem value) {
			Class<?> type = typeOption(value);
			return PolymorphicOptions.typeTooltip(type != null ? type : typeOf(value));
		}

		private Class<?> typeOption(ConfigurationItem value) {
			if (hasOptions() && mapping.asOption(options, value) instanceof Class<?> type) {
				return type;
			}
			return null;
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
		OptionMapping mapping = PropertyOptions.optionMapping(provider);
		return new Choices(options, mapping, ConfigPropertyOptions.optionLabels(parentConfig, property),
			defaultOf(computed));
	}

	/**
	 * The default the given options name, as an {@link OptionModel} does, e.g. the
	 * {@link com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault} of the
	 * property, see {@link PropertyOptions#optionProvider(DeclarativeFormOptions)}; {@code null} for plain
	 * options.
	 */
	private static Object defaultOf(Iterable<?> options) {
		return options instanceof OptionModel<?> model ? model.getDefaultValue() : null;
	}

	/**
	 * Renders a human-readable label for an option value.
	 *
	 * <p>
	 * The default label of an option, see {@link Choices#labelOf(Object)}. Handles the common option types produced by
	 * {@link PropertyOptions#optionProvider(DeclarativeFormOptions)}: {@link Class} (default for polymorphic
	 * properties without {@code @Options}), {@link PolymorphicConfiguration} (default instances
	 * carrying an implementation class), or any other object (falls back to {@code toString()}).
	 * </p>
	 *
	 * <p>
	 * A class is labelled with its label only, see {@link ClassLabelProvider#plainLabel(Class)}; its
	 * name is part of its tooltip, see {@link #typeTooltip(Object)}. The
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
			return ClassLabelProvider.plainLabel(cls);
		}
		if (option instanceof PolymorphicConfiguration<?> cfg) {
			Class<?> impl = cfg.getImplementationClass();
			if (impl != null) {
				return ClassLabelProvider.plainLabel(impl);
			}
		}
		return option.toString();
	}

	/**
	 * The label of the type of the given configuration: of its
	 * {@link PolymorphicConfiguration#getImplementationClass() implementation class}, or of its
	 * configuration interface where it names none.
	 */
	public static String typeLabel(ConfigurationItem item) {
		return ClassLabelProvider.plainLabel(typeOf(item));
	}

	/**
	 * The tooltip of the type of the given option: the documentation of the class it stands for,
	 * followed by the qualified name of the class, which its label leaves out; {@code null} for an
	 * option that stands for no class.
	 */
	public static String typeTooltip(Object option) {
		Class<?> type = optionType(option);
		if (type == null) {
			return null;
		}
		String name = "<code>" + type.getName().replace('$', '.') + "</code>";
		String documentation = CLASS_LABELS.getTooltip(type);
		return documentation == null ? name : documentation + "<p>" + name + "</p>";
	}

	/**
	 * The class the type of the given configuration is named after, see
	 * {@link #typeLabel(ConfigurationItem)}.
	 */
	static Class<?> typeOf(ConfigurationItem item) {
		if (item instanceof PolymorphicConfiguration<?> polymorphic) {
			Class<?> implementation = polymorphic.getImplementationClass();
			if (implementation != null) {
				return implementation;
			}
		}
		return item.descriptor().getConfigurationInterface();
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
	 * and a property whose options name no default stay as they are: its editor offers the choice
	 * of the type.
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
			Object option = choices.validDefault();
			if (option == null) {
				continue;
			}
			ConfigurationItem value = choices.create(option);
			fillDefaults(value, path);
			item.update(property, value);
		}
		path.remove(item.descriptor().getConfigurationInterface());
	}

	/**
	 * The class an option stands for, or {@code null} for an option that stands for none.
	 */
	private static Class<?> optionType(Object option) {
		if (option instanceof Class<?> cls) {
			return cls;
		}
		if (option instanceof PolymorphicConfiguration<?> cfg) {
			return cfg.getImplementationClass();
		}
		return null;
	}

}
