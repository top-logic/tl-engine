/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.Map;

import com.top_logic.base.operation.OperationMode;
import com.top_logic.tool.execution.service.ApprovalContext;

/**
 * {@link ExecutabilityCheck} for a command that must only be shown when running the app outside of a
 * real production install, i.e. on a developer workstation or in an automated test.
 *
 * <p>
 * The command is IDE tooling (e.g. exporting a layout or extracting a model back into the source
 * tree). It is useful in {@link OperationMode#DEVELOPMENT development} and must remain available in
 * {@link OperationMode#TEST test} so that scripted tests can exercise it; it is hidden only in a
 * live {@link OperationMode#PRODUCTION production} install.
 * </p>
 *
 * @see DeveloperTools#isIDEToolingAllowed()
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class IDEOnly implements ExecutabilityCheck {

	@Override
	public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> someValues) {
		return DeveloperTools.isIDEToolingAllowed() ? ExecutableState.EXECUTABLE : ExecutableState.NOT_EXEC_HIDDEN;
	}

}
