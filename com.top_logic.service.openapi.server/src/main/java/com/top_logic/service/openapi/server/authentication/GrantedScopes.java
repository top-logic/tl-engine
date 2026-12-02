/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication;

import java.util.Collection;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The scopes the credential of a request grants, reported by the {@link Authenticator} that
 * accepted it.
 *
 * <p>
 * An {@link Authenticator} answers the account only, and several are combined with
 * {@link Authenticator#or(Authenticator)}. A credential that names what its client may do - the
 * permissions of an access token, the scope of an OAuth grant - reports these names here, in a
 * request attribute, and the endpoint reads them after the authentication. A credential that names
 * nothing - an API key, HTTP basic - reports nothing, and {@link #reported(HttpServletRequest)} is
 * <code>null</code>.
 * </p>
 */
public final class GrantedScopes {

	/**
	 * Name of the request attribute holding the reported scopes.
	 */
	public static final String ATTRIBUTE = GrantedScopes.class.getName();

	private GrantedScopes() {
		// Static utility.
	}

	/**
	 * Removes what an earlier authentication of the request reported.
	 *
	 * <p>
	 * Called by the endpoint before it authenticates, so that only the accepting authenticator's
	 * report is read.
	 * </p>
	 */
	public static void clear(HttpServletRequest req) {
		req.removeAttribute(ATTRIBUTE);
	}

	/**
	 * Reports the scopes the credential of the request grants.
	 *
	 * @param req
	 *        The request being authenticated.
	 * @param scopes
	 *        The names of the scopes, may be empty: such a credential grants nothing that needs a
	 *        scope.
	 */
	public static void report(HttpServletRequest req, Collection<String> scopes) {
		req.setAttribute(ATTRIBUTE, Set.copyOf(scopes));
	}

	/**
	 * The scopes the credential of the request grants.
	 *
	 * @return The names reported by the authenticator that accepted the credential, or
	 *         <code>null</code> if it reported nothing.
	 */
	@SuppressWarnings("unchecked")
	public static Set<String> reported(HttpServletRequest req) {
		Object reported = req.getAttribute(ATTRIBUTE);
		return reported instanceof Set<?> scopes ? (Set<String>) scopes : null;
	}
}
