/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.http.basic;

import jakarta.servlet.http.HttpServletRequest;

import com.top_logic.base.accesscontrol.LoginCredentials;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.util.TLContext;

/**
 * {@link Authenticator} that authenticates system users against the built-in password database.
 */
public class BasicUserAuthenticator extends BasicAuthenticator {

	@Override
	protected Person authenticateUser(HttpServletRequest req, String user, char[] password) throws AuthenticationFailure {
		return TLContext.inSystemContext(BasicUserAuthenticator.class, () -> {
			Person person = Person.byName(user);
			if (person == null) {
				throw authenticationFailure(I18NConstants.AUTH_FAILED_WRONG_AUTHENTICATION_DATA);
			}
			
			AuthenticationDevice authDevice = person.getAuthenticationDevice();
			if (authDevice == null) {
				throw authenticationFailure(I18NConstants.AUTH_FAILED_WRONG_AUTHENTICATION_DATA);
			}
			
			boolean authenticated = authDevice.authentify(
				LoginCredentials.fromUserAndPassword(person, password));
			if (!authenticated) {
				throw authenticationFailure(I18NConstants.AUTH_FAILED_WRONG_AUTHENTICATION_DATA);
			}
			
			return person;
		});
	}
}
