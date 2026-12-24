/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution.service;

import com.top_logic.mig.html.layout.ComponentName;

/**
 * Part of the user interface in whose context an operation is checked by the
 * {@link CommandApprovalService}.
 */
public interface ApprovalContext {

	/**
	 * The unique name of this part of the user interface.
	 */
	ComponentName getName();

}
