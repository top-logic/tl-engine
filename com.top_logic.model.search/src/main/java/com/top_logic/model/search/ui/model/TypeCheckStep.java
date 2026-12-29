/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui.model;

import com.top_logic.model.search.ui.model.operator.TypeCheckBased;

/**
 * An {@link TypeCheckBased} {@link NavigationStep} expression.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface TypeCheckStep extends TypeCheckBased, NavigationStep {

	// Nothing needed but the combination of the two super classes.

}
