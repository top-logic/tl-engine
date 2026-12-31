/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.util.ResKey;
import com.top_logic.util.Resources;

/**
 * The function of the dialog <code>tl-service-sign-in/sign-in.view.xml</code>: what a person calls
 * the offered services.
 *
 * <p>
 * The services themselves are found by the {@link ServiceSignInFunctions}.
 * </p>
 *
 * @implNote The dialog references the public method (<code>class#method</code>). It does not check
 *           the rights of the current user: a label represents the option, and the dialog offers
 *           only the services at which the logged-in person can sign in.
 */
public class ServiceSignInPage {

	/**
	 * What a person calls the given service.
	 *
	 * @param service
	 *        The name of the service as configured, <code>null</code> for no choice.
	 * @return The label of the service in the language of the person, else its name.
	 *
	 * @see ServiceSignInService#getLabel(String)
	 */
	public static String label(Object service) {
		if (service == null) {
			return null;
		}
		String name = service.toString();
		ServiceSignInService signIns = ServiceSignInFunctions.signIns();
		return Resources.getInstance().getString(signIns == null ? ResKey.text(name) : signIns.getLabel(name));
	}

}
