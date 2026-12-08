/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.api;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Derived;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.func.misc.AlwaysFalse;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.openapi.common.authentication.SecretConfiguration;
import com.top_logic.service.openapi.common.authentication.apikey.APIKeyPosition;
import com.top_logic.service.openapi.common.document.SecuritySchemeObject;
import com.top_logic.service.openapi.common.document.SecuritySchemeType;
import com.top_logic.service.openapi.common.util.OpenAPIConfigs;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentication;
import com.top_logic.service.openapi.server.authentication.http.basic.I18NConstants;
import com.top_logic.util.TLContext;

/**
 * Demo for a custom authentication mechanism for an <i>OpenAPI</i> interface.
 */
public class CustomAuthentication extends AbstractConfiguredInstance<CustomAuthentication.Config<?>>
		implements ServerAuthentication<CustomAuthentication.Config<?>> {

	/**
	 * Configuration options for {@link CustomAuthentication}.
	 */
	public interface Config<I extends CustomAuthentication> extends ServerAuthentication.Config<I> {

		/** Configuration name for {@link #getHeader()}. */
		String HEADER = "header";

		/** Configuration name for {@link #getLookupUser()}. */
		String LOOKUP_USER = "lookup-user";

		/**
		 * The header that contains the secret.
		 */
		@Name(HEADER)
		@Mandatory
		String getHeader();

		/**
		 * A function looking up a user for a given secret, see {@link UserLookup}.
		 *
		 * <p>
		 * As TL-Script a function taking the value of the {@link #getHeader() header}, e.g.
		 * <code>secret -&gt; ...</code>, whose result is the account or nothing. A Java class
		 * implementing {@link UserLookup} can be given instead.
		 * </p>
		 */
		@Name(LOOKUP_USER)
		@Mandatory
		PolymorphicConfiguration<? extends UserLookup> getLookupUser();

		/**
		 * Look-up of the account a request authenticates as.
		 *
		 * @see Config#getLookupUser()
		 */
		interface UserLookup {

			/**
			 * Looks up the account for the given secret.
			 *
			 * <p>
			 * Called without access checks in a system context, before any user is logged in.
			 * </p>
			 *
			 * @param secret
			 *        The value of the {@link Config#getHeader() header} of the request,
			 *        <code>null</code> if the request has none.
			 * @return The account the secret belongs to, <code>null</code> if there is none.
			 */
			Person lookupUser(String secret);

		}

		@Override
		@Derived(fun = AlwaysFalse.class, args = {})
		boolean isSeparateSecretNeeded();
	}

	private final Config.UserLookup _lookupUser;

	/**
	 * Creates a {@link CustomAuthentication} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public CustomAuthentication(InstantiationContext context, Config<?> config) {
		super(context, config);

		_lookupUser = context.getInstance(config.getLookupUser());
	}

	@Override
	public SecuritySchemeObject createSchemaObject(String schemaName) {
		SecuritySchemeObject securityScheme = OpenAPIConfigs.newSecuritySchema(schemaName);
		securityScheme.setType(SecuritySchemeType.API_KEY);
		securityScheme.setIn(APIKeyPosition.HEADER);
		securityScheme.setName(getConfig().getHeader());
		return securityScheme;
	}

	@Override
	public Authenticator createAuthenticator(List<? extends SecretConfiguration> availableSecrets) {
		return new CustomAuthenticator(getConfig().getHeader(), _lookupUser);
	}

	static class CustomAuthenticator implements Authenticator {

		private String _header;

		private Config.UserLookup _lookupUser;

		public CustomAuthenticator(String header, Config.UserLookup lookupUser) {
			_header = header;
			_lookupUser = lookupUser;
		}

		@Override
		public Person authenticate(HttpServletRequest req, HttpServletResponse resp)
				throws AuthenticationFailure {
			return TLContext.inSystemContext(CustomAuthenticator.class, () -> {
				String header = req.getHeader(_header);
				// The lookup runs during authentication, before any user is logged in. It must
				// therefore not be subject to a user's access rights.
				Person account = ThreadContext.<Person, RuntimeException, RuntimeException> withoutSecurityChecks(
					() -> _lookupUser.lookupUser(header));
				if (account == null) {
					throw new AuthenticationFailure(I18NConstants.AUTH_FAILED_WRONG_AUTHENTICATION_DATA);
				}
				return account;
			});
		}

	}

}
