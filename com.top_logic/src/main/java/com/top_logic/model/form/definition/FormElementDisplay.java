/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.form.definition;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.script.NoScriptImplementation;

/**
 * Algorithm displaying a {@link FormElement} in a certain UI.
 * 
 * <p>
 * A {@link FormElement} describes a form independently of the UI displaying it. A UI that renders a
 * {@link FormElement} through its implementation class registers that class as default value of
 * {@link FormElement#getImplementationClass()} in the {@link ApplicationConfig.Config#getDefaults()
 * defaults} of its application configuration.
 * </p>
 */
@Label("Form part")
@NoScriptImplementation
public interface FormElementDisplay {
	// Marker interface only.
}
