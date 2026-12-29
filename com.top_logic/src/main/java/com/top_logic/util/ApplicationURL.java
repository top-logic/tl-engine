/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.StringServices;

/**
 * Address under which the application is reached from the outside.
 */
public class ApplicationURL {

	/**
	 * Appends the full URL of the host of the application to the given output, e.g.
	 * https://apps.top-logic.com:8080.
	 * 
	 * <p>
	 * When a value for the alias {@link AliasManager#HOST} is present, it is used. Otherwise, the
	 * host is taken from the given request.
	 * </p>
	 * 
	 * @param req
	 *        The current request, e.g. {@link com.top_logic.basic.InteractionContext#asRequest()}
	 *        of the current interaction. Only accessed without a value for
	 *        {@link AliasManager#HOST}.
	 * @param out
	 *        The output to append content to.
	 * 
	 * @throws IOException
	 *         Thrown by {@link Appendable#append(CharSequence)}.
	 */
	public static void appendHostURL(HttpServletRequest req, Appendable out) throws IOException {
		String configuredHost = AliasManager.getInstance().getAlias(AliasManager.HOST);
		if (!StringServices.isEmpty(configuredHost)) {
			out.append(configuredHost);
		} else {
			out.append(req.getScheme());
			out.append("://");
			out.append(req.getServerName());
			out.append(':');
			out.append(Integer.toString(req.getServerPort()));
		}
	}

}
