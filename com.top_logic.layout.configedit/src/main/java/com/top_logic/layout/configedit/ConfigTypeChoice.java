/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.layout.AbstractResourceProvider;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.form.values.ScriptImplOptionMapping;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.util.Resources;

/**
 * The options offered when a value of a polymorphic property is created - an entry of a collection,
 * the value of an item -, prepared for display.
 *
 * <p>
 * A property accepts either a single option or one of many. Callers use {@link #of(ConfigChildren)}
 * or {@link #of(PolymorphicOptions.Choices)} to obtain the choices in display order and, when there
 * is more than {@link #isUnique() one}, let the user pick one - for instance with the
 * {@link #createButton(ReactContext, String, Consumer) button} offering them - before creating the
 * value from the picked {@link Choice#option() option}.
 * </p>
 *
 * <p>
 * An option need not be a type: an {@link com.top_logic.layout.form.values.edit.annotation.Options
 * options function} may offer templates, which its
 * {@link com.top_logic.layout.form.values.edit.OptionMapping} turns into prefilled configurations.
 * Each option is labelled as {@link PolymorphicOptions.Choices#labelOf(Object)} says.
 * </p>
 */
public final class ConfigTypeChoice {

	/**
	 * The {@link ReactDropdownSelectControl#scriptingName() scripting name} of the
	 * {@link #createButton(ReactContext, String, Consumer) button offering the choice}, independent
	 * of the language its label is shown in.
	 */
	public static final String CHOOSE_BUTTON_NAME = "choose";

	/**
	 * The {@link ReactFormFieldChromeControl#scriptingName() scripting name} of the
	 * {@link #createTypeDisplay(ReactContext, String, String) field displaying the type} of a value,
	 * independent of the language its label is shown in.
	 */
	public static final String TYPE_DISPLAY_NAME = "type";

	/**
	 * One selectable option.
	 *
	 * @param label
	 *        The human-readable name of the option.
	 * @param option
	 *        The option value to create the value from, e.g. with
	 *        {@link PolymorphicOptions.Choices#create(Object)} or
	 *        {@link ConfigChildren#newElement(Object)}.
	 */
	public record Choice(String label, Object option) {
		// record
	}

	private final List<Choice> _choices;

	private ConfigTypeChoice(List<Choice> choices) {
		_choices = choices;
	}

	/**
	 * The element types the given property accepts, see {@link #of(PolymorphicOptions.Choices)}.
	 */
	public static ConfigTypeChoice of(ConfigChildren children) {
		return of(children.allowedTypes());
	}

	/**
	 * The given options: the {@link PolymorphicOptions.Choices#validDefault() declared default}
	 * first, the others ordered by label, the
	 * {@link ScriptImplOptionMapping#getAdditionalOptions() method and script option} last.
	 *
	 * <p>
	 * The default is the usual pick, e.g. an API key among the entries of an authentication. It is
	 * offered first, not picked: the user still chooses before a value is created.
	 * </p>
	 */
	public static ConfigTypeChoice of(PolymorphicOptions.Choices allowed) {
		List<Choice> choices = new ArrayList<>();
		for (Object option : allowed.options()) {
			choices.add(new Choice(allowed.labelOf(option), option));
		}
		Object defaultOption = allowed.validDefault();
		Comparator<Choice> defaultFirst =
			Comparator.comparing(choice -> choice.option().equals(defaultOption) ? 0 : 1);
		Comparator<Choice> byLabel = Comparator.comparing(Choice::label);
		if (allowed.mapping() instanceof ScriptImplOptionMapping script) {
			Comparator<Object> optionOrder = script.additionalOptionsLast((left, right) -> 0);
			choices.sort(defaultFirst.thenComparing(Choice::option, optionOrder).thenComparing(byLabel));
		} else {
			choices.sort(defaultFirst.thenComparing(byLabel));
		}
		return new ConfigTypeChoice(choices);
	}

	/**
	 * The available choices in the order they are offered, see
	 * {@link #of(PolymorphicOptions.Choices)}.
	 */
	public List<Choice> choices() {
		return _choices;
	}

	/**
	 * Whether there is nothing to choose, because the property accepts at most one element type.
	 *
	 * <p>
	 * The caller adds the {@link #single() single} type directly instead of asking the user.
	 * </p>
	 */
	public boolean isUnique() {
		return _choices.size() <= 1;
	}

	/**
	 * The only available option, or {@code null} if the property declares no options at all.
	 *
	 * @see #isUnique()
	 */
	public Object single() {
		return _choices.isEmpty() ? null : _choices.get(0).option();
	}

	/**
	 * A button offering the {@link #choices()} in a list that opens on click: picking one is the
	 * action the button stands for.
	 *
	 * <p>
	 * A select in the shape {@link SelectDisplay#BUTTON}, showing the icon for adding. Picking an
	 * option hands it to the given action and empties the select again, so that the same option can
	 * be picked once more. Each option explains itself by the documentation of the type it stands
	 * for, if it stands for one. The button is addressed by {@link #CHOOSE_BUTTON_NAME} in recorded
	 * scripts.
	 * </p>
	 *
	 * @param context
	 *        The React context.
	 * @param label
	 *        The tooltip and accessible name of the button, saying what picking an option does.
	 * @param onPick
	 *        The action taking the picked {@link Choice#option() option}.
	 */
	public ReactDropdownSelectControl createButton(ReactContext context, String label, Consumer<Object> onPick) {
		List<Object> options = new ArrayList<>(_choices.size());
		Map<Object, String> labels = new IdentityHashMap<>();
		for (Choice choice : _choices) {
			options.add(choice.option());
			labels.put(choice.option(), choice.label());
		}
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(List.of(), options, false);
		model.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				Object picked = picked(newValue);
				if (picked == null) {
					return;
				}
				model.setValue(List.of());
				onPick.accept(picked);
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Ignored.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Ignored.
			}
		});
		// The options are offered in the order of the choices.
		ReactDropdownSelectControl result = new ReactDropdownSelectControl(context, model,
			new ChoiceLabels(labels), null, false, SelectDisplay.BUTTON);
		result.setButtonImage(Icons.CONFIG_LIST_ADD);
		result.setLabel(label);
		result.setScriptingName(CHOOSE_BUTTON_NAME);
		return result;
	}

	/**
	 * The read-only field displaying the type a value was created as.
	 *
	 * <p>
	 * Once created, a value keeps its type: the type is displayed, not chosen. A value of another
	 * type is created by removing the value and picking another option.
	 * </p>
	 *
	 * @param context
	 *        The React context.
	 * @param typeLabel
	 *        The label of the type, see {@link PolymorphicOptions.Choices#typeLabel(ConfigurationItem)}.
	 * @param typeTooltip
	 *        The tooltip of the type, naming the class the label leaves out, see
	 *        {@link PolymorphicOptions.Choices#typeTooltip(ConfigurationItem)}; {@code null} for none.
	 */
	public static ReactFormFieldChromeControl createTypeDisplay(ReactContext context, String typeLabel,
			String typeTooltip) {
		ReactTextControl value = new ReactTextControl(context, typeLabel);
		value.setTooltip(typeTooltip, typeLabel, true);
		ReactFormFieldChromeControl result = new ReactFormFieldChromeControl(context,
			Resources.getInstance().getString(I18NConstants.TYPE), false, false, null, null, null, false, true,
			value);
		result.setAgentName(TYPE_DISPLAY_NAME);
		// On the label, too, where every other field is explained.
		result.setTooltip(typeTooltip, typeLabel, true);
		return result;
	}

	/**
	 * The option a value of the select names, {@code null} for an empty one.
	 */
	private static Object picked(Object value) {
		if (value instanceof Collection<?> values) {
			return values.isEmpty() ? null : values.iterator().next();
		}
		return value;
	}

	/**
	 * Labels of the options of the {@link ConfigTypeChoice#createButton(ReactContext, String, Consumer)
	 * button}: the labels of the choices, explained by the documentation of the type an option
	 * stands for.
	 */
	private static final class ChoiceLabels extends AbstractResourceProvider {

		private final Map<Object, String> _labels;

		ChoiceLabels(Map<Object, String> labels) {
			_labels = labels;
		}

		@Override
		public String getLabel(Object object) {
			String label = _labels.get(object);
			return label != null ? label : PolymorphicOptions.labelFor(object);
		}

		@Override
		public String getTooltip(Object object) {
			return PolymorphicOptions.typeTooltip(object);
		}
	}
}
