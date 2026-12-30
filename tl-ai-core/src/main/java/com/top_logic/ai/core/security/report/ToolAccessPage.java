/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.command.ActionValues;

/**
 * The functions of the page <code>tl-ai-core/admin/security/security.view.xml</code>: the policies
 * its views answer for, and the service holding them.
 *
 * <p>
 * The rows of the views on the page come from the {@link ToolAccessReportFunctions}.
 * </p>
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: every view referencing them demands the
 *           operation <code>Administration</code> itself, by its <code>access-control</code>.
 */
public class ToolAccessPage {

	/** Name of the input holding the {@link ToolAccessState}. */
	public static final String STATE = "state";

	/**
	 * The policies the tool catalog and the effective rights answer for.
	 *
	 * @param inputs
	 *        The inputs of the command, which are not used.
	 * @return The saved and the applied policy, as they are now.
	 */
	public static ToolAccessState state(ActionValues inputs) {
		return ToolAccessState.current();
	}

	/**
	 * Whether the service applying the policy is stopped, so that there is nothing to report on.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #STATE} is read.
	 * @return <code>false</code> also while there is no state yet.
	 */
	public static boolean stopped(InputValues inputs) {
		return inputs.get(STATE) instanceof ToolAccessState state && !state.isRunning();
	}

	/**
	 * Whether a policy is saved that is not yet in effect.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #STATE} is read.
	 * @return <code>true</code> until the service is restarted after a change of the policy.
	 */
	public static boolean pending(InputValues inputs) {
		return inputs.get(STATE) instanceof ToolAccessState state && state.isPending();
	}

	/**
	 * The application service holding the policy, to open its configuration in the administration
	 * of the services.
	 *
	 * @param inputs
	 *        The inputs of the command, which are not used.
	 * @return The service, whether it is running or not.
	 */
	public static BasicRuntimeModule<?> service(ActionValues inputs) {
		return AiToolAccessService.Module.INSTANCE;
	}

}
