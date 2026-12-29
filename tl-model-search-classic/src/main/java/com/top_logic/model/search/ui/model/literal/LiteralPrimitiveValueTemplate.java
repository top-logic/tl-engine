/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui.model.literal;

import static com.top_logic.layout.form.template.model.Templates.*;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.html.template.HTMLTemplateFragment;
import com.top_logic.layout.form.values.edit.TemplateProvider;

/**
 * {@link TemplateProvider} for the display of a {@link LiteralPrimitiveValue}.
 */
public class LiteralPrimitiveValueTemplate extends TemplateProvider {

	@Override
	public HTMLTemplateFragment get(ConfigurationItem model) {
		return embedd(member(LiteralPrimitiveValue.COMPARE_VALUE));
	}

}
