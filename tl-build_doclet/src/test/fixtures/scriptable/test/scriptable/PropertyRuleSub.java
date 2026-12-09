/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

import com.top_logic.basic.config.annotation.Label;

/**
 * Configuration inheriting the methods of {@link PropertyRule}.
 */
public interface PropertyRuleSub extends PropertyRule {

	/**
	 * The value of a property of the sub-interface.
	 */
	String getSubValue();

	/**
	 * The value of a property, renamed for the sub-interface.
	 */
	@Override
	@Label("Renamed value")
	String getPlainValue();

}
