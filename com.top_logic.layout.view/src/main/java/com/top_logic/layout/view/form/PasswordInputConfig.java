/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Name;

/**
 * Configuration options shared by the providers of a password input.
 *
 * @see PasswordInputControlProvider
 * @see PasswordValueControlProvider
 */
@Abstract
public interface PasswordInputConfig extends ConfigurationItem {

	/** Configuration name for {@link #getBrowserOnly()}. */
	String BROWSER_ONLY = "browser-only";

	/**
	 * Whether only the user can enter the value, in the browser.
	 *
	 * <p>
	 * By default, the script recorder records what is entered in plain text, so that a script
	 * logging in or creating an account has the password when it is replayed. An agent operating
	 * the page can enter a password, too.
	 * </p>
	 *
	 * <p>
	 * Activate this option for a secret that must not be kept in a script, e.g. the key of an
	 * external service. The recorded script then contains no step for the input. When it is
	 * replayed, the field keeps the value it has, and the secret must be entered by hand. An
	 * agent cannot enter a value.
	 * </p>
	 */
	@Name(BROWSER_ONLY)
	boolean getBrowserOnly();

}
