/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.accesstoken;

import java.util.List;

import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionConfig;
import com.top_logic.layout.view.channel.InputValues;

/**
 * The function of the dialog <code>new-access-token.view.xml</code>: the permissions that are
 * chosen in advance.
 *
 * <p>
 * The token itself is created by the {@link AccessTokenFunctions}.
 * </p>
 *
 * @implNote The dialog references the public method (<code>class#method</code>). It answers for
 *           the logged-in account only.
 */
public class NewAccessTokenPage {

	/**
	 * The permissions offered to the logged-in account that are chosen in advance.
	 *
	 * @param inputs
	 *        The inputs of the dialog, which are not used.
	 * @return The {@link PermissionConfig#isPreselected() preselected} permissions.
	 */
	public static List<PermissionConfig> preselectedPermissions(InputValues inputs) {
		return AccessTokenFunctions.offered().stream().filter(PermissionConfig::isPreselected).toList();
	}

}
