/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.col.LazyTypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.declarative.DeclarativeFormBuilder;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.values.DeclarativeFormOptions;
import com.top_logic.layout.form.values.DerivedProperty;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.layout.form.values.edit.EditorFactory;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.Options;

/**
 * {@link DeclarativeFormOptions} over a single configuration property.
 *
 * <p>
 * Exists so that the option resolution of the classic declarative form
 * ({@link PropertyOptions#optionProvider(DeclarativeFormOptions)}) can be reused: it resolves the
 * {@link Options} annotation including its function, mapping and argument references, and the
 * implementation lists of polymorphic properties. This is the single place in this package that
 * resolves options for a configuration property; other controls (e.g. the polymorphic type
 * selector) delegate to the static helpers below rather than building their own
 * {@link DeclarativeFormOptions}.
 * </p>
 *
 * <p>
 * Annotations are resolved through the {@link #customizations() customizations of the
 * application}, so an annotation given in configuration counts as if it were written on the
 * property.
 * </p>
 *
 * <p>
 * Each instance is created fresh for a single lookup and starts with an empty
 * {@link TypedAnnotatable} store: unlike the classic {@link EditorFactory}, it carries no form
 * context supplied by a caller. An {@link Options#fun()} function that expects such context will
 * not find it here.
 * </p>
 */
public class ConfigPropertyOptions extends LazyTypedAnnotatable implements DeclarativeFormOptions {

	private final PropertyDescriptor _property;

	/**
	 * Creates a {@link ConfigPropertyOptions}.
	 *
	 * @param property
	 *        The property whose options are resolved.
	 */
	public ConfigPropertyOptions(PropertyDescriptor property) {
		_property = property;
	}

	/**
	 * Creates a {@link ConfigPropertyOptions} that also offers the edited configuration as the form
	 * model.
	 *
	 * @param formModel
	 *        What is being edited as a whole, or {@code null} if the caller does not know. Becomes
	 *        {@link DeclarativeFormBuilder#FORM_MODEL}, which is what an option function or mapping
	 *        reaches for when it needs to know the surroundings of the property -
	 *        {@code SingletonConfig.LocalTypeMapping}, for one, reads the module's name off it and
	 *        fails outright without it.
	 *
	 *        <p>
	 *        Passed in rather than derived from the property's own item: the way up is
	 *        {@link com.top_logic.basic.config.container.ConfigPart#container()}, and not every
	 *        configuration on the way is a {@code ConfigPart} - {@code SingletonConfig} is not - so
	 *        walking up stops early and silently at the wrong item.
	 *        </p>
	 */
	public ConfigPropertyOptions(ConfigurationItem formModel, PropertyDescriptor property) {
		this(property);
		if (formModel != null) {
			set(DeclarativeFormBuilder.FORM_MODEL, formModel);
		}
	}

	@Override
	public PropertyDescriptor getProperty() {
		return _property;
	}

	@Override
	public AnnotationCustomizations getCustomizations() {
		return customizations();
	}

	/**
	 * The {@link AnnotationCustomizations} through which annotations of a configuration property are
	 * resolved: those of the application, as in the classic {@link EditorFactory}.
	 *
	 * @see EditorFactory#applicationCustomizations()
	 */
	public static AnnotationCustomizations customizations() {
		return EditorFactory.applicationCustomizations();
	}

	/**
	 * The options offered for the given property, or an empty list if it has none.
	 *
	 * @param config
	 *        The configuration item holding the property; option functions may depend on its other
	 *        values.
	 * @param property
	 *        The property to resolve options for.
	 */
	public static List<?> optionsFor(ConfigurationItem config, PropertyDescriptor property) {
		DerivedProperty<? extends Iterable<?>> provider = optionProvider(config, property);
		// The item doubles as the form model here: this helper serves a caller that has nothing
		// else, and the item itself is a better answer than none.
		if (provider == null) {
			return Collections.emptyList();
		}
		return toList(provider.get(config));
	}

	/**
	 * Copies the given (possibly {@code null}) {@link Iterable} of options into a {@link List}.
	 *
	 * <p>
	 * Shared by {@link #optionsFor(ConfigurationItem, PropertyDescriptor)} and other callers of
	 * {@link #optionProvider(PropertyDescriptor)} (such as the choice of a polymorphic value) so the
	 * copy happens in one place.
	 * </p>
	 *
	 * @param options
	 *        The options as produced by a {@link DerivedProperty} obtained from
	 *        {@link #optionProvider(PropertyDescriptor)}, or {@code null}.
	 * @return An empty list for {@code null} input, otherwise the options in iteration order.
	 */
	public static List<Object> toList(Iterable<?> options) {
		if (options == null) {
			return Collections.emptyList();
		}
		List<Object> result = new ArrayList<>();
		for (Object option : options) {
			result.add(option);
		}
		return result;
	}

	/**
	 * The option provider for the given property, or {@code null} if the property has no options
	 * at all.
	 *
	 * <p>
	 * A non-{@code null} result does not mean the property is edited by a plain select: besides an
	 * {@link Options @Options}-driven value list, this also covers the implementation-class list of
	 * a polymorphic item, array, list or map property (see
	 * {@link PropertyOptions#optionProvider(DeclarativeFormOptions)}) — those are edited through a dedicated
	 * choice of the value to create, never through a plain select. A caller that must tell the two cases apart
	 * needs to look at what {@link PropertyOptions#optionMapping(DerivedProperty)} returns for the provider,
	 * not just whether this method returned non-{@code null}.
	 * </p>
	 */
	public static DerivedProperty<? extends Iterable<?>> optionProvider(PropertyDescriptor property) {
		return optionProvider(null, property);
	}

	/**
	 * The option provider for the given property of the given item.
	 *
	 * <p>
	 * To be preferred over {@link #optionProvider(PropertyDescriptor)} wherever the form model is at
	 * hand: the provider and its mapping are built here, and a mapping that needs the surrounding
	 * configuration can only find it if the form model was passed.
	 * </p>
	 */
	public static DerivedProperty<? extends Iterable<?>> optionProvider(ConfigurationItem formModel,
			PropertyDescriptor property) {
		return PropertyOptions.optionProvider(new ConfigPropertyOptions(formModel, property));
	}

	/**
	 * The mode provider of the given property: the {@link DynamicMode} annotation's function over
	 * the properties it references, or {@code null} if the property has no dynamic mode.
	 *
	 * <p>
	 * Built the way the classic declarative form builds it (see
	 * {@link com.top_logic.layout.form.values.edit.EditorFactory#fieldMode(PropertyDescriptor, ConfigurationItem)}),
	 * so that a mode function written for that form works here unchanged.
	 * </p>
	 *
	 * @param formModel
	 *        What is being edited as a whole, see
	 *        {@link #ConfigPropertyOptions(ConfigurationItem, PropertyDescriptor)}.
	 * @param property
	 *        The property whose mode is resolved.
	 */
	public static DerivedProperty<FieldMode> modeProvider(ConfigurationItem formModel, PropertyDescriptor property) {
		DynamicMode annotation = customizations().getAnnotation(property, DynamicMode.class);
		if (annotation == null) {
			return null;
		}
		return PropertyOptions.getDerivedValue(new ConfigPropertyOptions(formModel, property), property.getDescriptor(),
			FieldMode.class, annotation.fun(), annotation.args(),
			"dynamic mode of '" + property.getPropertyName() + "'");
	}

	/**
	 * The {@link Options} annotation declaring that the given property's own value is picked from
	 * a fixed set, or {@code null} if it has none.
	 *
	 * <p>
	 * Looked up the way {@link PropertyOptions#optionProvider(DeclarativeFormOptions)} looks it up when it
	 * builds the provider, which is what makes the two answers agree: the annotation counts when it
	 * sits on the property, and equally when it sits on the type of the property's value - a value
	 * class such as {@link com.top_logic.tool.boundsec.CommandGroupReference} declares once, for
	 * every property ever typed with it, that its instances come from a fixed set.
	 * </p>
	 *
	 * <p>
	 * A property without such an annotation may still have an option provider, namely the
	 * implementation types of a polymorphic property - see
	 * {@link #optionProvider(PropertyDescriptor)}. The annotation is what tells the two apart.
	 * </p>
	 */
	public static Options optionsAnnotation(PropertyDescriptor property) {
		return customizations().getAnnotation(property, Options.class);
	}

	/**
	 * The {@link LabelProvider} for the options of the given property, or {@code null} for the
	 * default labels.
	 */
	public static LabelProvider optionLabels(PropertyDescriptor property) {
		return optionLabels(null, property);
	}

	/**
	 * The labels for the options of the given property, with the form model an option mapping may
	 * need - see {@link #optionProvider(ConfigurationItem, PropertyDescriptor)}.
	 */
	public static LabelProvider optionLabels(ConfigurationItem formModel, PropertyDescriptor property) {
		return PropertyOptions.optionLabelsOrNull(new ConfigPropertyOptions(formModel, property));
	}

}
