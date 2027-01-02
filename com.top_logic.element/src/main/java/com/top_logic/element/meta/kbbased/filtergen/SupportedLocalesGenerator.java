/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.filtergen;

import java.util.List;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.form.EditContext;

/**
 * {@link Generator} offering the languages that the application supports.
 * 
 * @see ResourcesModule#getSupportedLocales()
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@InApp
@Label("Supported languages")
public class SupportedLocalesGenerator extends ListGeneratorAdaptor {

	@Override
	public List<?> generateList(EditContext editContext) {
		return ResourcesModule.getInstance().getSupportedLocales();
	}

}

