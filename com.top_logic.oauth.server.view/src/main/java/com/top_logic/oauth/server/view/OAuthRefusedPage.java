/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.oauth.server.view;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.oauth.server.AuthorizationRefusal;
import com.top_logic.oauth.server.OAuthAuthorizationServer;

/**
 * The functions of the page <code>oauth-refused.view.xml</code>, which tells a person why the
 * authorization request of an OAuth client is refused.
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: the page is shown without a login,
 *           and anybody can call it with any parameters. Both inputs are therefore untrusted texts.
 *
 * @see AuthorizationRefusal
 */
public class OAuthRefusedPage {

	/**
	 * Name of the input holding the {@link AuthorizationRefusal#name() reason} of the refusal, as
	 * the query parameter of the page.
	 */
	public static final String REASON = OAuthAuthorizationServer.REASON_PARAMETER;

	/**
	 * Name of the input holding the value the message of the refusal names, as the query parameter
	 * of the page.
	 */
	public static final String DETAIL = OAuthAuthorizationServer.DETAIL_PARAMETER;

	/**
	 * The message telling the person why the request is refused.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #REASON} and {@link #DETAIL} are read.
	 * @return The message, a general one if the reason is unknown.
	 *
	 * @see AuthorizationRefusal#messageFor(String, String)
	 */
	public static ResKey message(InputValues inputs) {
		return AuthorizationRefusal.messageFor(text(inputs, REASON), text(inputs, DETAIL));
	}

	/**
	 * The hint telling the person what to do about the refusal.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #REASON} and {@link #DETAIL} are read.
	 * @return The hint, that to start the sign-in again if the reason is unknown.
	 *
	 * @see AuthorizationRefusal#hintFor(String, String)
	 */
	public static ResKey hint(InputValues inputs) {
		return AuthorizationRefusal.hintFor(text(inputs, REASON), text(inputs, DETAIL));
	}

	private static String text(InputValues inputs, String name) {
		return inputs.get(name) instanceof String text ? text : null;
	}

}
