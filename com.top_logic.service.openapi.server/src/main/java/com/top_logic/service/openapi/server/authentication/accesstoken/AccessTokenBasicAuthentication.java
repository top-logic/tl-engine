/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.accesstoken;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.service.openapi.common.authentication.SecretConfiguration;
import com.top_logic.service.openapi.common.document.SecuritySchemeObject;
import com.top_logic.service.openapi.common.util.OpenAPIConfigs;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentication;

/**
 * Authenticates a caller by HTTP basic with the login name of an account and a personal access
 * token of that account as password.
 *
 * <p>
 * For clients that can send nothing but a login name and a password, e.g. a file manager. Unlike
 * the password of the account, the token is created for the client, can be revoked on its own, and
 * names what the client may do. As with {@link AccessTokenAuthentication}, the tokens are not
 * configured, see {@link AccessTokens}, and only a token with a permission for the endpoint is
 * accepted, see {@link AccessTokenSchemeConfig#getScopePrefix()}.
 * </p>
 *
 * @see AccessTokenBasicAuthenticator
 */
@Label("Personal access token as HTTP basic password")
public class AccessTokenBasicAuthentication extends AbstractConfiguredInstance<AccessTokenBasicAuthentication.Config<?>>
		implements ServerAuthentication<AccessTokenBasicAuthentication.Config<?>>, EndpointCredential.Provider {

	/**
	 * Configuration options for {@link AccessTokenBasicAuthentication}.
	 */
	@TagName("personal-access-token-basic-authentication")
	public interface Config<I extends AccessTokenBasicAuthentication> extends AccessTokenSchemeConfig<I> {
		// Pure sum interface.
	}

	/**
	 * Creates a {@link AccessTokenBasicAuthentication} from configuration.
	 */
	@CalledByReflection
	public AccessTokenBasicAuthentication(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public SecuritySchemeObject createSchemaObject(String schemaName) {
		SecuritySchemeObject securityScheme = OpenAPIConfigs.newHTTPAuthentication(schemaName);
		securityScheme.setScheme(EndpointCredential.BASIC_SCHEME);
		securityScheme.setUserContext(true, null);
		return securityScheme;
	}

	@Override
	public EndpointCredential endpointCredential() {
		return new EndpointCredential(I18NConstants.CREDENTIAL_PERSONAL_ACCESS_TOKEN_BASIC,
			EndpointCredential.AUTHORIZATION_HEADER, I18NConstants.CREDENTIAL_PERSONAL_ACCESS_TOKEN_BASIC_VALUE,
			context -> I18NConstants.CREDENTIAL_PERSONAL_ACCESS_TOKEN_OBTAIN);
	}

	@Override
	public Authenticator createAuthenticator(List<? extends SecretConfiguration> availableSecrets) {
		return new AccessTokenBasicAuthenticator(getConfig().getScopePrefix());
	}

}
