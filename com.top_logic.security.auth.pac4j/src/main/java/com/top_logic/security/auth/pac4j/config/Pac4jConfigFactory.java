/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.auth.pac4j.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.servlet.ServletContext;

import org.pac4j.core.adapter.FrameworkAdapter;
import org.pac4j.core.authorization.authorizer.RequireAnyRoleAuthorizer;
import org.pac4j.core.client.Client;
import org.pac4j.core.client.Clients;
import org.pac4j.core.client.IndirectClient;
import org.pac4j.core.config.ConfigFactory;
import org.pac4j.core.http.url.DefaultUrlResolver;
import org.pac4j.core.http.url.UrlResolver;
import org.pac4j.core.util.Pac4jConstants;
import org.pac4j.jee.filter.SecurityFilter;

import com.top_logic.base.accesscontrol.DefaultExternalUserMapping;
import com.top_logic.base.accesscontrol.ExternalUserMapping;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.AuthenticationCategory;
import com.top_logic.basic.module.services.ServletContextService;

/**
 * <i>TopLogic</i> module building the pac4j configuration.
 * 
 * @see org.pac4j.core.config.Config
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@ServiceDependencies({
	ServletContextService.Module.class,
	SecretStoreService.Module.class
})
@ServiceCategory.Of(AuthenticationCategory.class)
public class Pac4jConfigFactory<C extends Pac4jConfigFactory.Config<?>> extends ConfiguredManagedClass<C> {

	/**
	 * Suffix appended to the {@link ClientConfigurator.Config#getName() name} of a configured client
	 * to name the re-authentication client derived from it.
	 *
	 * @see ClientConfigurator#createReauthenticationClient(ServletContext)
	 */
	public static final String REAUTHENTICATION_SUFFIX = "-reauthentication";

	/**
	 * Configuration options for {@link Pac4jConfigFactory}.
	 */
	public interface Config<I extends Pac4jConfigFactory<?>> extends ConfiguredManagedClass.Config<I>, HasCallbackUrl {

		@Override
		@StringDefault("/servlet/callback")
		String getCallbackUrl();

		/**
		 * Authentication {@link Client} configurations.
		 */
		@Name("clients")
		@Key(ClientConfigurator.Config.NAME)
		@ImplementationClassDefault(DefaultOidcClientConfigurator.class)
		Map<String, ClientConfigurator.Config<? extends ClientConfigurator>> getClients();

	}

	/**
	 * The {@link ConfigFactory} used by Pac4j.
	 * <p>
	 * This is used in the <code>web.xml</code> or the <code>web-fragment.xml</code> as value for
	 * the parameter <code>configFactory</code> of the {@link SecurityFilter}. The
	 * {@link Pac4jConfigFactory} cannot be used, as every {@link ConfigFactory} needs to have a
	 * default constructor.
	 * </p>
	 */
	public static class TLPac4jConfigFactory implements ConfigFactory {

		@Override
		public org.pac4j.core.config.Config build(Object... parameters) {
			return Pac4jConfigFactory.getInstance().getPac4jConfig();
		}

	}

	private final Map<String, ? extends ClientConfigurator> _clientConfigurators;

	/**
	 * The {@link ClientConfigurator.Config#getUserNameExtractor() user name extractors} indexed by
	 * the {@link ClientConfigurator.Config#getName() name} of the configured client.
	 */
	private final Map<String, UserNameExtractor> _userNameExtractors = new HashMap<>();

	/**
	 * The {@link ClientConfigurator.Config#getUserMapping() user mappings} indexed by the
	 * {@link ClientConfigurator.Config#getName() name} of the configured client.
	 */
	private final Map<String, ExternalUserMapping> _userMappings = new HashMap<>();

	private org.pac4j.core.config.Config _pac4jConfig;

	/**
	 * Creates a {@link Pac4jConfigFactory} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public Pac4jConfigFactory(InstantiationContext context, C config) {
		super(context, config);

		_clientConfigurators = TypedConfiguration.getInstanceMap(context, config.getClients());
		for (ClientConfigurator.Config<?> clientConfig : config.getClients().values()) {
			String name = clientConfig.getName();
			_userNameExtractors.put(name, context.getInstance(clientConfig.getUserNameExtractor()));
			_userMappings.put(name, context.getInstance(clientConfig.getUserMapping()));
		}
	}

	/**
	 * The {@link ClientConfigurator} of the client configured under the given
	 * {@link ClientConfigurator.Config#getName() name}, or <code>null</code> if no such client is
	 * configured.
	 */
	public ClientConfigurator getClientConfigurator(String configuredName) {
		return _clientConfigurators.get(configuredName);
	}

	/**
	 * The {@link UserNameExtractor} for the given {@link Client#getName() client name}.
	 * 
	 * <p>
	 * A re-authentication client answers the extractor of the client it is derived from.
	 * </p>
	 * 
	 * @see ClientConfigurator.Config#getUserNameExtractor()
	 * @see #getConfiguredName(String)
	 */
	public UserNameExtractor getUserNameExtractor(String clientName) {
		if (getClientConfig(clientName) == null) {
			return DefaultUserNameExtractor.INSTANCE;
		}
		return _userNameExtractors.get(getConfiguredName(clientName));
	}

	/**
	 * The {@link ExternalUserMapping} for the given {@link Client#getName() client name}.
	 * 
	 * <p>
	 * A re-authentication client answers the mapping of the client it is derived from.
	 * </p>
	 * 
	 * @see ClientConfigurator.Config#getUserMapping()
	 * @see #getConfiguredName(String)
	 */
	public ExternalUserMapping getUserMapping(String clientName) {
		if (getClientConfig(clientName) == null) {
			return DefaultExternalUserMapping.INSTANCE;
		}
		return _userMappings.get(getConfiguredName(clientName));
	}

	/**
	 * The configuration of the client with the given {@link Client#getName() name}, or
	 * <code>null</code> if no such client is configured.
	 *
	 * <p>
	 * The single place translating a runtime client name to the configuration it was built from, so
	 * that a re-authentication client answers with the configuration of the client it is derived
	 * from and maps the external user name to an account exactly like a login does.
	 * </p>
	 *
	 * @see #getConfiguredName(String)
	 */
	public ClientConfigurator.Config<?> getClientConfig(String clientName) {
		ClientConfigurator.Config<?> result = getConfig().getClients().get(getConfiguredName(clientName));
		if (result == null) {
			Logger.error("No such client configured: " + clientName, Pac4jConfigFactory.class);
		}
		return result;
	}

	@Override
	protected void startUp() {
		super.startUp();

		_pac4jConfig = buildPac4jConfig(ServletContextService.getInstance().getServletContext());
	}

	/**
	 * Creates the pac4j configuration.
	 * 
	 * @see org.pac4j.core.config.Config
	 */
	protected org.pac4j.core.config.Config buildPac4jConfig(ServletContext context) {
		List<Client> clientList = new ArrayList<>();
		for (ClientConfigurator configurator : _clientConfigurators.values()) {
			Client client = configurator.createClient(context);
			if (client != null) {
				clientList.add(client);
			}
		}
		// After the login clients, so that a request that names no client keeps being answered by a
		// login client.
		for (ClientConfigurator configurator : _clientConfigurators.values()) {
			Client client = configurator.createReauthenticationClient(context);
			if (client != null) {
				clientList.add(client);
			}
		}

		for (Client client : clientList) {
			if (client instanceof IndirectClient indirect) {
				// A failed login leads to the login page, from which the visitor retries on purpose.
				// pac4j's guard against redirect loops would refuse that retry with 401.
				indirect.setCheckAuthenticationAttempt(false);
			}
		}

		final Clients clients = new Clients(resolveCallbackUrl(context, getConfig()), clientList);
		clients.setUrlResolver(createUrlResolver(getConfig()));

		// Required, if more than one client is registered. Without that setting, pac4j does not use
		// any client for authentication, even if the request selects a client by setting a request
		// parameter. The setting also limits which clients a request may select by name, so the
		// re-authentication clients are part of it.
		clients.setDefaultSecurityClients(clientNames(clients));

		final org.pac4j.core.config.Config config = new org.pac4j.core.config.Config(clients);

		config.addAuthorizer("admin", new RequireAnyRoleAuthorizer("ROLE_ADMIN"));
		String contextPath = context.getContextPath();
		Supplier<String> errorUrl = () -> LoginFailureLogic.loginRetryUrl(contextPath);
		Supplier<String> startUrl = () -> LoginFailureLogic.startUrl(contextPath);
		config.setSecurityLogic(new LoginFailureLogic.Security(errorUrl));
		config.setCallbackLogic(new LoginFailureLogic.Callback(errorUrl, startUrl));
		FrameworkAdapter.INSTANCE.applyDefaultSettingsIfUndefined(config);
		return config;
	}

	/**
	 * Gets the names of the given clients as comma separated string.
	 */
	private String clientNames(Clients clients) {
		StringBuilder sb = new StringBuilder();
		boolean second = false;
		for (Client c : clients.getClients()) {
			if (second) {
				sb.append(Pac4jConstants.ELEMENT_SEPARATOR);
			} else {
				second = true;
			}
			sb.append(c.getName());
		}
		return sb.toString();
	}

	/**
	 * The {@link Client#getName() name} of the re-authentication client derived from the configured
	 * client with the given name.
	 *
	 * @see #REAUTHENTICATION_SUFFIX
	 */
	public static String getReauthenticationName(String clientName) {
		return clientName + REAUTHENTICATION_SUFFIX;
	}

	/**
	 * The name of the configured client the given {@link Client#getName() client name} stands for.
	 *
	 * <p>
	 * A re-authentication client answers the name of the client it is derived from, every other
	 * name answers itself.
	 * </p>
	 *
	 * @see #getReauthenticationName(String)
	 */
	public static String getConfiguredName(String clientName) {
		if (clientName != null && clientName.endsWith(REAUTHENTICATION_SUFFIX)) {
			return clientName.substring(0, clientName.length() - REAUTHENTICATION_SUFFIX.length());
		}
		return clientName;
	}

	/**
	 * Creates a callback URL from the given configuration.
	 */
	public static String resolveCallbackUrl(ServletContext context, HasCallbackUrl config) {
		String callbackUrl = config.getCallbackUrl();
		if (callbackUrl == null) {
			return null;
		}
		if (!config.isCallbackUrlAbsolute()) {
			callbackUrl = context.getContextPath() + callbackUrl;
		}
		return callbackUrl;
	}

	/** The {@link org.pac4j.core.config.Config} to be used. */
	public org.pac4j.core.config.Config getPac4jConfig() {
		return _pac4jConfig;
	}

	/**
	 * Creates an {@link UrlResolver} respecting {@link HasCallbackUrl#isCallbackUrlAbsolute()}.
	 */
	public static UrlResolver createUrlResolver(HasCallbackUrl config) {
		return new DefaultUrlResolver(!config.isCallbackUrlAbsolute());
	}

	/**
	 * The singleton instance of {@link Pac4jConfigFactory}.
	 */
	public static Pac4jConfigFactory<?> getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Singleton container of {@link Pac4jConfigFactory}.
	 */
	public static class Module extends TypedRuntimeModule<Pac4jConfigFactory<?>> {

		/**
		 * Singleton {@link Pac4jConfigFactory.Module} instance.
		 */
		public static final Pac4jConfigFactory.Module INSTANCE = new Pac4jConfigFactory.Module();

		private Module() {
			// Singleton constructor.
		}

		@SuppressWarnings({ "unchecked", "rawtypes" })
		@Override
		public Class<Pac4jConfigFactory<?>> getImplementation() {
			return (Class) Pac4jConfigFactory.class;
		}

	}

}
