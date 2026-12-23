/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.mig.html.layout.CommandGroupExtractor;

/**
 * Base configuration of an operation that is not a {@link CommandHandler}, but requires the
 * permission for a {@link BoundCommandGroup} in the component in whose configuration it is used.
 *
 * <p>
 * The {@link #getGroup() command group} of each such configuration within the configuration of a
 * component is offered in the role configuration of the component's view, see
 * {@link CommandGroupExtractor}.
 * </p>
 *
 * @see CommandSecurity
 */
@Abstract
public interface OperationSecurityConfig extends ConfigurationItem {

	/**
	 * Name of {@link #getGroup()}.
	 */
	String GROUP = "group";

	/**
	 * The {@link BoundCommandGroup command group} whose permission is required for performing the
	 * operation.
	 */
	@Name(GROUP)
	@Mandatory
	@NonNullable
	CommandGroupReference getGroup();

}
