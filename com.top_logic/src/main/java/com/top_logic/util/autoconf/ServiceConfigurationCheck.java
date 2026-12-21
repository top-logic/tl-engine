/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.autoconf;

import java.util.List;

import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass.ServiceConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.admin.component.TLServiceUtils;

/**
 * A {@link BasicRuntimeModule} that can tell in advance whether its service would refuse to start
 * with a configuration.
 *
 * <p>
 * Implemented by the module class of a service that checks its configuration against the running
 * application when it starts, e.g. whether the roles or types the configuration names exist. Such a
 * configuration is refused when it is stored in the application, see
 * {@link TLServiceUtils#storeServiceConfiguration(BasicRuntimeModule, ServiceConfiguration)}, and
 * not only when the service is started the next time. The service performs the same checks in its
 * start, since a configuration file can be changed without the application.
 * </p>
 *
 * <p>
 * A check that needs nothing but the configuration itself is a {@link Constraint} of the
 * configuration property. Constraints are also checked when the application configuration is loaded,
 * where no other service is available.
 * </p>
 */
public interface ServiceConfigurationCheck {

	/**
	 * The reasons for which the service would refuse to start with the given configuration.
	 *
	 * <p>
	 * Called on the module, whether its service is running or not. A check that needs another service
	 * that is not running is skipped: not being able to check a setting is no reason to refuse it.
	 * </p>
	 *
	 * @param config
	 *        The configuration to check, whose constraints are fulfilled. It must not be modified.
	 * @return A complete sentence for each problem, shown to the user storing the configuration.
	 *         Empty, if the service accepts the configuration.
	 */
	List<ResKey> getConfigurationProblems(ServiceConfiguration<?> config);

}
