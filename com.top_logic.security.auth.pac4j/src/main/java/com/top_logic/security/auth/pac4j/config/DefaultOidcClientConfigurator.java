/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.auth.pac4j.config;

import java.util.Map;
import java.util.Map.Entry;

import jakarta.servlet.ServletContext;

import org.pac4j.core.client.Client;
import org.pac4j.core.context.HttpConstants;
import org.pac4j.core.util.generator.ValueGenerator;
import org.pac4j.oidc.client.OidcClient;
import org.pac4j.oidc.config.OidcConfiguration;
import org.pac4j.oidc.metadata.StaticOidcOpMetadataResolver;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.util.ResourceRetriever;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.auth.ClientAuthenticationMethod;
import com.nimbusds.openid.connect.sdk.Prompt;
import com.nimbusds.openid.connect.sdk.op.OIDCProviderMetadata;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.MapBinding;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;

/**
 * Base class for {@link ClientConfigurator}s allowing to configure common properties.
 * 
 * @see #createRawClient()
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class DefaultOidcClientConfigurator<C extends DefaultOidcClientConfigurator.Config<?>>
		extends AbstractConfiguredInstance<C> implements ClientConfigurator {

	/**
	 * Value of the OIDC {@link OidcConfiguration#PROMPT} parameter demanding that the identity
	 * provider authenticates the user itself instead of answering from its single-sign-on session.
	 */
	private static final String PROMPT_LOGIN = Prompt.Type.LOGIN.toString();

	/**
	 * Value of the OIDC {@link OidcConfiguration#MAX_AGE} parameter accepting no authentication that
	 * happened before the request.
	 */
	private static final int MAX_AGE_IMMEDIATE = 0;

	/**
	 * Source of {@link Config#getSecret()}.
	 */
	private final SecretSource _secret;

	/**
	 * Result of {@link #hasProviderMetadataSource()}.
	 */
	private final boolean _hasProviderMetadataSource;

	/**
	 * Configuration options for {@link DefaultOidcClientConfigurator}.
	 */
	public interface Config<I extends DefaultOidcClientConfigurator<?>>
			extends ClientConfigurator.Config<I>, HasCallbackUrl {

		/**
		 * @see OidcConfiguration#getClientAuthenticationMethod()
		 * @see ClientAuthenticationMethod#CLIENT_SECRET_BASIC The default method to use, if none is
		 *      explicitly configured.
		 */
		@Name("client-authentication-method")
		@Nullable
		public String getClientAuthenticationMethod();

		/**
		 * @see OidcConfiguration#getClientId()
		 */
		@Name("client-id")
		@Mandatory
		public String getClientId();

		/**
		 * @see OidcConfiguration#getConnectTimeout()
		 */
		@Name("connect-timeout")
		@IntDefault(HttpConstants.DEFAULT_CONNECT_TIMEOUT)
		public int getConnectTimeout();

		/**
		 * @see #getDiscoveryURI()
		 */
		String DISCOVERY_URI = "discovery-uri";

		/**
		 * URL to retrieve {@link #getProviderMetadata()} from.
		 * 
		 * <p>
		 * If not set, {@link #getProviderMetadata()} must be configured explicitly.
		 * </p>
		 * 
		 * @see OidcConfiguration#getDiscoveryURI()
		 */
		@Name(DISCOVERY_URI)
		@Nullable
		public String getDiscoveryURI();

		/**
		 * @see OidcConfiguration#getLogoutUrl()
		 */
		@Name("logout-url")
		@Nullable
		public String getLogoutUrl();

		/**
		 * @see OidcConfiguration#getMaxAge()
		 */
		@Name("max-age")
		public Integer getMaxAge();

		/**
		 * @see OidcConfiguration#getMaxClockSkew()
		 */
		@Name("max-clock-skew")
		@IntDefault(OidcConfiguration.DEFAULT_MAX_CLOCK_SKEW)
		public int getMaxClockSkew();

		/**
		 * @see OidcConfiguration#getPreferredJwsAlgorithm()
		 * @see JWSAlgorithm#parse(String)
		 * @see JWSAlgorithm#RS256 The default algorithm to use, if none is configured.
		 */
		@Name("preferred-jws-algorithm")
		@Nullable
		@StringDefault("RS256")
		public String getPreferredJwsAlgorithm();

		/**
		 * @see OidcConfiguration#getResourceRetriever()
		 */
		@Name("resource-retriever")
		@InstanceFormat
		public ResourceRetriever getResourceRetriever();

		/**
		 * @see OidcConfiguration#getResponseMode()
		 */
		@Name("response-mode")
		@Nullable
		public String getResponseMode();

		/**
		 * @see OidcConfiguration#getResponseType()
		 */
		@Name("response-type")
		@StringDefault("code")
		public String getResponseType();

		/**
		 * @see #getScope()
		 */
		String SCOPE = "scope";

		/**
		 * The scopes requested from the identity provider, separated by space or comma.
		 *
		 * <p>
		 * If not set or empty, pac4j requests its default scopes.
		 * </p>
		 *
		 * @see OidcConfiguration#getScope()
		 */
		@Name(SCOPE)
		@Nullable
		public String getScope();

		/**
		 * @see #getSecret()
		 */
		String SECRET = "secret";

		/**
		 * The client secret to authenticate this application at the identity provider.
		 * 
		 * <p>
		 * Recommended is a reference to the secret by its name, so that the secret is not part of
		 * the configuration, e.g. <code>&lt;secret name="OIDC_CLIENT_SECRET"/&gt;</code>, which
		 * the default secret store reads from the environment variable of that name holding the
		 * plain secret. An attribute value is an encrypted secret, or a plain secret with the
		 * prefix <code>unencrypted:</code>.
		 * </p>
		 * 
		 * <p>
		 * The secret is not read at startup, so that the application starts without it. It is read
		 * when a login with this client starts and before each token request, so that a rotated
		 * secret is used without restart. While the secret is missing, the login page does not offer
		 * this client.
		 * </p>
		 * 
		 * @see OidcClientSecret
		 * @see OidcConfiguration#getSecret()
		 */
		@Name(SECRET)
		@Mandatory
		@Format(SecretSourceFormat.class)
		public PolymorphicConfiguration<? extends SecretSource> getSecret();

		/**
		 * @see #getSecret()
		 */
		void setSecret(PolymorphicConfiguration<? extends SecretSource> value);

		/**
		 * @see OidcConfiguration#getStateGenerator()
		 */
		@Name("state-generator")
		@Nullable
		@InstanceFormat
		public ValueGenerator getStateGenerator();

		/**
		 * @see OidcConfiguration#isUseNonce()
		 */
		@Name("use-nonce")
		public boolean getUseNonce();

		/**
		 * @see OidcConfiguration#isWithState()
		 */
		@Name("with-state")
		@BooleanDefault(true)
		public boolean getWithState();

		/**
		 * @see OidcConfiguration#getReadTimeout()
		 */
		@Name("read-timeout")
		@IntDefault(HttpConstants.DEFAULT_READ_TIMEOUT)
		public int getReadTimeout();

		/**
		 * @see OidcConfiguration#getCustomParams()
		 */
		@Name("custom-params")
		@MapBinding
		public Map<String, String> getCustomParams();

		/**
		 * @see #getProviderMetadata()
		 */
		String PROVIDER_METADATA = "provider-metadata";

		/**
		 * The provider detail configuration in JSON format.
		 * 
		 * <p>
		 * If not set, {@link #getDiscoveryURI()} must be set to dynamically retrieve the provider
		 * configuration.
		 * </p>
		 */
		@Name(PROVIDER_METADATA)
		@Format(ProviderFormat.class)
		public OIDCProviderMetadata getProviderMetadata();

		/**
		 * Parser for {@link OIDCProviderMetadata} JSON format.
		 */
		class ProviderFormat extends AbstractConfigurationValueProvider<OIDCProviderMetadata> {

			/**
			 * Creates a {@link ProviderFormat}.
			 */
			public ProviderFormat() {
				super(OIDCProviderMetadata.class);
			}

			@Override
			protected OIDCProviderMetadata getValueNonEmpty(String propertyName, CharSequence propertyValue)
					throws ConfigurationException {
				try {
					return OIDCProviderMetadata.parse(propertyValue.toString());
				} catch (ParseException ex) {
					throw new ConfigurationException(
						I18NConstants.INVALID_FORMAT__DETAILS.fill(ExceptionUtil.reasonKey(ex)),
						propertyName, propertyValue, ex);
				}
			}

			@Override
			protected String getSpecificationNonNull(OIDCProviderMetadata configValue) {
				return configValue.toJSONObject().toJSONString();
			}
		}

	}

	/**
	 * Creates a {@link DefaultOidcClientConfigurator} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DefaultOidcClientConfigurator(InstantiationContext context, C config) {
		super(context, config);
		_secret = context.getInstance(config.getSecret());
		_hasProviderMetadataSource = hasProviderMetadataSource();
		boolean hasClientId = !StringServices.isEmpty(config.getClientId());
		if (!_hasProviderMetadataSource) {
			if (!hasClientId) {
				/* A client that nobody configured is a normal state: an application can contain a
				 * client whose values come from environment variables that are not set. A warning
				 * would fail each test that counts a warning at the start as an error. */
				Logger.info("Login client '" + config.getName() + "' is not configured and is not offered.",
					DefaultOidcClientConfigurator.class);
			} else {
				Logger.warn("Login client '" + config.getName() + "' is not offered: neither '"
					+ Config.DISCOVERY_URI + "' nor '" + Config.PROVIDER_METADATA + "' is configured.",
					DefaultOidcClientConfigurator.class);
			}
		} else if (!hasClientId && hasConfiguredProviderMetadata(config)) {
			/* Only an explicit source of provider metadata shows that somebody configured the client. A
			 * subclass that derives its source from other values always has one, also when nobody
			 * configured it, and must not warn then. */
			Logger.warn("Login client '" + config.getName() + "' has no client ID, but '"
				+ Config.DISCOVERY_URI + "' or '" + Config.PROVIDER_METADATA + "' is configured.",
				DefaultOidcClientConfigurator.class);
		}
	}

	/**
	 * Whether the client knows where to get the metadata of its identity provider from.
	 *
	 * <p>
	 * A client without a source of provider metadata cannot start a login, so it is not
	 * {@link #isAvailable() available}.
	 * </p>
	 *
	 * <p>
	 * The method is called from the constructor of {@link DefaultOidcClientConfigurator}, so an
	 * implementation must depend on {@link #getConfig()} only, not on fields of a subclass.
	 * </p>
	 *
	 * @return Whether {@link Config#getDiscoveryURI()} or {@link Config#getProviderMetadata()} is
	 *         configured.
	 */
	protected boolean hasProviderMetadataSource() {
		return hasConfiguredProviderMetadata(getConfig());
	}

	/**
	 * Whether {@link Config#getDiscoveryURI()} or {@link Config#getProviderMetadata()} is configured.
	 */
	private static boolean hasConfiguredProviderMetadata(Config<?> config) {
		return !StringServices.isEmpty(config.getDiscoveryURI()) || config.getProviderMetadata() != null;
	}

	/**
	 * Whether the client has a source of provider metadata and its client secret is available now.
	 *
	 * @see #hasProviderMetadataSource()
	 * @see OidcClientSecret#isAvailable(SecretSource, String)
	 */
	@Override
	public boolean isAvailable() {
		return _hasProviderMetadataSource && OidcClientSecret.isAvailable(_secret, getConfig().getName());
	}

	@Override
	public final Client createClient(ServletContext context) {
		return initClient(createRawClient(), getConfig().getName(), context);
	}

	@Override
	public final Client createReauthenticationClient(ServletContext context) {
		OidcClient result = createRawClient();

		OidcConfiguration clientConfig = result.getConfiguration();
		clientConfig.setMaxAge(MAX_AGE_IMMEDIATE);
		clientConfig.addCustomParam(OidcConfiguration.PROMPT, PROMPT_LOGIN);

		return initClient(result, Pac4jConfigFactory.getReauthenticationName(getConfig().getName()), context);
	}

	/**
	 * Registers the given client under the given {@link Client#getName() name} and completes it with
	 * the settings every client built from this configuration shares.
	 */
	private Client initClient(OidcClient client, String name, ServletContext context) {
		client.setName(name);
		C config = getConfig();
		client.setCallbackUrl(Pac4jConfigFactory.resolveCallbackUrl(context, config));
		client.setUrlResolver(Pac4jConfigFactory.createUrlResolver(config));
		OidcClientSecret.install(client, _secret);

		return client;
	}

	/**
	 * Implementation of {@link #createClient(ServletContext)}.
	 * 
	 * @see #buildConfig()
	 */
	protected OidcClient createRawClient() {
		return createClientImpl(buildConfig());
	}

	/**
	 * Creates the client implementation form the given configuration.
	 */
	protected OidcClient createClientImpl(OidcConfiguration clientConfig) {
		return new OidcClient(clientConfig);
	}

	/**
	 * Creates a filled {@link Client} configuration from the application configuration.
	 */
	protected final OidcConfiguration buildConfig() {
		OidcConfiguration odic = createEmptyConfig();
		fillConfig(odic);
		return odic;
	}

	/**
	 * Creates an empty {@link OidcClient} configuration implementation object.
	 */
	protected OidcConfiguration createEmptyConfig() {
		return new OidcConfiguration();
	}

	/**
	 * Fills the given {@link OidcClient} configuration object with values from the application
	 * configuration.
	 * 
	 * <p>
	 * The client secret is not part of it, it is handed to the client when it is used.
	 * </p>
	 * 
	 * @see OidcClientSecret
	 */
	protected void fillConfig(OidcConfiguration odic) {
		Config<?> config = getConfig();
		String clientAuthenticationMethod = config.getClientAuthenticationMethod();
		if (clientAuthenticationMethod != null) {
			odic.setClientAuthenticationMethodAsString(clientAuthenticationMethod);
		}
		odic.setClientId(config.getClientId());
		odic.setConnectTimeout(config.getConnectTimeout());
		for (Entry<String, String> entry : config.getCustomParams().entrySet()) {
			String value = entry.getValue();
			if (!StringServices.isEmpty(value)) {
				odic.addCustomParam(entry.getKey(), value);
			}
		}
		odic.setDiscoveryURI(config.getDiscoveryURI());
		odic.setLogoutUrl(config.getLogoutUrl());
		odic.setMaxAge(config.getMaxAge());
		odic.setMaxClockSkew(config.getMaxClockSkew());
		String preferredJwsAlgorithm = config.getPreferredJwsAlgorithm();
		if (preferredJwsAlgorithm != null) {
			odic.setPreferredJwsAlgorithm(JWSAlgorithm.parse(preferredJwsAlgorithm));
		}
		OIDCProviderMetadata providerMetadata = config.getProviderMetadata();
		if (providerMetadata != null) {
			odic.setOpMetadataResolver(new StaticOidcOpMetadataResolver(odic, providerMetadata));
		}
		odic.setReadTimeout(config.getReadTimeout());
		odic.setResourceRetriever(config.getResourceRetriever());
		odic.setResponseMode(config.getResponseMode());
		odic.setResponseType(config.getResponseType());
		String scope = config.getScope();
		if (!StringServices.isEmpty(scope)) {
			odic.setScope(scope);
		}
		ValueGenerator stateGenerator = config.getStateGenerator();
		if (stateGenerator != null) {
			odic.setStateGenerator(stateGenerator);
		}
		odic.setUseNonce(config.getUseNonce());
		odic.setWithState(config.getWithState());
	}

}
