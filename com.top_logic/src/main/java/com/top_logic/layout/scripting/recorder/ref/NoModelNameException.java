/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.scripting.recorder.ref;

import com.top_logic.layout.scripting.runtime.action.ApplicationAssertion;

/**
 * Reports that {@link ModelResolver#buildModelName(Object, Object)} found no {@link ModelName} for an
 * object.
 * 
 * <p>
 * A {@link ModelNamingScheme} that requires the name of another object may let this exception pass:
 * The {@link ModelResolver} then treats the scheme as not applicable.
 * </p>
 */
public class NoModelNameException extends ApplicationAssertion {

	/**
	 * Creates a {@link NoModelNameException}.
	 * 
	 * @param model
	 *        The object that has no name.
	 */
	public NoModelNameException(Object model) {
		super("No model naming scheme available for '" + model + "'.");
	}

}
