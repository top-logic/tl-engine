/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.util.Resources;

/**
 * The functions of the page <code>admin/system/secrets.view.xml</code>, which lists the
 * {@link SecretFunctions#references() secrets} of the service configurations.
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: every view referencing them demands the
 *           operation <code>Administration</code> itself, by its <code>access-control</code>.
 */
public class SecretsPage {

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

}
