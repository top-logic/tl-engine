/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.base.discovery;

import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.basic.AliasManager;

/**
 * Sets the public address of the application, the alias {@link AliasManager#HOST}, in a test.
 *
 * <p>
 * The alias is defined from the variable {@link #HOST_VARIABLE}, which is read from a system
 * property of that name as well. Outside of a request, {@link DiscoveryContext#current()} builds the
 * address of the application from it.
 * </p>
 */
public final class ApplicationHost {

	/**
	 * The variable the alias {@link AliasManager#HOST} is read from (environment variable or system
	 * property).
	 */
	public static final String HOST_VARIABLE = "tl_host";

	private ApplicationHost() {
		// Static utility.
	}

	/**
	 * Sets the public address of the application and reloads the aliases.
	 *
	 * @param host
	 *        The address, e.g. <code>https://app.example.com</code>; <code>null</code> for none.
	 * @return The address set before, <code>null</code> for none, to restore it with this method.
	 */
	public static String set(String host) {
		String previous = System.getProperty(HOST_VARIABLE);
		if (host == null) {
			System.clearProperty(HOST_VARIABLE);
		} else {
			System.setProperty(HOST_VARIABLE, host);
		}
		AliasManager.getInstance().reload();
		return previous;
	}

}
