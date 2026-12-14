/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.security.layout;

import java.io.File;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.basic.Logger;
import com.top_logic.basic.module.ManagedClass.ServiceConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.util.autoconf.InAppServiceConfigStore;
import com.top_logic.util.error.TopLogicException;

/**
 * Writes a tool access policy where the next application start reads it, and restarts the service.
 *
 * <p>
 * The policy is stored the way the service editor of the engine stores a service configuration, see
 * {@link TLServiceUtils#storeServiceConfiguration(com.top_logic.basic.module.BasicRuntimeModule, ServiceConfiguration)}:
 * into the same file, as overlay holding the changes compared to the policy of the configuration
 * files. Both surfaces therefore write one policy, and an administrator can keep using either. A
 * grant removed here is stored as removed, so it does not reappear from the configuration files.
 * </p>
 */
public class PolicyStore {

	private PolicyStore() {
		// Static utility.
	}

	/**
	 * Writes the given policy as this application's tool access configuration.
	 *
	 * <p>
	 * Does not change what the running service applies - see {@link #restartService()}. What it does
	 * change is what the next start reads, which is why a policy the service would refuse to start with
	 * is not stored, see {@link AiToolAccessService#refusals(ToolAccessPolicy)}.
	 * </p>
	 *
	 * @param policy
	 *        The service configuration to store. Never <code>null</code>.
	 * @throws TopLogicException
	 *         If the policy is refused, the file cannot be written or the reloaded configuration
	 *         cannot be read. The previous file is then still in place.
	 */
	public static void save(ServiceConfiguration<?> policy) {
		try {
			TLServiceUtils.storeServiceConfiguration(AiToolAccessService.Module.INSTANCE, policy);
		} catch (RuntimeException ex) {
			throw new TopLogicException(I18NConstants.POLICY_SAVE_FAILED, ex);
		}
		Logger.info("Agent tool access policy written to " + configurationFile().getAbsolutePath() + ".",
			PolicyStore.class);
	}

	/**
	 * Stops the tool access service and starts it again, so that the saved policy takes effect.
	 *
	 * <p>
	 * The labelled action behind the two unlabelled icons of the module list. Every service that
	 * depends on this one is restarted with it, which is what the engine's own restart does.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the service does not come up. The message is what the administrator has to act on -
	 *         and it arrives here rather than only in the log, which is the point of doing the restart
	 *         from a labelled button.
	 */
	public static void restartService() {
		try {
			ModuleUtil.INSTANCE.restart(AiToolAccessService.Module.INSTANCE, null);
		} catch (RestartException | RuntimeException ex) {
			throw new TopLogicException(I18NConstants.POLICY_RESTART_FAILED, ex);
		}
		if (!AiToolAccessService.Module.INSTANCE.isActive()) {
			// Belt and braces: a start that reported nothing and did not produce a running service must
			// not be reported as success, because every other view would then answer from a service that
			// is not there.
			throw new TopLogicException(I18NConstants.POLICY_RESTART_FAILED);
		}
	}

	/**
	 * The file this writes, which is the one the engine's service editor writes for the same service.
	 */
	public static File configurationFile() {
		return InAppServiceConfigStore.fileFor(AiToolAccessService.Module.INSTANCE);
	}

}
