/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.impl;

import jakarta.servlet.http.HttpServletRequest;

import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.RepeatedCheck;

/**
 * The authenticated request a {@link ServiceMethod} answers.
 */
public class ServiceRequest {

	/**
	 * Check of the credentials of a request.
	 */
	public interface Authentication {

		/**
		 * The account the request is authenticated for, <code>null</code> for no special account.
		 *
		 * @throws AuthenticationFailure
		 *         If the request is not authenticated, or the account is locked.
		 */
		Person authenticate() throws AuthenticationFailure;

	}

	private final HttpServletRequest _request;

	private final Authentication _authentication;

	private final Person _account;

	/**
	 * Creates a {@link ServiceRequest}.
	 *
	 * @param request
	 *        The request.
	 * @param authentication
	 *        The check of the credentials of the request. It is made at once, and can be repeated
	 *        later.
	 * @throws AuthenticationFailure
	 *         If the check fails.
	 */
	public ServiceRequest(HttpServletRequest request, Authentication authentication) throws AuthenticationFailure {
		_request = request;
		_authentication = authentication;
		_account = authentication.authenticate();
	}

	/**
	 * The HTTP request.
	 */
	public HttpServletRequest getRequest() {
		return _request;
	}

	/**
	 * The user in whose context the request is processed. May be <code>null</code>. In this case the
	 * request is processed in system context.
	 */
	public Person getAccount() {
		return _account;
	}

	/**
	 * Repeats the check of the credentials.
	 *
	 * <p>
	 * For an operation that takes longer than an ordinary one: The account may be locked, or its token
	 * revoked or expired meanwhile. The {@link #getRequest() request} must not have ended. The check is not
	 * recorded as use of the credential, see {@link RepeatedCheck}.
	 * </p>
	 *
	 * @return Whether the request is still authenticated for the same {@link #getAccount() account}. If
	 *         this cannot be checked, the result is <code>false</code>.
	 */
	public boolean isStillAuthenticated() {
		RepeatedCheck.mark(_request);
		return ThreadContext.inSystemContext(ServiceRequest.class, () -> {
			try {
				Person account = _authentication.authenticate();
				return account == null ? _account == null : account.equals(_account);
			} catch (AuthenticationFailure ex) {
				Logger.debug(() -> "The request is no longer authenticated: " + ex.getMessage(), ServiceRequest.class);
				return false;
			} catch (RuntimeException ex) {
				Logger.error("Failed to check whether a request is still authenticated.", ex, ServiceRequest.class);
				return false;
			}
		});
	}

}
