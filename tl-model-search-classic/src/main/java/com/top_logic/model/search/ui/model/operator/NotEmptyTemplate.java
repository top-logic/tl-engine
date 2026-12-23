/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui.model.operator;

import static com.top_logic.layout.form.template.model.Templates.*;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.template.HTMLTemplateFragment;
import com.top_logic.layout.form.values.edit.TemplateProvider;

/**
 * {@link TemplateProvider} for the display of a {@link NotEmpty} operator.
 */
public class NotEmptyTemplate extends TemplateProvider {

	@Override
	public HTMLTemplateFragment get(ConfigurationItem model) {
		return span(resource(ResKey.forClass(NotEmpty.Impl.class)));
	}

}
