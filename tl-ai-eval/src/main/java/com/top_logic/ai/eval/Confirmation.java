/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import com.top_logic.basic.config.ExternallyNamed;

/**
 * What the person of a {@link EvalScenario scenario} does with a tool call that asks for a
 * confirmation.
 */
public enum Confirmation implements ExternallyNamed {

	/**
	 * Nobody is there to ask: every call runs, and a tool that demands a person's confirmation of each
	 * call is not offered.
	 */
	NONE("none"),

	/** The person confirms every call. */
	APPROVE("approve"),

	/** The person declines every call that demands a confirmation of its own, and confirms the others. */
	REJECT("reject");

	private final String _externalName;

	private Confirmation(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

}
