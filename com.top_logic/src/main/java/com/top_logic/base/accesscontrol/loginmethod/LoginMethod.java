/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol.loginmethod;

import com.top_logic.base.accesscontrol.ExternalAuthenticationServlet;
import com.top_logic.base.accesscontrol.IdentityVerificationHandler;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.util.AbstractTopLogicServlet;

/**
 * An external login method that augments the built-in account login (e.g. "Login with Google").
 *
 * <p>
 * A login method is presented in a login UI as an additional action besides the built-in
 * username/password form. Activating it is a full browser redirect to {@link #getInitiationUrl(String, String)
 * an initiation URL}, which typically hands off to an external identity provider (OAuth/OIDC/SAML)
 * and, after authentication, returns the browser to the application.
 * </p>
 *
 * <p>
 * Login methods are contributed by modules through a {@link LoginMethodProvider} and consumed by any
 * login UI. The contract is intentionally UI-agnostic so that both the legacy login dialog and the
 * React-based view layer can render the same methods.
 * </p>
 *
 * @see LoginMethodProvider
 */
public interface LoginMethod {

	/**
	 * Stable identifier of this login method (e.g. the underlying client name {@code "pac4j-google"}).
	 *
	 * <p>
	 * Used to distinguish methods on the client and for diagnostics; not displayed to the user.
	 * </p>
	 */
	String getId();

	/**
	 * The user-visible label of the action (e.g. "Login with Google").
	 */
	ResKey getLabel();

	/**
	 * An optional icon for the action, or {@code null} for no icon.
	 */
	ThemeImage getIcon();

	/**
	 * Builds the absolute (context-relative) URL the browser must navigate to in order to start this
	 * login method.
	 *
	 * @param returnToUrl
	 *        The page the user should be returned to after a successful login, or <code>null</code>
	 *        for the start page: an encoded URL relative to the context, optionally with query
	 *        string and fragment (e.g. {@code /servlet/LayoutServlet?id=1}). Implementations encode
	 *        it into the initiation URL as {@link AbstractTopLogicServlet#PARAM_START_PAGE}, so the
	 *        external authentication round-trip lands back on it.
	 * @param windowName
	 *        The browser window the login applies to, or <code>null</code> for a login of the whole
	 *        session. Implementations encode it into the initiation URL as
	 *        {@link ExternalAuthenticationServlet#WINDOW_PARAM}, so that it reaches the
	 *        authentication servlet when the external authentication returns.
	 * @return The URL to redirect the browser to.
	 */
	String getInitiationUrl(String returnToUrl, String windowName);

	/**
	 * Builds the URL a browser is sent to so that the identity provider authenticates the user of
	 * the running session afresh and returns to the application carrying the given token.
	 *
	 * <p>
	 * Where a login method establishes a session, this is how it proves, later on, that the person
	 * at the keyboard still is the account holder: the browser walks through the provider's
	 * authentication once more and comes back to the application's authentication servlet, which
	 * recognises the token and completes the identity verification the token stands for. The
	 * request that returns stays in the same session - it confirms an identity, it does not
	 * establish one.
	 * </p>
	 *
	 * @param token
	 *        The token of the awaited verification, to be carried back in the request parameter
	 *        {@link ExternalAuthenticationServlet#VERIFICATION_PARAM}.
	 * @return The URL to open, or <code>null</code> when this method cannot authenticate the user
	 *         of an established session again. A login method that only knows how to start a fresh
	 *         login answers <code>null</code>.
	 */
	default String getReauthenticationUrl(String token) {
		return null;
	}

	/**
	 * Builds the URL a browser is sent to so that the identity provider of this method
	 * authenticates whoever is at the keyboard and returns to the application carrying the given
	 * token.
	 *
	 * <p>
	 * Unlike {@link #getReauthenticationUrl(String)}, this does not require that this method
	 * established the running session: the user of a session proves that they also hold an identity
	 * at this provider, e.g. to connect it with their account. The provider is asked for a fresh
	 * authentication, and the request that returns stays in the same session; what the confirmed
	 * identity means is decided by the {@link IdentityVerificationHandler} the token was registered
	 * with.
	 * </p>
	 *
	 * @param token
	 *        The token of the awaited verification, to be carried back in the request parameter
	 *        {@link ExternalAuthenticationServlet#VERIFICATION_PARAM}.
	 * @return The URL to open, or <code>null</code> when this method cannot authenticate a user
	 *         within an established session.
	 *
	 * @see #canIdentify()
	 */
	default String getIdentificationUrl(String token) {
		return null;
	}

	/**
	 * Whether {@link #getIdentificationUrl(String)} answers a URL.
	 *
	 * <p>
	 * Asked without side effects, e.g. to decide whether a view offers to connect this method with
	 * the account of the session.
	 * </p>
	 */
	default boolean canIdentify() {
		return false;
	}

	/**
	 * Whether the given account has an identity at this method's identity provider that is
	 * connected with it.
	 *
	 * <p>
	 * An account with such an identity can confirm that the person at the keyboard is its holder by
	 * signing in at this method within a running session, see {@link #getIdentificationUrl(String)},
	 * even if the session was established otherwise. Asked without side effects.
	 * </p>
	 *
	 * @param account
	 *        The account to test.
	 * @return Whether a sign-in at this method can confirm the given account. A method that keeps
	 *         no connection between accounts and identities answers <code>false</code>.
	 */
	default boolean isLinked(Person account) {
		return false;
	}

	/**
	 * Whether this method can be used now.
	 *
	 * <p>
	 * Asked each time the login methods are listed, so that a method whose prerequisites are
	 * missing - e.g. the client secret of an identity provider - is not offered until they are
	 * provided, without restarting the application.
	 * </p>
	 *
	 * @see LoginMethods#available(java.util.List)
	 */
	default boolean isAvailable() {
		return true;
	}

}
