/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import com.top_logic.basic.config.annotation.Label;

/**
 * Section of an {@link EnvironmentEntry}: the kind of setting the application was started with.
 *
 * <p>
 * The sections are declared in the order a view lists them.
 * </p>
 *
 * @see EnvironmentFunctions#entries()
 */
public enum EnvironmentSection {

	/**
	 * The configuration variables (aliases such as <code>%STORAGE_PATH%</code>) of the application.
	 */
	@Label("Configuration variables")
	CONFIG_VARIABLE,

	/**
	 * The environment variables of the process.
	 */
	@Label("Environment variables")
	ENVIRONMENT_VARIABLE,

	/**
	 * The JNDI values <code>tl/&lt;name&gt;</code> of the application context.
	 */
	@Label("JNDI")
	JNDI,

	/**
	 * The Java system properties.
	 */
	@Label("System properties")
	SYSTEM_PROPERTY,

	/**
	 * The arguments the Java virtual machine was started with.
	 */
	@Label("VM arguments")
	VM_ARGUMENT;

}
