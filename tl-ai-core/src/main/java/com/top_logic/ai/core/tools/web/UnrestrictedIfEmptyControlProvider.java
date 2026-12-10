/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import com.top_logic.ai.core.tools.I18NConstants;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.configedit.ConfigAnnotationControlProvider;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigSelectFieldModel;
import com.top_logic.layout.form.values.edit.IdentityOptionMapping;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.util.Resources;

/**
 * Creates the control of the React UI for a property annotated with {@link UnrestrictedIfEmpty}:
 * the choice among the options of the property, whose empty field displays that every website is
 * allowed.
 *
 * <p>
 * The options and their tracking are those of the property (its
 * {@link com.top_logic.layout.form.values.edit.annotation.Options} annotation). The rule sets are
 * offered in the order of the form.
 * </p>
 */
public class UnrestrictedIfEmptyControlProvider implements ConfigAnnotationControlProvider<UnrestrictedIfEmpty> {

	private static final LabelProvider LABELS = object -> object == null ? "" : object.toString();

	@Override
	public boolean accepts(ConfigFieldModel model, UnrestrictedIfEmpty annotation) {
		return model instanceof ConfigSelectFieldModel select && !select.isMultiple()
			&& select.getOptionMapping() == IdentityOptionMapping.INSTANCE;
	}

	@Override
	public ReactControl createControl(ReactContext context, ConfigFieldModel model, UnrestrictedIfEmpty annotation) {
		ReactDropdownSelectControl choice =
			new ReactDropdownSelectControl(context, (ConfigSelectFieldModel) model, LABELS, null, false);
		choice.setPlaceholder(Resources.getInstance().getString(I18NConstants.ALL_WEBSITES_ALLOWED));
		return choice;
	}

}
