/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;
import java.util.function.Supplier;

import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.configedit.ConfigAnnotationControlProvider;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigSelectFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.values.edit.IdentityOptionMapping;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.field.FixedOptionsFieldModel;

/**
 * Creates the control of the React UI for a property annotated with {@link ConfiguredModel}: a
 * choice among the models of the configured LLM providers that also accepts a name that is not
 * offered.
 *
 * <p>
 * The models are those of {@link ConfiguredModels#of(com.top_logic.basic.config.ConfigurationItem)}
 * for the configuration the form edits. They are read when the list of the choice is requested, so
 * that a model added to a provider of the same form is offered.
 * </p>
 *
 * <p>
 * A property that names an option function is offered the options of that function instead, and
 * the entered name becomes a value of the property type.
 * </p>
 */
public class ConfiguredModelControlProvider implements ConfigAnnotationControlProvider<ConfiguredModel> {

	private static final LabelProvider LABELS = object -> object == null ? "" : object.toString();

	@Override
	public boolean accepts(ConfigFieldModel model, ConfiguredModel annotation) {
		if (model instanceof ConfigSelectFieldModel select) {
			return !select.isMultiple() && select.getOptionMapping() == IdentityOptionMapping.INSTANCE
				&& namesReference(model.getProperty());
		}
		return ConfigControlService.holdsText(model);
	}

	@Override
	public ReactControl createControl(ReactContext context, ConfigFieldModel model, ConfiguredModel annotation) {
		if (model instanceof ConfigSelectFieldModel select) {
			ReactDropdownSelectControl choice = new ReactDropdownSelectControl(context, select, LABELS, null, false);
			choice.setFreeEntry(ModelRef::parse);
			return choice;
		}
		return createChoice(context, new ModelChoice(model, options(model), false), false);
	}

	/**
	 * Creates the choice among the options of the given model that also accepts an entered text.
	 *
	 * @param customOrder
	 *        Whether the user arranges the chosen values.
	 */
	static ReactDropdownSelectControl createChoice(ReactContext context, ModelChoice choice, boolean customOrder) {
		ReactDropdownSelectControl result = new ReactDropdownSelectControl(context, choice, LABELS, null, customOrder);
		result.setFreeEntry(text -> text);
		return result;
	}

	/**
	 * The texts offered for the property of the given model: references to the models for a
	 * property holding a {@link ModelRef}, model names for a text property.
	 */
	static Supplier<List<String>> options(ConfigFieldModel model) {
		boolean references = namesReference(model.getProperty());
		return () -> texts(ConfiguredModels.of(model.getFormModel()), references);
	}

	/**
	 * The given models as texts.
	 *
	 * @param references
	 *        Whether the texts are references to the models, written {@code provider/model} or
	 *        only {@code model}, instead of the model names without provider.
	 */
	static List<String> texts(ConfiguredModels models, boolean references) {
		if (!references) {
			return models.modelNames();
		}
		return models.references().stream().map(ModelRef::toString).toList();
	}

	private static boolean namesReference(PropertyDescriptor property) {
		return property.getType() == ModelRef.class;
	}

	/**
	 * A text field offered as a choice among texts that are read whenever they are requested.
	 *
	 * <p>
	 * The empty text of the field is no chosen value.
	 * </p>
	 */
	static class ModelChoice extends FixedOptionsFieldModel {

		private final Supplier<List<String>> _options;

		/**
		 * Creates a {@link ModelChoice}.
		 *
		 * @param field
		 *        The field holding the chosen text, or the chosen texts as list.
		 * @param options
		 *        Delivers the texts to choose from.
		 * @param multiple
		 *        Whether several texts are chosen.
		 */
		ModelChoice(FieldModel field, Supplier<List<String>> options, boolean multiple) {
			super(field, List.of(), multiple, null);
			_options = options;
		}

		@Override
		public List<?> getOptions() {
			return _options.get();
		}

		@Override
		public Object getValue() {
			Object value = super.getValue();
			return "".equals(value) ? null : value;
		}
	}

}
