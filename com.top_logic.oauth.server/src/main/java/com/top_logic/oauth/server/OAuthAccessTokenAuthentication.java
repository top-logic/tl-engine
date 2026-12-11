/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.oauth.server;

import java.util.List;

import com.nimbusds.oauth2.sdk.token.AccessTokenType;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Derived;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.func.misc.AlwaysFalse;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.service.openapi.common.authentication.SecretConfiguration;
import com.top_logic.service.openapi.common.document.SecuritySchemeObject;
import com.top_logic.service.openapi.common.util.OpenAPIConfigs;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentication;

/**
 * The client opens the login page of the application in the browser. The person signs in and
 * chooses what the client may do; a request of the client then acts as that person. Nothing is
 * copied into the client, and this kind needs no stored key.
 *
 * @implNote Authenticates a caller by an access token of the {@link OAuthAuthorizationServer} of
 *           the application, sent in the header <code>Authorization: Bearer</code>. A token is
 *           accepted only at the {@link Config#getResource() resource} it was issued for, so that a
 *           token a client obtained for one endpoint cannot be replayed at another. See the
 *           developer article <code>oauth-server</code>.
 *
 *           <p>
 *           A client needs no configured credential: a refusal names the protected resource
 *           metadata of the endpoint ({@link ProtectedResources}), from which the client learns the
 *           authorization server and signs the person in.
 *           </p>
 */
@Label("OAuth sign-in")
public class OAuthAccessTokenAuthentication
		extends AbstractConfiguredInstance<OAuthAccessTokenAuthentication.Config<?>>
		implements ServerAuthentication<OAuthAccessTokenAuthentication.Config<?>>, EndpointCredential.Provider {

	/**
	 * Configuration options for {@link OAuthAccessTokenAuthentication}.
	 */
	@TagName("oauth-access-token-authentication")
	public interface Config<I extends OAuthAccessTokenAuthentication> extends ServerAuthentication.Config<I> {

		/**
		 * Configuration name of {@link #getResource()}.
		 */
		String RESOURCE = "resource";

		/**
		 * The path of the endpoint that this sign-in protects, below the address of the application
		 * and with a leading slash, for example <code>/mcp</code>. A sign-in is valid for this path
		 * only.
		 *
		 * @implNote The resource (RFC 8707) the guarded endpoint is, which a token must have been
		 *           issued for: either an absolute URI, or a path relative to the context path of
		 *           the application, which is resolved against the application URL as the request
		 *           reaches it. The form displays the property outside the group of the
		 *           {@link Advanced} properties, because it is {@link Mandatory}.
		 */
		@Name(RESOURCE)
		@Label("Protected path")
		@Mandatory
		String getResource();

		/**
		 * Configuration name of {@link #getScopePrefix()}.
		 */
		String SCOPE_PREFIX = "scope-prefix";

		/**
		 * Which permissions the person can grant to the client when signing in: the permissions
		 * whose technical names start with this text. Empty: the person has no choice, and the
		 * client gets none of these permissions.
		 *
		 * @implNote The scopes a client may be granted at the resource are the access token
		 *           permissions whose names start with this prefix. The person who signs a client
		 *           in chooses on the consent page which of them the client may use, among those
		 *           available to their account, preselected as the permissions say. The endpoint
		 *           receives the chosen scopes with every request. A grant of a resource without
		 *           scopes carries no scope.
		 */
		@Name(SCOPE_PREFIX)
		@Advanced
		@Nullable
		String getScopePrefix();

		/**
		 * Never: the tokens are issued by the application itself, not configured.
		 */
		@Override
		@Derived(fun = AlwaysFalse.class, args = {})
		boolean isSeparateSecretNeeded();

	}

	/**
	 * Creates a {@link OAuthAccessTokenAuthentication} from configuration.
	 */
	@CalledByReflection
	public OAuthAccessTokenAuthentication(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public SecuritySchemeObject createSchemaObject(String schemaName) {
		SecuritySchemeObject securityScheme = OpenAPIConfigs.newHTTPAuthentication(schemaName);
		securityScheme.setScheme(AccessTokenType.BEARER.getValue());
		securityScheme.setUserContext(true, null);
		return securityScheme;
	}

	/**
	 * A credential the client obtains by itself: it finds the authorization server in the
	 * protected resource metadata of the endpoint and signs the person in through the browser.
	 */
	@Override
	public EndpointCredential endpointCredential() {
		String metadataPath = ProtectedResources.metadataPath(getConfig().getResource());
		return EndpointCredential.bySignIn(I18NConstants.CREDENTIAL_SIGN_IN,
			context -> I18NConstants.CREDENTIAL_SIGN_IN_OBTAIN__URL.fill(context.url(metadataPath)));
	}

	/**
	 * Creates the authenticator and announces the {@link Config#getResource() resource} in
	 * {@link ProtectedResources}, so that its metadata is served from now on.
	 */
	@Override
	public Authenticator createAuthenticator(List<? extends SecretConfiguration> availableSecrets) {
		String resource = getConfig().getResource();
		ProtectedResources.register(resource, getConfig().getScopePrefix());
		return new OAuthAccessTokenAuthenticator(resource);
	}

}
