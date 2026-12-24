/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import com.top_logic.base.operation.OperationMode;
import com.top_logic.base.operation.OperationModeService;
import com.top_logic.basic.core.workspace.Environment;
import com.top_logic.util.TLContext;

/**
 * Checks whether commands for developers are available in the {@link OperationMode} of this
 * application.
 */
public class DeveloperTools {

	/**
	 * Whether IDE tooling is available in the given {@link OperationMode}.
	 *
	 * <p>
	 * Available in {@link OperationMode#DEVELOPMENT} and {@link OperationMode#TEST}, hidden only in
	 * {@link OperationMode#PRODUCTION}. This is what keeps the export/extract commands reachable
	 * from scripted tests (which run in a {@link OperationMode#TEST test} container).
	 * </p>
	 */
	public static boolean isVisibleIn(OperationMode mode) {
		return mode != OperationMode.PRODUCTION;
	}

	/**
	 * Whether IDE tooling is available in the {@link #effectiveMode() effective mode} of this
	 * application.
	 *
	 * @see #isVisibleIn(OperationMode)
	 */
	public static boolean isIDEToolingAllowed() {
		return isVisibleIn(effectiveMode());
	}

	/**
	 * The effective {@link OperationMode} to gate on.
	 *
	 * <p>
	 * Consults the {@link OperationModeService single source of truth} for the operation mode. In
	 * a minimal setup where that service is not started, the low-level {@link Environment} marker is
	 * the only available signal and is used as a fallback (it answers the narrower question
	 * "packaged / non-development", which for a bare setup maps to production vs. development).
	 * </p>
	 */
	private static OperationMode effectiveMode() {
		if (OperationModeService.Module.INSTANCE.isActive()) {
			return OperationModeService.getInstance().getMode();
		}
		return Environment.isDeployed() ? OperationMode.PRODUCTION : OperationMode.DEVELOPMENT;
	}

	/**
	 * Whether the current user may execute a command that is reserved for administrators in
	 * a {@link OperationMode#PRODUCTION production} install.
	 *
	 * <p>
	 * Every user outside {@link OperationMode#PRODUCTION production} mode, only administrators in
	 * production mode.
	 * </p>
	 */
	public static boolean isDeveloperCommandAllowed() {
		return effectiveMode() != OperationMode.PRODUCTION || TLContext.isAdmin();
	}

}
