/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.accesstoken;

import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Derived;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.func.misc.AlwaysFalse;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentication;

/**
 * Configuration of an authentication that accepts personal access tokens, however the client sends
 * them.
 *
 * @see AccessTokenAuthentication
 * @see AccessTokenBasicAuthentication
 */
@Abstract
public interface AccessTokenSchemeConfig<I extends ServerAuthentication<?>> extends ServerAuthentication.Config<I> {

	/**
	 * Configuration name of {@link #getScopePrefix()}.
	 */
	String SCOPE_PREFIX = "scope-prefix";

	/**
	 * The permissions that admit a token to the endpoint: the {@link AccessTokenPermissions access
	 * token permissions} whose names start with this prefix.
	 *
	 * <p>
	 * A token is accepted if it has at least one such permission, directly or implied by another of
	 * its permissions. Any other token is refused exactly like an unknown one.
	 * </p>
	 */
	@Name(SCOPE_PREFIX)
	@Mandatory
	String getScopePrefix();

	/**
	 * @see #getScopePrefix()
	 */
	void setScopePrefix(String value);

	/**
	 * Never: the tokens are created by the persons they belong to, not configured.
	 */
	@Override
	@Derived(fun = AlwaysFalse.class, args = {})
	boolean isSeparateSecretNeeded();

}
