/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.accesstoken;

import java.time.Instant;
import java.util.function.Function;

import jakarta.servlet.http.HttpServletRequest;

import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.GrantedScopes;
import com.top_logic.service.openapi.server.authentication.RepeatedCheck;

/**
 * Checks a presented personal access token, whichever way the client sent it.
 *
 * <p>
 * A value that does not have the token {@link AccessTokens#hasFormat(String) format} is refused
 * without a database lookup. Only a token with at least one permission starting with the
 * {@link AccessTokenSchemeConfig#getScopePrefix() scope prefix} of the endpoint, directly or
 * {@link AccessTokenPermissions#withImplied(java.util.Collection) implied}, is accepted; a token
 * created for other endpoints only is refused exactly like an unknown one, so a client learns
 * nothing about tokens it may not use. An accepted token is stamped as used, and its permissions
 * are reported as the scopes of the client, see {@link GrantedScopes}. Neither a refusal nor a log
 * line contains the presented token.
 * </p>
 *
 * <p>
 * The lookup runs in a system interaction of its own, so that it sees every token and the last-used
 * stamp can be committed, also where the request thread carries no interaction.
 * </p>
 */
public final class AccessTokenCheck {

	private final String _scopePrefix;

	/**
	 * Creates a {@link AccessTokenCheck}.
	 *
	 * @param scopePrefix
	 *        See {@link AccessTokenSchemeConfig#getScopePrefix()}.
	 */
	public AccessTokenCheck(String scopePrefix) {
		_scopePrefix = scopePrefix;
	}

	/**
	 * The owner of the presented token, if it is accepted.
	 *
	 * @param req
	 *        The request, to report the scopes of the token to.
	 * @param presented
	 *        What the client sent as token.
	 * @param login
	 *        The login name the client sent along, which must be the one of the owner of the token,
	 *        ignoring case; <code>null</code> if the client sends no login name.
	 * @param refusal
	 *        Creates the refusal for a message: {@link I18NConstants#ERROR_NOT_AN_ACCESS_TOKEN},
	 *        {@link I18NConstants#ERROR_ACCESS_TOKEN_UNKNOWN} (also for a token without matching
	 *        permission and for a login name that is not the one of the owner), or
	 *        {@link I18NConstants#ERROR_ACCESS_TOKEN_EXPIRED}.
	 * @return The owner of the token.
	 */
	public Person admit(HttpServletRequest req, String presented, String login,
			Function<ResKey, AuthenticationFailure> refusal) throws AuthenticationFailure {
		if (!AccessTokens.hasFormat(presented)) {
			throw refusal.apply(I18NConstants.ERROR_NOT_AN_ACCESS_TOKEN);
		}
		return ThreadContext.<Person, AuthenticationFailure, RuntimeException> inSystemContext(AccessTokenCheck.class,
			() -> {
				AccessToken token = AccessTokens.find(presented);
				if (token == null || !admits(token) || (login != null && !isOwner(token, login))) {
					throw refusal.apply(I18NConstants.ERROR_ACCESS_TOKEN_UNKNOWN);
				}
				Instant now = Instant.now();
				if (AccessTokens.isExpired(token, now)) {
					throw refusal.apply(I18NConstants.ERROR_ACCESS_TOKEN_EXPIRED);
				}

				if (!RepeatedCheck.isRepeated(req)) {
					try {
						AccessTokens.touch(token, now);
					} catch (RuntimeException ex) {
						// A last-used stamp that could not be written - two requests racing on one token,
						// say - is no reason to refuse a valid credential.
						Logger.warn("Could not record the use of personal access token '" + token.getName() + "' of '"
							+ token.getOwner().getName() + "'.", ex, AccessTokenCheck.class);
					}
				}
				GrantedScopes.report(req, AccessTokens.permissions(token));
				return token.getOwner();
			});
	}

	private static boolean isOwner(AccessToken token, String login) {
		return login.equalsIgnoreCase(token.getOwner().getName());
	}

	/**
	 * Whether the given token has a permission for this endpoint, directly or implied.
	 */
	private boolean admits(AccessToken token) {
		for (String permission : AccessTokenPermissions.getInstance().withImplied(AccessTokens.permissions(token))) {
			if (permission.startsWith(_scopePrefix)) {
				return true;
			}
		}
		return false;
	}

}
