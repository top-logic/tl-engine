/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.command.ActionValues;
import com.top_logic.util.Resources;

/**
 * The functions of the page <code>admin/system/secrets.view.xml</code>, which lists the
 * {@link SecretFunctions#references() secrets} of the service configurations, and of its dialog
 * <code>admin/system/set-secret.view.xml</code>, which sets one of them.
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: every view referencing them demands the
 *           operation <code>Administration</code> itself, by its <code>access-control</code>.
 */
public class SecretsPage {

	/** Number of random bytes a {@link #generate(ActionValues) generated} secret consists of. */
	private static final int GENERATED_BYTES = 32;

	/**
	 * Whether a secret was available when it was read.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        The {@link SecretReference} of the row.
	 * @return What the user reads for the {@link SecretReference#getStatus() status}.
	 */
	public static String status(InputValues inputs, Object row) {
		return Resources.getInstance().getString(ResKey.forEnum(((SecretReference) row).getStatus()));
	}

	/**
	 * A random value the user can set as secret, where the application itself defines the secret.
	 *
	 * <p>
	 * The value is stored nowhere: it becomes the secret only when the user saves the dialog.
	 * </p>
	 *
	 * @param values
	 *        The inputs of the command, which are not used.
	 * @return The value, a different one with each call.
	 *
	 * @see SecureRandomService#getRandomString(int)
	 */
	public static String generate(ActionValues values) {
		return SecureRandomService.getInstance().getRandomString(GENERATED_BYTES);
	}

}
