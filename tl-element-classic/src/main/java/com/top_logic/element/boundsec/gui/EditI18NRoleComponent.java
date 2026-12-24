/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.gui;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.i18n.I18NStringControlProvider;
import com.top_logic.element.i18n.I18NStringField;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.control.TextInputControl;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.tool.boundsec.gui.EditRoleComponent;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * Component to edit, create and delete roles. The description of a role is edited as one multi-line
 * text per language of the application.
 *
 * @implNote The description field is an {@link I18NStringField} holding the
 *           {@link BoundedRole#getDescriptionKey() description of the role}.
 */
@Label("Role editor")
public class EditI18NRoleComponent extends EditRoleComponent {

	/** The number of rows of the text of the description in one language. */
	private static final int DESCRIPTION_ROWS = 4;

	/**
	 * Creates a {@link EditI18NRoleComponent} from configuration.
	 */
	@CalledByReflection
	public EditI18NRoleComponent(InstantiationContext context, Config config) throws ConfigurationException {
		super(context, config);
	}

	@Override
	protected FormField createDescriptionField(String name, ResKey description) {
		I18NStringField field = I18NStringField.newI18NStringField(name, !FormFactory.MANDATORY,
			!FormFactory.IMMUTABLE, true, FormFactory.NO_CONSTRAINT);
		field.initializeField(description);
		field.setControlProvider(
			new I18NStringControlProvider(true, DESCRIPTION_ROWS, TextInputControl.NO_COLUMNS));
		return field;
	}

}
