/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

import com.top_logic.ai.core.provider.health.FailoverConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.configedit.ConfigAnnotationControlProvider;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigSelectFieldModel;
import com.top_logic.layout.configedit.ConfigStructure;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.values.edit.IdentityOptionMapping;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.field.FixedOptionsFieldModel;
import com.top_logic.util.Resources;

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
 *
 * <p>
 * The fallback models of a model, a list of {@link FailoverConfig.Target}s, are displayed as one
 * field in which several models are chosen and arranged.
 * </p>
 *
 * <p>
 * The empty field of a property that is {@link ConfiguredModel#firstAvailableIfEmpty() served by
 * the first available model} displays that rule and the model a run would use at the moment.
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
		ReactDropdownSelectControl choice;
		if (model instanceof ConfigSelectFieldModel select) {
			choice = new ReactDropdownSelectControl(context, select, LABELS, null, false);
			choice.setFreeEntry(ModelRef::parse);
		} else {
			choice = createChoice(context, new ModelChoice(model, options(model), false), false);
		}
		if (annotation.firstAvailableIfEmpty()) {
			LLMProviderService providers =
				LLMProviderService.Module.INSTANCE.isActive() ? LLMProviderService.getInstance() : null;
			choice.setPlaceholder(Resources.getInstance().getString(firstAvailable(providers)));
		}
		return choice;
	}

	/**
	 * What the empty field of a property displays that is
	 * {@link ConfiguredModel#firstAvailableIfEmpty() served by the first available model}: this
	 * rule, with the model a run would use at the moment.
	 *
	 * @param providers
	 *        The running service, {@code null} if it does not run. The model is the one of the
	 *        running service also in the form of the {@link LLMProviderService} itself: which
	 *        provider is available depends on its credentials, which the configuration under edit
	 *        does not hold.
	 */
	static ResKey firstAvailable(LLMProviderService providers) {
		ModelRef current = providers == null ? null : providers.defaultTarget();
		return current == null ? I18NConstants.FIRST_AVAILABLE_MODEL
			: I18NConstants.FIRST_AVAILABLE_MODEL__MODEL.fill(current.toString());
	}

	/**
	 * Displays the fallback models of a model as one field: the references to the models, in the
	 * order in which they are tried.
	 *
	 * <p>
	 * Each fallback model is an item with one property. As a list of such items, the fallback
	 * models would be a list of entries of one field each.
	 * </p>
	 */
	@Override
	public ReactControl createStructureControl(ReactContext context, ConfigStructure structure,
			ConfiguredModel annotation) {
		PropertyDescriptor property = structure.getProperty();
		if (property.kind() != PropertyKind.LIST || property.getElementType() != FailoverConfig.Target.class) {
			return null;
		}
		FallbackModels field = new FallbackModels(structure.getConfig(), property, structure::reportChange);
		field.setEditable(structure.isEditable());
		ModelChoice choice =
			new ModelChoice(field, () -> texts(ConfiguredModels.of(structure.getFormModel()), true), true);
		return structure.createField(context, createChoice(context, choice, true), true);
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
	 *        Whether the texts are references to the models, written {@code provider/model},
	 *        instead of the model names without provider.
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
	 * The fallback models of a model as a list of references, written {@code provider/model} or
	 * only {@code model}.
	 *
	 * <p>
	 * The configuration holds one {@link FailoverConfig.Target} for each reference, in the order of
	 * the list.
	 * </p>
	 */
	static class FallbackModels extends AbstractFieldModel {

		private final ConfigurationItem _config;

		private final PropertyDescriptor _property;

		private final Runnable _changed;

		/**
		 * Creates a {@link FallbackModels}.
		 *
		 * @param config
		 *        The item holding the fallback models.
		 * @param property
		 *        The list property of {@link FailoverConfig.Target}s.
		 * @param changed
		 *        Called after the fallback models in the configuration were replaced.
		 */
		FallbackModels(ConfigurationItem config, PropertyDescriptor property, Runnable changed) {
			super(references(config, property));
			_config = config;
			_property = property;
			_changed = changed;
		}

		@Override
		public void setValue(Object value) {
			List<String> references = new ArrayList<>();
			List<FailoverConfig.Target> targets = new ArrayList<>();
			if (value instanceof Collection<?> selection) {
				for (Object entry : selection) {
					ModelRef model = entry == null ? null : ModelRef.parse(entry.toString());
					if (model == null || references.contains(model.toString())) {
						continue;
					}
					FailoverConfig.Target target = TypedConfiguration.newConfigItem(FailoverConfig.Target.class);
					target.update(target.descriptor().getProperty(FailoverConfig.Target.MODEL), model);
					references.add(model.toString());
					targets.add(target);
				}
			}
			if (references.equals(getValue())) {
				return;
			}
			_config.update(_property, targets);
			super.setValue(references);
			_changed.run();
		}

		private static List<String> references(ConfigurationItem config, PropertyDescriptor property) {
			List<String> result = new ArrayList<>();
			for (Object entry : (List<?>) config.value(property)) {
				ModelRef model = ((FailoverConfig.Target) entry).getModel();
				if (model != null) {
					result.add(model.toString());
				}
			}
			return result;
		}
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
