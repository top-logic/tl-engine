/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.BiFunction;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationListener;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.copy.ConfigCopier;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.configedit.ConfigValidation.Violation;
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
 *
 * <p>
 * An optional property without value shows a <em>proposal</em>, if its
 * {@link PolymorphicOptions#defaultImplementation(PolymorphicOptions.Choices, PropertyDescriptor)
 * default implementation} needs a value to be complete (it has a mandatory property): the type
 * selector names this implementation and its editor is displayed, so that the user enters the
 * value without choosing a type first. The proposal is not the value of the property. It becomes
 * the value when the user enters something into it, and the property has no value again when the
 * user removes all that was entered. A form that is saved with an untouched proposal therefore
 * stores no value. A default implementation that is complete without input is not proposed: it
 * could not be told apart from a value that is set.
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
	 * The proposal displayed for the property, see the class comment; {@code null} if the property
	 * had a value when this control was built, proposes nothing, or the user chose another type.
	 */
	private ConfigurationItem _proposal;

	/**
	 * A copy of the {@link #_proposal} in the state it was created in, to tell whether the user
	 * entered something.
	 */
	private ConfigurationItem _untouchedProposal;

	private final ConfigurationListener _proposalListener = change -> storeProposal();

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
		if (currentValue == null && editable) {
			propose();
		}
		ConfigurationItem displayed = currentValue == null ? _proposal : currentValue;
		List<Object> rawOptions = _choices.options();
		List<String> keys = new ArrayList<>(rawOptions.size());
		for (Object option : rawOptions) {
			keys.add(PolymorphicOptions.keyFor(option));
		}
		String currentKey = PolymorphicOptions.keyForItem(rawOptions, _choices.mapping(), displayed);
		_typeModel = new AbstractFieldModel(currentKey);
		_typeModel.setMandatory(property.isMandatory());
		boolean nullable = property.isNullable();
		_typeModel.setNullable(nullable);
		_typeModel.setEditable(_editable);

		LabelProvider labelProvider = PolymorphicOptions.keyLabelProvider(rawOptions);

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

		if (displayed != null) {
			_nestedEditor = editorFactory.apply(context, displayed);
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
	 * Creates the {@link #_proposal} of a property without value, if it has one.
	 */
	private void propose() {
		if (_property.isMandatory() || !_choices.hasOptions()) {
			return;
		}
		Object option = PolymorphicOptions.defaultImplementation(_choices, _property);
		if (option == null) {
			return;
		}
		ConfigurationItem untouched = (ConfigurationItem) _choices.mapping().toSelection(option);
		if (!needsValue(untouched)) {
			return;
		}
		_untouchedProposal = untouched;
		_proposal = (ConfigurationItem) _choices.mapping().toSelection(option);
		_proposal.addConfigurationListener(null, _proposalListener);
	}

	private static boolean needsValue(ConfigurationItem item) {
		for (Violation violation : ConfigValidation.check(item).violations()) {
			if (violation.missing()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Makes the {@link #_proposal} the value of the property if the user entered something into it,
	 * and removes it from the property if nothing is entered any longer.
	 *
	 * <p>
	 * Called on each change of the proposal, before the field that caused the change informs its
	 * own listeners: the check of the form that follows sees the property in its new state.
	 * </p>
	 */
	private void storeProposal() {
		boolean entered = !SameValues.INSTANCE.sameValues(_proposal, _untouchedProposal);
		boolean stored = _parentConfig.value(_property) == _proposal;
		if (entered == stored) {
			return;
		}
		_parentConfig.update(_property, entered ? _proposal : null);
		reportChange();
	}

	/**
	 * Compares the values of the properties of two items of the same type.
	 *
	 * <p>
	 * In contrast to {@link ConfigEquality#INSTANCE_ALL_BUT_DERIVED}, a mandatory property that was
	 * set to its initial value is the same as one never set: a field the user filled and cleared
	 * again holds no input.
	 * </p>
	 */
	private static final class SameValues extends ConfigEquality {

		static final SameValues INSTANCE = new SameValues();

		private SameValues() {
			super(CompareMode.VALUE, CompareMode.VALUE, CompareMode.IGNORE, CompareMode.IGNORE);
		}

		boolean sameValues(ConfigurationItem left, ConfigurationItem right) {
			for (PropertyDescriptor property : left.descriptor().getProperties()) {
				if (!equalsPropertyValue(left.value(property), right.value(property), property, new HashSet<>())) {
					return false;
				}
			}
			return true;
		}
	}

	private void dropProposal() {
		if (_proposal == null) {
			return;
		}
		_proposal.removeConfigurationListener(null, _proposalListener);
		_proposal = null;
		_untouchedProposal = null;
	}

	/**
	 * Whether the type selector is shown for the given choices.
	 *
	 * <p>
	 * The selector is left out only where it would offer nothing: a single option that is already
	 * chosen and cannot be removed. It is shown for every other property: one with several options,
	 * a nullable one (the selector removes the value), one without a value (the selector is the only
	 * way to create it - also for a mandatory property), and one that accepts a script as
	 * implementation (the selector tells whether the value is implemented in Java or as script, also
	 * where the script is the only option).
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
		dropProposal();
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
		dropProposal();
		super.cleanupChildren();
	}
}
