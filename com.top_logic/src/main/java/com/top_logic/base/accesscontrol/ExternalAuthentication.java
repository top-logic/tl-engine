/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;

/**
 * Configuration for the external authentication.
 * 
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public interface ExternalAuthentication extends ConfigurationItem {
	/** Configuration name of {@link #getIsEnabled()}. */
	String XML_KEY_EXTAUTH_ACTIVATE = "isEnabled";

	/** Configuration name of {@link #getReuseSession()}. */
	String XML_KEY_REUSE_SESSION = "reuseSession";

	/** Configuration name of {@link #getLoginForLinks()}. */
	String LOGIN_FOR_LINKS = "login-for-links";

	/** Whether authentication by an external system is enabled. */
	@Name(XML_KEY_EXTAUTH_ACTIVATE)
	boolean getIsEnabled();

	/**
	 * Whether an existing session is reused, if the externally authenticated user is already logged
	 * in.
	 */
	@Name(XML_KEY_REUSE_SESSION)
	boolean getReuseSession();

	/**
	 * Whether a link to an object or a view leads directly to the external login, if the user is not
	 * logged in.
	 * 
	 * <p>
	 * The user is sent to the configured login page of the application and arrives at the target of
	 * the link after the login. If the login fails or is cancelled, the login dialog is displayed.
	 * </p>
	 * 
	 * <p>
	 * If not set, a link opens the login dialog, which offers the external login. A user who closes
	 * the dialog sees the target of the link without a login, if it is accessible for everyone. An
	 * application with such contents must not set this option.
	 * </p>
	 * 
	 * <p>
	 * The address of the application without a target always opens the login dialog, so that a login
	 * with name and password is possible. The option has no effect, if the external authentication is
	 * not enabled, or the login page of the application is the classic user interface itself.
	 * </p>
	 * 
	 * @see ApplicationPages.Config#getLoginPage()
	 */
	@Name(LOGIN_FOR_LINKS)
	@Label("External login for links")
	boolean getLoginForLinks();
}
