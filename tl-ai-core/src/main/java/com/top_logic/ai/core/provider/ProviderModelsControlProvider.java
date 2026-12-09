/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.configedit.ConfigAnnotationControlProvider;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.form.values.edit.Labels;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.MessageButtons;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.ReactFormBuilder;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.layout.ReactInsetControl;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.util.Resources;

/**
 * Creates the control of the React UI for a property annotated with {@link ProviderModels}: a text
 * field for the model IDs with a command that loads the models from the server of the provider.
 *
 * <p>
 * The command asks the provider with the values the form currently holds and opens a dialog, in
 * which the user chooses from the models of the field and the models the server delivers. The
 * chosen models replace the value of the field. If the server delivers no models, the user is told
 * so and no dialog opens. The text field stays editable in every case, so that a model can always
 * be entered by hand.
 * </p>
 */
public class ProviderModelsControlProvider implements ConfigAnnotationControlProvider<ProviderModels> {

	private static final DisplayDimension DIALOG_WIDTH = DisplayDimension.px(560);

	@Override
	public boolean accepts(ConfigFieldModel model, ProviderModels annotation) {
		return ConfigControlService.holdsText(model);
	}

	@Override
	public ReactControl createControl(ReactContext context, ConfigFieldModel model, ProviderModels annotation) {
		ReactTextInputControl input = ConfigControlService.createTextInput(context, model);
		ReactButtonControl load = new ReactButtonControl(context,
			Resources.getInstance().getString(I18NConstants.LOAD_MODELS), ctx -> chooseModels(ctx, model));
		input.setEditModeAdornment(load);
		return ReactFormBuilder.inputWithAdornment(context, input, load);
	}

	private static void chooseModels(ReactContext context, ConfigFieldModel model) {
		DialogManager dialogManager = context.getDialogManager();
		if (!model.isEditable() || dialogManager == null) {
			return;
		}
		List<String> current = models(model);
		List<String> options = ModelsEditor.chooserOptions(model.getConfig(), current);
		if (options.isEmpty()) {
			return;
		}

		SimpleSelectFieldModel selection = new SimpleSelectFieldModel(current, options, true);
		LabelProvider labels = MetaLabelProvider.INSTANCE;
		ReactFormBuilder form = new ReactFormBuilder(context);
		form.addField(Labels.propertyLabel(model.getProperty(), false), new ReactDropdownSelectControl(context,
			selection, labels, LabelComparator.newCachingInstance(labels), false));

		ReactWindowControl window = new ReactWindowControl(context,
			Resources.getInstance().getString(I18NConstants.LOAD_MODELS), DIALOG_WIDTH,
			() -> dialogManager.closeTopDialog(DialogResult.cancelled()));
		window.setChild(new ReactInsetControl(context, form.build()));
		window.setActions(List.of(
			MessageButtons.cancel(context, ctx -> dialogManager.closeTopDialog(DialogResult.cancelled())),
			MessageButtons.ok(context, ctx -> {
				setModels(model, (List<?>) selection.getValue());
				dialogManager.closeTopDialog(DialogResult.ok(null));
			})));
		dialogManager.openDialog(false, window, result -> {
			// The OK button has stored the chosen models.
		});
	}

	/**
	 * The models the property of the given field model holds.
	 */
	static List<String> models(ConfigFieldModel model) {
		List<String> result = new ArrayList<>();
		for (Object entry : (List<?>) model.getConfig().value(model.getProperty())) {
			result.add((String) entry);
		}
		return result;
	}

	/**
	 * Replaces the models of the property of the given field model.
	 *
	 * <p>
	 * The value is stored in the configuration, from which the field model takes the text it
	 * displays.
	 * </p>
	 *
	 * @param chosen
	 *        The chosen models, <code>null</code> like empty for no model.
	 */
	static void setModels(ConfigFieldModel model, List<?> chosen) {
		model.getConfig().update(model.getProperty(), chosen == null ? new ArrayList<>() : new ArrayList<>(chosen));
	}

}
