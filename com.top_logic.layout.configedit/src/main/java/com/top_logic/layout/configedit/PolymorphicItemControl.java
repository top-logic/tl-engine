/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.copy.ConfigCopier;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.values.ScriptImplOptionMapping;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.field.FixedOptionsFieldModel;
import com.top_logic.util.Resources;

/**
 * A control that renders a type selector dropdown and a nested {@link ConfigEditorControl} for
 * polymorphic {@link PolymorphicConfiguration} ITEM properties.
 *
 * <p>
 * Extends {@link ReactFormGroupControl} to render as a collapsible form group. The type selector is
 * the first child, and the nested config editor (if a type is selected) is the second child. When
 * the user selects a different type, the control creates a new configuration instance (through
 * {@link PolymorphicOptions}) and rebuilds the nested editor.
 * </p>
 */
public class PolymorphicItemControl extends ReactFormGroupControl {

	private final ConfigurationItem _parentConfig;

	private final PropertyDescriptor _property;

	private final BiFunction<ReactContext, ConfigurationItem, ConfigEditorControl> _editorFactory;

	private final ReactContext _context;

	private final PolymorphicOptions.Choices _choices;

	private final AbstractFieldModel _typeModel;

	private ConfigEditorControl _nestedEditor;

	private final ConfigFieldIndex _index;

	private final FieldModelListener _typeChangeListener;

	/**
	 * Whether the type selector accepts a change - see {@link ConfigEditorControl#_editable}, which
	 * this mirrors and which threads it here through {@link ConfigEditorControl#createPolymorphicGroup}.
	 * The selector is still rendered while {@code false} (via {@link AbstractFieldModel#setEditable(boolean)},
	 * the same mechanism {@link ReactFormFieldControl} already applies to a plain field), so the
	 * currently chosen type stays legible to the reader - only picking a different one is refused,
	 * both by the disabled client control and, since {@link ReactDropdownSelectControl} extends
	 * {@link ReactFormFieldControl}, by {@link ReactFormFieldControl#acceptsClientValue()} on the
	 * server should a stale or forged client message arrive anyway.
	 */
	private final boolean _editable;

	/**
	 * The {@link ReactFormFieldChromeControl#scriptingName() scripting name} of a type selector,
	 * independent of the language its label is shown in.
	 */
	public static final String TYPE_SELECTOR_NAME = "type";

	/**
	 * Creates a {@link PolymorphicItemControl}, deciding whether the type selector accepts a
	 * change.
	 *
	 * @param context
	 *        The React context.
	 * @param label
	 *        The group header label.
	 * @param parentConfig
	 *        The parent configuration item owning the property.
	 * @param property
	 *        The polymorphic ITEM property descriptor.
	 * @param editorFactory
	 *        Factory for creating nested editors (allows test subclass propagation).
	 * @param editable
	 *        Whether the type selector accepts a change - see {@link #_editable}.
	 * @param index
	 *        The {@link ConfigFieldIndex} to {@link ConfigFieldIndex#reportChange() report} a
	 *        change of the type to, {@code null} if nobody is collecting.
	 */
	public PolymorphicItemControl(ReactContext context, String label, ConfigurationItem parentConfig,
			PropertyDescriptor property,
			BiFunction<ReactContext, ConfigurationItem, ConfigEditorControl> editorFactory, boolean editable,
			ConfigFieldIndex index) {
		super(context, label, true, false, GroupBorder.SUBTLE, true, List.of(), List.of());
		_context = context;
		_parentConfig = parentConfig;
		_property = property;
		_editorFactory = editorFactory;
		_editable = editable;
		_index = index;
		_choices = PolymorphicOptions.compute(parentConfig, property);

		ConfigurationItem currentValue = (ConfigurationItem) parentConfig.value(property);
		List<Object> rawOptions = _choices.options();
		List<String> keys = new ArrayList<>(rawOptions.size());
		for (Object option : rawOptions) {
			keys.add(PolymorphicOptions.keyFor(option));
		}
		String currentKey = PolymorphicOptions.keyForItem(rawOptions, _choices.mapping(), currentValue);
		_typeModel = new AbstractFieldModel(currentKey);
		_typeModel.setMandatory(property.isMandatory());
		boolean nullable = property.isNullable();
		_typeModel.setNullable(nullable);
		_typeModel.setEditable(_editable);

		LabelProvider labelProvider = PolymorphicOptions.keyLabelProvider(rawOptions, _choices.mapping());

		if (showsSelector(_choices, currentValue, nullable)) {
			ReactDropdownSelectControl typeSelect = new ReactDropdownSelectControl(context,
				new FixedOptionsFieldModel(_typeModel, keys), labelProvider,
				LabelComparator.newCachingInstance(labelProvider), false);
			ReactFormFieldChromeControl typeChrome = new ReactFormFieldChromeControl(context,
				Resources.getInstance().getString(I18NConstants.TYPE_SELECTOR), property.isMandatory(), false, null,
				null, null, false, true, typeSelect);
			typeChrome.setAgentName(TYPE_SELECTOR_NAME);
			addChild(typeChrome);
		}

		if (currentValue != null) {
			_nestedEditor = editorFactory.apply(context, currentValue);
			addChild(_nestedEditor);
		}

		_typeChangeListener = new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				onTypeChanged(PolymorphicOptions.optionForKey(_choices.options(), (String) newValue));
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Ignored.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Ignored.
			}
		};
		_typeModel.addListener(_typeChangeListener);
	}

	/**
	 * Whether the type selector is shown for the given choices.
	 *
	 * <p>
	 * The selector is left out only where it would offer nothing: a single option that is already
	 * chosen and cannot be removed. It is shown for every other property: one with several options,
	 * a nullable one (the selector removes the value), one without a value (the selector is the only
	 * way to create it - also for a mandatory property), and one that accepts a script or a
	 * static method as implementation (the selector tells whether the value is implemented by a
	 * Java class, by a static method or as script, also where that is the only option).
	 * </p>
	 *
	 * @param choices
	 *        The options of the property.
	 * @param currentValue
	 *        The value of the property.
	 * @param nullable
	 *        Whether the property can be set to {@code null}.
	 */
	public static boolean showsSelector(PolymorphicOptions.Choices choices, Object currentValue,
			boolean nullable) {
		if (!choices.hasOptions()) {
			return false;
		}
		return choices.options().size() > 1 || nullable || currentValue == null
			|| choices.mapping() instanceof ScriptImplOptionMapping;
	}

	/**
	 * The property whose value this control chooses and edits.
	 */
	public PropertyDescriptor getProperty() {
		return _property;
	}

	/**
	 * The field holding the key of the selected type, see {@link PolymorphicOptions#keyFor(Object)}.
	 */
	public FieldModel getTypeModel() {
		return _typeModel;
	}

	/**
	 * The nested editor, or {@code null} if no type is selected.
	 */
	public ConfigEditorControl getNestedEditor() {
		return _nestedEditor;
	}

	private void onTypeChanged(Object selected) {
		ConfigurationItem oldConfig = (ConfigurationItem) _parentConfig.value(_property);

		if (_nestedEditor != null) {
			_nestedEditor.cleanupTree();
			getChildren().remove(_nestedEditor);
			_nestedEditor = null;
		}

		if (selected == null) {
			_parentConfig.update(_property, null);
			putState("children", getChildren());
			reportChange();
			return;
		}

		ConfigurationItem newConfig = (ConfigurationItem) _choices.mapping().toSelection(selected);
		if (oldConfig != null) {
			ConfigCopier.copyContent(new DefaultInstantiationContext(PolymorphicItemControl.class),
				oldConfig, newConfig, true);
		}
		_parentConfig.update(_property, newConfig);

		_nestedEditor = _editorFactory.apply(_context, newConfig);
		addChild(_nestedEditor);
		putState("children", getChildren());
		reportChange();
	}

	private void reportChange() {
		if (_index != null) {
			_index.reportChange();
		}
	}

	@Override
	protected void cleanupChildren() {
		_typeModel.removeListener(_typeChangeListener);
		super.cleanupChildren();
	}
}
