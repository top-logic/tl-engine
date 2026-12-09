/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.TopLogicSecurityContext;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;

/**
 * A run reads without asking and asks the user to confirm every change, within the roles and the
 * access rights of the user.
 *
 * @implNote The {@link SecurityContextFactory} this product ships: every run is authorized against
 *           the roles and the model access rights of the account it acts as. What the entry points
 *           built by hand before the seam existed, so an installation that configures no factory
 *           behaves exactly as before. Approval follows the tool's
 *           {@link com.top_logic.ai.tool.api.ToolMode} alone - a read is allowed, everything that
 *           changes something is asked about.
 */
@InApp
@Label("Reads run, changes are confirmed")
public class DefaultSecurityContextFactory implements SecurityContextFactory {

	/** The shared instance; this factory has no state. */
	public static final DefaultSecurityContextFactory INSTANCE = new DefaultSecurityContextFactory();

	@Override
	public SecurityContext createSecurityContext(RunPrincipal run) {
		return defaultContext(run);
	}

	/**
	 * The context this product would build for the given run.
	 *
	 * <p>
	 * The starting point of an application's own factory: build this, then override the one answer
	 * that is to differ and delegate the rest to it. Implementing {@link SecurityContext} from
	 * scratch instead would drop the role check, the model access rights and the background ceiling,
	 * none of which the approval question is about.
	 * </p>
	 *
	 * @param run
	 *        Who the run acts as and how it was started. Never <code>null</code>.
	 * @return The context, never <code>null</code>.
	 */
	public static SecurityContext defaultContext(RunPrincipal run) {
		return TopLogicSecurityContext.forRun(run.account(), run.background(), run.credential());
	}

}
