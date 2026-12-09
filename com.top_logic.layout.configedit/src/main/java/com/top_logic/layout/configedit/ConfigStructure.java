/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.Set;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.layout.form.values.edit.Labels;
import com.top_logic.layout.form.values.edit.annotation.DisplayMinimized;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.util.Resources;

/**
 * A structured property of a configuration under edit, as a {@link ConfigEditorControl} hands it to
 * a {@link ConfigAnnotationControlProvider} that displays the property in its own way.
 *
 * <p>
 * A structured property holds an item or a collection of items: its
 * {@link PropertyDescriptor#kind() kind} is {@link PropertyKind#ITEM}, {@link PropertyKind#LIST},
 * {@link PropertyKind#ARRAY} or {@link PropertyKind#MAP}. Such a property has no field model, since
 * its value is not edited in one field. The provider changes the value in the
 * {@link #getConfig() configuration} itself and {@link #reportChange() reports} the change.
 * </p>
 *
 * <p>
 * The methods creating controls build the parts a provider composes its display from as the
 * editor itself builds them: with the same label, help, editability, form model and field index.
 * </p>
 *
 * @see ConfigAnnotationControlProvider#createStructureControl(ReactContext, ConfigStructure,
 *      java.lang.annotation.Annotation)
 */
public final class ConfigStructure {

	/**
	 * Creates the nested editors of a {@link ConfigStructure}.
	 */
	@FunctionalInterface
	interface EditorFactory {

		/**
		 * Creates the editor of the given item, not displaying the given properties.
		 */
		ConfigEditorControl createEditor(ReactContext context, ConfigurationItem item,
				Set<PropertyDescriptor> hiddenProperties);
	}

	private final ConfigurationItem _config;

	private final PropertyDescriptor _property;

	private final ConfigurationItem _formModel;

	private final ConfigFieldIndex _index;

	private final boolean _editable;

	private final String _label;

	private final String _tooltip;

	private final EditorFactory _editors;

	/**
	 * Creates a {@link ConfigStructure}.
	 *
	 * @param config
	 *        The item holding the property.
	 * @param property
	 *        The structured property.
	 * @param formModel
	 *        The root of the configuration under edit.
	 * @param index
	 *        The index of the fields of the form, {@code null} if nobody collects them.
	 * @param editable
	 *        Whether the form accepts changes of the property.
	 * @param label
	 *        The label of the property in the form.
	 * @param tooltip
	 *        The help of the property as HTML, {@code null} if it has none.
	 * @param editors
	 *        Creates the editors of the items of the property.
	 */
	ConfigStructure(ConfigurationItem config, PropertyDescriptor property, ConfigurationItem formModel,
			ConfigFieldIndex index, boolean editable, String label, String tooltip, EditorFactory editors) {
		_config = config;
		_property = property;
		_formModel = formModel;
		_index = index;
		_editable = editable;
		_label = label;
		_tooltip = tooltip;
		_editors = editors;
	}

	/**
	 * The item holding the {@link #getProperty() property}.
	 */
	public ConfigurationItem getConfig() {
		return _config;
	}

	/**
	 * The structured property to display.
	 */
	public PropertyDescriptor getProperty() {
		return _property;
	}

	/**
	 * The root of the configuration under edit: what the form edits as a whole.
	 */
	public ConfigurationItem getFormModel() {
		return _formModel;
	}

	/**
	 * Whether the form accepts changes of the property. A form that only displays the configuration
	 * offers no action that changes it.
	 */
	public boolean isEditable() {
		return _editable;
	}

	/**
	 * The label of the property in the form.
	 */
	public String getLabel() {
		return _label;
	}

	/**
	 * The label of the property as heading of a group, with the help of the property as tooltip.
	 */
	public ReactTextControl createHeader(ReactContext context) {
		return header(context, _label, _tooltip);
	}

	/**
	 * Displays the given input as the field of the property: with the label and the help of the
	 * property.
	 *
	 * @param input
	 *        The control displaying and editing the value.
	 * @param wholeLine
	 *        Whether the field takes the whole row of the form.
	 */
	public ReactFormFieldChromeControl createField(ReactContext context, ReactControl input, boolean wholeLine) {
		return field(context, _label, _tooltip, _property.isMandatory(), input, wholeLine);
	}

	/**
	 * Displays the given input as a field of the items the property holds: with the label and the
	 * help of the given property of these items.
	 *
	 * @param itemProperty
	 *        The property of the items whose label and help the field shows.
	 * @param input
	 *        The control displaying and editing the values.
	 * @param wholeLine
	 *        Whether the field takes the whole row of the form.
	 */
	public ReactFormFieldChromeControl createItemField(ReactContext context, PropertyDescriptor itemProperty,
			ReactControl input, boolean wholeLine) {
		return field(context, label(itemProperty), tooltip(itemProperty), false, input, wholeLine);
	}

	/**
	 * Creates the editor of an item the property holds, as the form creates it for an item it
	 * displays itself.
	 *
	 * @param item
	 *        The item to edit.
	 * @param hiddenProperties
	 *        The properties of the item the editor does not display, since the caller displays them
	 *        itself.
	 */
	public ConfigEditorControl createEditor(ReactContext context, ConfigurationItem item,
			Set<PropertyDescriptor> hiddenProperties) {
		return _editors.createEditor(context, item, hiddenProperties);
	}

	/**
	 * Creates the group of a collection as the form displays a collection property: headed by the
	 * label of the given property with the button adding an entry, the entries below.
	 *
	 * @param collection
	 *        The collection to edit, e.g. a {@link ConfigCollectionValue} of the given property, or a
	 *        collection that treats its entries in its own way.
	 * @param property
	 *        The collection property whose label and help head the group. The group is closed if
	 *        this property is annotated with {@link DisplayMinimized}.
	 */
	public ReactFormGroupControl createCollectionGroup(ReactContext context, ConfigCollection collection,
			PropertyDescriptor property) {
		ConfigListEditorControl listEditor = new ConfigListEditorControl(context, collection,
			PolymorphicOptions.Choices.NONE, _index, _editable, _formModel);
		return ConfigEditorControl.collectionGroup(context, listEditor,
			header(context, label(property), tooltip(property)), ConfigEditorControl.isDisplayedClosed(property));
	}

	/**
	 * Reports that the provider changed the value of the property, or a value nested in it, other
	 * than through a field or an editor created here.
	 *
	 * <p>
	 * The form then knows that the configuration differs from the stored one.
	 * </p>
	 *
	 * @see ConfigFieldIndex#reportChange()
	 */
	public void reportChange() {
		if (_index != null) {
			_index.reportChange();
		}
	}

	private static String label(PropertyDescriptor property) {
		return Labels.propertyLabel(property, false);
	}

	private static String tooltip(PropertyDescriptor property) {
		return Resources.getInstance().getString(property.labelKey(null).tooltip(), null);
	}

	private static ReactFormFieldChromeControl field(ReactContext context, String label, String tooltip,
			boolean mandatory, ReactControl input, boolean wholeLine) {
		ReactFormFieldChromeControl chrome = new ReactFormFieldChromeControl(context, label, mandatory, false,
			null, null, null, wholeLine, true, input);
		if (tooltip != null && !tooltip.isEmpty()) {
			chrome.setTooltip(tooltip, label, true);
		}
		return chrome;
	}

	private static ReactTextControl header(ReactContext context, String label, String tooltip) {
		ReactTextControl header = new ReactTextControl(context, label);
		if (tooltip != null && !tooltip.isEmpty()) {
			header.setTooltip(tooltip, label, true);
		}
		return header;
	}

}
