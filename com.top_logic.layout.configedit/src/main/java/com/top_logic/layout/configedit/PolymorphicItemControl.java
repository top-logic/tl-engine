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
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.values.edit.Labels;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.ButtonSize;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.util.Resources;

/**
 * A control for a polymorphic {@link PolymorphicConfiguration} ITEM property: it creates the value
 * from one of the options of the property, shows the type the value was created as, and edits the
 * value in a nested {@link ConfigEditorControl}.
 *
 * <p>
 * Extends {@link ReactFormGroupControl} to render as a collapsible form group. While the property
 * has no value, the group offers to create it in a field for the type: a button listing the options
 * where there is more than one (see
 * {@link ConfigTypeChoice#createButton(ReactContext, String, java.util.function.Consumer)}), a plain
 * button creating the value of the only option otherwise. Once set, the value keeps the type it was
 * created as: the type is displayed as the first field of the nested editor, and the header offers
 * to remove the value, after which the options are offered again.
 * </p>
 *
 * <p>
 * The field for the type is the field of the property in the {@link ConfigFieldIndex}: a
 * {@link ConfigValidation} finding about the property - a mandatory one left empty - is drawn
 * there, as at any other field.
 * </p>
 */
public class PolymorphicItemControl extends ReactFormGroupControl {

	private final ConfigurationItem _parentConfig;

	private final PropertyDescriptor _property;

	private final BiFunction<ReactContext, ConfigurationItem, ConfigEditorControl> _editorFactory;

	private final ReactContext _context;

	private final PolymorphicOptions.Choices _choices;

	private ConfigEditorControl _nestedEditor;

	/**
	 * The field offering to create the value while there is none, {@code null} otherwise.
	 */
	private ReactFormFieldChromeControl _createField;

	/**
	 * The model of {@link #_createField}, registered in {@link #_index} for the property.
	 */
	private ConfigFieldModel _createModel;

	private final ConfigFieldIndex _index;

	/**
	 * Whether the value may be created and removed - see {@link ConfigEditorControl#_editable},
	 * which this mirrors and which threads it here through
	 * {@link ConfigEditorControl#createPolymorphicGroup}. While {@code false}, the header offers no
	 * action at all, and the type of the value is still displayed.
	 */
	private final boolean _editable;

	/**
	 * Creates a {@link PolymorphicItemControl}.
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
	 *        Whether the value may be created and removed - see {@link #_editable}.
	 * @param index
	 *        The {@link ConfigFieldIndex} to {@link ConfigFieldIndex#reportChange() report} a
	 *        change of the value to.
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

		build();
		addCleanupAction(this::removeCreateField);
	}

	/**
	 * The property whose value this control creates and edits.
	 */
	public PropertyDescriptor getProperty() {
		return _property;
	}

	/**
	 * The nested editor, or {@code null} if the property has no value.
	 */
	public ConfigEditorControl getNestedEditor() {
		return _nestedEditor;
	}

	/**
	 * Builds the header actions and the body for the current value of the property.
	 */
	private void build() {
		ConfigurationItem value = (ConfigurationItem) _parentConfig.value(_property);
		setHeaderActions(headerActions(value));

		if (value == null) {
			ReactControl create = createControl();
			if (create != null) {
				_createModel = new ConfigFieldModel(_parentConfig, _property);
				_index.register(_parentConfig, _property, _createModel);
				_createField = new ReactFormFieldChromeControl(_context,
					Resources.getInstance().getString(I18NConstants.TYPE), create);
				_createField.setRequired(_createModel.isMandatory());
				_createField.setFieldModel(_createModel);
				addChild(_createField);
			}
		} else {
			_nestedEditor = _editorFactory.apply(_context, value);
			if (_choices.showsType()) {
				_nestedEditor.addLeadingField(ConfigTypeChoice.createTypeDisplay(_context, _choices.typeLabel(value),
				_choices.typeTooltip(value)));
			}
			addChild(_nestedEditor);
		}
	}

	/**
	 * The actions the header offers for the given value: removing it - none while there is no
	 * value or while not {@link #_editable}.
	 */
	private List<ReactControl> headerActions(ConfigurationItem value) {
		List<ReactControl> result = new ArrayList<>();
		if (!_editable || !_choices.hasOptions() || value == null) {
			return result;
		}
		// Also for a mandatory property: the options are offered again, and the property is missing
		// until one is picked, see ConfigValidation.
		result.add(iconButton(Resources.getInstance().getString(I18NConstants.REMOVE_VALUE),
			Icons.CONFIG_LIST_REMOVE, this::removeValue));
		return result;
	}

	/**
	 * The control creating the value: the button listing the options, or a plain button for the
	 * only one - {@code null} while not {@link #_editable} or without options.
	 */
	private ReactControl createControl() {
		if (!_editable || !_choices.hasOptions()) {
			return null;
		}
		String label = Resources.getInstance()
			.getString(I18NConstants.SET_VALUE__PROPERTY.fill(Labels.propertyLabel(_property, false)));
		ConfigTypeChoice choice = ConfigTypeChoice.of(_choices);
		if (!choice.isUnique()) {
			return choice.createButton(_context, label, this::setValue);
		}
		if (choice.choices().isEmpty()) {
			return null;
		}
		return iconButton(label, Icons.CONFIG_LIST_ADD, () -> setValue(choice.single()));
	}

	/**
	 * The field offering to create the value, {@code null} while the property has a value or none
	 * can be created.
	 */
	public ReactFormFieldChromeControl getCreateField() {
		return _createField;
	}

	private ReactButtonControl iconButton(String label, ThemeImage image,
			Runnable action) {
		ReactButtonControl result = new ReactButtonControl(_context, label, ctx -> action.run());
		result.setImage(image);
		result.setDisplayMode(ButtonDisplayMode.ICON_ONLY);
		result.setSize(ButtonSize.SMALL);
		return result;
	}

	/**
	 * Sets the property to a value created from the given option, with the defaults of its
	 * mandatory polymorphic properties, see {@link PolymorphicOptions#withDefaults(ConfigurationItem)}.
	 */
	private void setValue(Object option) {
		_parentConfig.update(_property, PolymorphicOptions.withDefaults(_choices.create(option)));
		rebuild();
		// The first field of the created value is where the user goes on.
		requestFocus();
	}

	/**
	 * Removes the value of the property, so that the options are offered again.
	 */
	private void removeValue() {
		_parentConfig.update(_property, null);
		rebuild();
		// The user emptied the property: what is missing now is shown right away, as at a field the
		// user cleared.
		if (_createModel != null) {
			_createModel.setRevealed(true);
		}
	}

	private void removeCreateField() {
		if (_createField != null) {
			_index.unregister(_parentConfig, _property);
			_createModel.detach();
			_createField.cleanupTree();
			getChildren().remove(_createField);
			_createField = null;
			_createModel = null;
		}
	}

	private void rebuild() {
		// The content is built anew completely even if the one before fails to be disposed.
		TeardownScope.run(this::replaceContent);
	}

	private void replaceContent() {
		removeCreateField();
		if (_nestedEditor != null) {
			_nestedEditor.cleanupTree();
			getChildren().remove(_nestedEditor);
			_nestedEditor = null;
		}
		build();
		putState("children", getChildren());
		_index.reportChange();
	}

}
