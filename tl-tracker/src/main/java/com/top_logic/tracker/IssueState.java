/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import com.top_logic.basic.config.ExternallyNamed;

/**
 * Whether an {@link Issue} is open or closed.
 */
public enum IssueState implements ExternallyNamed {

	/**
	 * The issue is open: still to be done.
	 */
	OPEN("open"),

	/**
	 * The issue is closed: done or dropped.
	 */
	CLOSED("closed");

	private final String _externalName;

	IssueState(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

}
