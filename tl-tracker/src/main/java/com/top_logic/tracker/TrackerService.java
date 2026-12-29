/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.InterfacesCategory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.error.TopLogicException;

/**
 * Service connecting the application to external issue trackers.
 *
 * <p>
 * The service holds the kinds of issue trackers the application can connect to. Starting it does not
 * contact a tracker, so the application starts also when one is not reachable.
 * </p>
 *
 * @implNote A connection is a server of a {@link TrackerProviderType registered type} and its
 *           credentials. The service does not know the connections, it only opens them.
 *           {@link #createProvider(String, String, String, PolymorphicConfiguration, ClientTLS)} is for a
 *           caller with a configured connection, which keeps the {@link TrackerProvider} itself.
 *           {@link #provider(TrackerConnectionKey)} is for an application whose users manage
 *           connections: the service keeps one provider per connection until its settings change,
 *           and {@link #places(TrackerConnectionKey)} answers the places of such a connection for
 *           interactive work, e.g. the options of a form. An answer is kept for
 *           {@link #ANSWER_TIME}, a failure for {@link #FAILURE_TIME}. The first operation on an
 *           opened connection reports a tracker that is not reachable.
 */
@ServiceCategory.Of(InterfacesCategory.class)
@ServiceDependencies({
	// The credentials of the providers read named secrets.
	SecretStoreService.Module.class,
})
public class TrackerService extends ConfiguredManagedClass<TrackerService.Config<?>> {

	/**
	 * Configuration of {@link TrackerService}.
	 */
	public interface Config<I extends TrackerService> extends ConfiguredManagedClass.Config<I> {

		/**
		 * Configuration property name of {@link #getProviderTypes()}.
		 */
		String PROVIDER_TYPES = "provider-types";

		/**
		 * The kinds of issue trackers the application can connect to, by their name.
		 *
		 * @see #PROVIDER_TYPES
		 */
		@Name(PROVIDER_TYPES)
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		Map<String, TrackerProviderType.Config<?>> getProviderTypes();

	}

	/**
	 * How long the places of a connection are kept for interactive work.
	 */
	public static final Duration ANSWER_TIME = Duration.ofSeconds(30);

	/**
	 * How long the failure of asking the places of a connection is kept.
	 */
	public static final Duration FAILURE_TIME = Duration.ofSeconds(5);

	/**
	 * How many connections are kept at most.
	 */
	public static final int SIZE = 1000;

	/**
	 * The places of a tracker, or why they could not be asked.
	 *
	 * @param places
	 *        The names of the places, see {@link TrackerProvider#places()}; empty with a problem.
	 * @param problem
	 *        Why the places could not be asked, {@code null} if they could.
	 */
	public record Places(List<String> places, ResKey problem) {

		/**
		 * Creates {@link Places}.
		 */
		public Places {
			places = List.copyOf(places);
		}
	}

	private final Map<String, TrackerProviderType> _types = new LinkedHashMap<>();

	private final Map<TrackerConnectionKey, TrackerProvider> _providers = new ConcurrentHashMap<>();

	private final AnswerCache<TrackerConnectionKey, Places> _places =
		new AnswerCache<>(ANSWER_TIME, FAILURE_TIME, SIZE, places -> places.problem() != null);

	/**
	 * Creates a {@link TrackerService} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public TrackerService(InstantiationContext context, Config<?> config) {
		super(context, config);
		for (TrackerProviderType.Config<?> type : config.getProviderTypes().values()) {
			TrackerProviderType instance = context.getInstance(type);
			if (instance != null) {
				_types.put(type.getName(), instance);
			}
		}
	}

	/**
	 * The names of the registered {@link TrackerProviderType}s, in the order of the configuration.
	 */
	public List<String> getProviderTypeNames() {
		return new ArrayList<>(_types.keySet());
	}

	/**
	 * The registered {@link TrackerProviderType} of the given name.
	 *
	 * @return The type, {@code null} if none is registered under the name.
	 */
	public TrackerProviderType getProviderType(String name) {
		return name == null ? null : _types.get(name);
	}

	/**
	 * Opens a connection to an issue tracker, for a caller that keeps the provider itself.
	 *
	 * @param providerType
	 *        The {@link TrackerProviderType#getName() name of the type} of the server.
	 * @param url
	 *        The URL of the server, empty for the {@link TrackerProviderType#defaultUrl() public
	 *        service} of the type.
	 * @param user
	 *        The user name, see
	 *        {@link TrackerProviderType#credentials(String, PolymorphicConfiguration)}.
	 * @param secret
	 *        The access token or password. It is read for each request; a missing one is reported by
	 *        the operations of the provider.
	 * @param tls
	 *        The client TLS of the connection, <code>null</code> for the default TLS settings of the
	 *        JVM.
	 * @return The provider.
	 * @throws TopLogicException
	 *         If the type is not registered, or the URL or the user name is missing or invalid.
	 */
	public TrackerProvider createProvider(String providerType, String url, String user,
			PolymorphicConfiguration<? extends SecretSource> secret, ClientTLS tls) {
		TrackerProviderType type = getProviderType(providerType);
		if (type == null) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_PROVIDER_TYPE__TYPE_KNOWN.fill(providerType,
				String.join(", ", getProviderTypeNames())));
		}
		String serverUrl = StringServices.isEmpty(url) ? type.defaultUrl() : url;
		if (serverUrl == null) {
			throw new TopLogicException(I18NConstants.ERROR_MISSING_URL);
		}
		return type.createProvider(new TrackerConnectionSettings(serverUrl, type.credentials(user, secret), tls));
	}

	/**
	 * {@link #createProvider(String, String, String, PolymorphicConfiguration, ClientTLS)} with the
	 * default TLS settings of the JVM.
	 */
	public TrackerProvider createProvider(String providerType, String url, String user,
			PolymorphicConfiguration<? extends SecretSource> secret) {
		return createProvider(providerType, url, user, secret, null);
	}

	/**
	 * The provider of the connection with the given key, created when the key is asked for the
	 * first time.
	 *
	 * @throws TopLogicException
	 *         If the type is not registered, or the URL is missing or invalid.
	 */
	public TrackerProvider provider(TrackerConnectionKey key) {
		TrackerProvider existing = _providers.get(key);
		if (existing != null) {
			return existing;
		}
		NamedSecretSource.Config secret = TypedConfiguration.newConfigItem(NamedSecretSource.Config.class);
		secret.setName(key.secretName());
		TrackerProvider created = createProvider(key.providerType(), key.url(), null, secret,
			TypedConfigUtil.createInstance(key.tls()));
		TrackerProvider concurrent = _providers.putIfAbsent(key, created);
		return concurrent == null ? created : concurrent;
	}

	/**
	 * The places of the tracker of the connection with the given key for interactive work, as the
	 * tracker answered lately.
	 *
	 * @return The places, or the problem opening the connection or asking for them.
	 */
	public Places places(TrackerConnectionKey key) {
		return _places.get(key, () -> {
			try {
				return new Places(provider(key).places(), null);
			} catch (TopLogicException ex) {
				return new Places(List.of(), ex.getErrorKey());
			}
		});
	}

	/**
	 * Drops the providers of the connection with the given identifier and what its tracker
	 * answered, so that the next {@link #provider(TrackerConnectionKey)} creates a new one.
	 *
	 * @param connection
	 *        See {@link TrackerConnectionKey#connection()}.
	 */
	public void forget(String connection) {
		_providers.keySet().removeIf(key -> key.connection().equals(connection));
		_places.forget(key -> key.connection().equals(connection));
	}

	/**
	 * The {@link TrackerService} of the running application.
	 */
	public static TrackerService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Module of the {@link TrackerService}.
	 */
	public static final class Module extends TypedRuntimeModule<TrackerService> {

		/** Singleton {@link Module} instance. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<TrackerService> getImplementation() {
			return TrackerService.class;
		}
	}

}
