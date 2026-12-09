/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.values.edit.annotation.EntriesAsSelection;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl.GroupBorder;
import com.top_logic.layout.react.field.FixedOptionsFieldModel;

/**
 * The entries of a list property annotated with {@link EntriesAsSelection}, edited as the values
 * chosen in the properties of the entry type.
 *
 * <p>
 * Each property of the entry type is a {@link Choice}: one field holding the values of that
 * property over all entries. A change of a choice replaces the entries of the list by the
 * {@link #write() normal form} of all choices.
 * </p>
 *
 * @see #createControl(ReactContext, ConfigStructure)
 */
final class ConfigEntrySelection {

	private final ConfigurationItem _config;

	private final PropertyDescriptor _property;

	private final Class<? extends ConfigurationItem> _entryType;

	private final Runnable _changed;

	private final List<Choice> _choices = new ArrayList<>();

	private ConfigEntrySelection(ConfigurationItem config, PropertyDescriptor property,
			Class<? extends ConfigurationItem> entryType, Runnable changed) {
		_config = config;
		_property = property;
		_entryType = entryType;
		_changed = changed;
	}

	/**
	 * Creates the display of the given property, if it is annotated with {@link EntriesAsSelection}
	 * and can be edited as a selection.
	 *
	 * @param structure
	 *        A structured property of the configuration under edit.
	 * @return The field of the only property of the entry type, or the group of the fields of its
	 *         properties. {@code null} if the property is not annotated, or if the selection could
	 *         not hold what the list holds: the form then displays the entries.
	 */
	static ReactControl createControl(ReactContext context, ConfigStructure structure) {
		PropertyDescriptor property = structure.getProperty();
		if (ConfigControlService.annotation(property, EntriesAsSelection.class) == null) {
			return null;
		}
		ConfigEntrySelection selection = of(structure);
		if (selection == null) {
			return null;
		}
		ConfigControlService service = ConfigControlService.getInstance();
		List<ReactControl> fields = new ArrayList<>();
		boolean single = selection._choices.size() == 1;
		for (Choice choice : selection._choices) {
			choice.setEditable(structure.isEditable());
			ReactControl select = service.createSelect(context,
				new FixedOptionsFieldModel(choice, choice._options, true, null), structure.getFormModel(),
				choice._entryProperty);
			// A selection of many values needs the width of the row.
			fields.add(single ? structure.createField(context, select, true)
				: structure.createItemField(context, choice._entryProperty, select, true));
		}
		if (single) {
			return fields.get(0);
		}
		ReactFormGroupControl group =
			new ReactFormGroupControl(context, null, true, false, GroupBorder.SUBTLE, true, List.of(), fields);
		group.setHeader(structure.createHeader(context));
		return group;
	}

	/**
	 * The selection editing the given property, {@code null} if a selection cannot hold what the
	 * property holds or may hold.
	 */
	private static ConfigEntrySelection of(ConfigStructure structure) {
		PropertyDescriptor property = structure.getProperty();
		if (property.kind() != PropertyKind.LIST || property.getKeyProperty() != null
			|| property.isInstanceValued()) {
			return null;
		}
		Class<?> elementType = property.getElementType();
		if (!ConfigurationItem.class.isAssignableFrom(elementType)
			|| PolymorphicConfiguration.class.isAssignableFrom(elementType)) {
			return null;
		}
		Class<? extends ConfigurationItem> entryType = elementType.asSubclass(ConfigurationItem.class);
		ConfigurationItem config = structure.getConfig();
		ConfigEntrySelection selection =
			new ConfigEntrySelection(config, property, entryType, structure::reportChange);

		// The options of a property are those of an entry without values, since the field of the
		// property stands for all entries.
		ConfigurationItem prototype = TypedConfiguration.newConfigItem(entryType);
		ConfigurationDescriptor descriptor = prototype.descriptor();
		List<?> entries = (List<?>) config.value(property);
		for (Object entry : entries) {
			if (((ConfigurationItem) entry).descriptor() != descriptor) {
				// Replacing the entry would lose its type.
				return null;
			}
		}
		List<PropertyDescriptor> chosen = new ArrayList<>();
		for (PropertyDescriptor entryProperty : ConfigEditorControl.displayProperties(prototype)) {
			if (!ConfigEditorControl.isDisplayed(prototype, entryProperty)) {
				continue;
			}
			List<?> options = ConfigControlService.getInstance().valueOptions(prototype, entryProperty,
				structure.getFormModel());
			if (options == null) {
				return null;
			}
			chosen.add(entryProperty);
			selection.addChoice(entryProperty, options, entries);
		}
		if (chosen.isEmpty()) {
			return null;
		}
		for (Object entry : entries) {
			if (holdsOtherValue((ConfigurationItem) entry, chosen)) {
				return null;
			}
		}
		return selection;
	}

	private void addChoice(PropertyDescriptor entryProperty, List<?> options, List<?> entries) {
		_choices.add(new Choice(entryProperty, options, entries));
	}

	/**
	 * Whether the given entry holds a value in a property that is not chosen in a field: replacing
	 * the entry would lose this value.
	 */
	private static boolean holdsOtherValue(ConfigurationItem entry, List<PropertyDescriptor> chosen) {
		for (PropertyDescriptor property : entry.descriptor().getProperties()) {
			if (property.kind() != PropertyKind.DERIVED && !chosen.contains(property)
				&& entry.valueSet(property)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Replaces the entries of the list by the normal form of the chosen values.
	 *
	 * <p>
	 * The properties follow in their display order. A property that holds one value gets one entry
	 * for each chosen value, a property that holds several values gets one entry with all chosen
	 * values, and a property without chosen value gets no entry.
	 * </p>
	 */
	private void write() {
		List<ConfigurationItem> entries = new ArrayList<>();
		for (Choice choice : _choices) {
			List<?> values = (List<?>) choice.getValue();
			if (values.isEmpty()) {
				continue;
			}
			if (choice._several) {
				entries.add(entry(choice._entryProperty, values));
			} else {
				for (Object value : values) {
					entries.add(entry(choice._entryProperty, value));
				}
			}
		}
		_config.update(_property, entries);
		_changed.run();
	}

	private ConfigurationItem entry(PropertyDescriptor entryProperty, Object value) {
		ConfigurationItem entry = TypedConfiguration.newConfigItem(_entryType);
		entry.update(entryProperty, value);
		return entry;
	}

	/**
	 * The values of one property of the entry type over all entries of the list, as the value of
	 * one field: a list without duplicates, in the order of the entries.
	 */
	private final class Choice extends AbstractFieldModel {

		final PropertyDescriptor _entryProperty;

		final List<?> _options;

		/** Whether an entry holds several values in the property. */
		final boolean _several;

		Choice(PropertyDescriptor entryProperty, List<?> options, List<?> entries) {
			super(values(entryProperty, entries));
			_entryProperty = entryProperty;
			_options = options;
			_several = ConfigControlService.isMultiple(entryProperty);
		}

		@Override
		public void setValue(Object value) {
			List<Object> chosen = new ArrayList<>();
			if (value instanceof Collection<?> selection) {
				addDistinct(chosen, selection);
			}
			if (chosen.equals(getValue())) {
				return;
			}
			super.setValue(chosen);
			write();
		}

		private static List<Object> values(PropertyDescriptor entryProperty, List<?> entries) {
			List<Object> result = new ArrayList<>();
			for (Object entry : entries) {
				Object value = ((ConfigurationItem) entry).value(entryProperty);
				addDistinct(result, value instanceof Collection<?> several ? several : Collections.singletonList(value));
			}
			return result;
		}

		private static void addDistinct(List<Object> result, Collection<?> values) {
			for (Object value : values) {
				if (!ConfigValidation.isEmpty(value) && !result.contains(value)) {
					result.add(value);
				}
			}
		}
	}

}
