/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.azure;

import java.time.Duration;

import com.azure.core.http.HttpClient;
import com.azure.core.http.jdk.httpclient.JdkHttpClientBuilder;
import com.azure.core.http.jdk.httpclient.JdkHttpClientProvider;
import com.azure.core.util.Configuration;
import com.azure.core.util.HttpClientOptions;
import com.azure.core.util.SharedExecutorService;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.credential.HttpClientRegistry;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.credential.TrackingHttpClientBuilder;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.AuthenticationCategory;

import reactor.core.scheduler.Schedulers;

/**
 * Owner of everything the Azure SDK starts for the Azure SDK clients of this module.
 *
 * <p>
 * The service builds the JDK HTTP client of each Azure SDK client and remembers it. Its shutdown
 * closes these clients, ends the shared schedulers of Project Reactor, which the Azure SDK runs
 * asynchronous requests on, and resets the {@link SharedExecutorService} of the Azure SDK, which
 * ends its threads and removes its JVM shutdown hook. Nothing of it keeps the class loader of a
 * stopped application.
 * </p>
 *
 * <p>
 * The service is an {@link BasicRuntimeModule#getExtendedService() extension} of the
 * {@link SecretStoreService}: it starts directly after the secret storage and before every service
 * depending on the secret storage. A service that reads a secret from Azure in its own start
 * therefore finds this service running. A request to Azure while this service is not running is
 * refused with an error.
 * </p>
 *
 * <p>
 * When the Azure configuration property
 * {@link Configuration#PROPERTY_AZURE_HTTP_CLIENT_IMPLEMENTATION} selects a
 * {@link com.azure.core.http.HttpClientProvider} other than the JDK HTTP client, the clients come
 * from that provider. Such a client belongs to its provider: the {@link HttpClient} of the Azure
 * SDK cannot be closed, the provider manages what it holds by itself.
 * </p>
 *
 * @see I18NConstants#ERROR_AZURE_RUNTIME_NOT_RUNNING
 */
@Label("Azure runtime")
@ServiceCategory.Of(AuthenticationCategory.class)
public class AzureRuntime extends ConfiguredManagedClass<AzureRuntime.Config<?>> {

	/**
	 * Configuration of {@link AzureRuntime}.
	 */
	public interface Config<I extends AzureRuntime> extends ConfiguredManagedClass.Config<I> {
		// No properties.
	}

	/**
	 * The JDK HTTP clients of the Azure SDK clients. An Azure SDK client that is no longer used
	 * releases its HTTP client, which is not kept here.
	 */
	private final HttpClientRegistry _clients = HttpClientRegistry.weak();

	/**
	 * Creates a {@link AzureRuntime} from configuration.
	 */
	public AzureRuntime(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	/**
	 * The running {@link AzureRuntime}.
	 *
	 * @throws I18NRuntimeException
	 *         With {@link I18NConstants#ERROR_AZURE_RUNTIME_NOT_RUNNING}, if the service is not
	 *         running.
	 */
	public static AzureRuntime running() {
		Module module = Module.INSTANCE;
		if (module.isActive()) {
			try {
				return module.getImplementationInstance();
			} catch (IllegalStateException ex) {
				// Stopped in the meantime.
			}
		}
		throw notRunning();
	}

	private static I18NRuntimeException notRunning() {
		return new I18NRuntimeException(I18NConstants.ERROR_AZURE_RUNTIME_NOT_RUNNING);
	}

	/**
	 * Creates the {@link HttpClient} of an Azure SDK client for the given connection options.
	 *
	 * @param config
	 *        The connection options.
	 * @return A new client. It is closed with the shutdown of this service, unless it comes from a
	 *         selected {@link com.azure.core.http.HttpClientProvider}.
	 *
	 * @throws I18NRuntimeException
	 *         With {@link I18NConstants#ERROR_AZURE_RUNTIME_NOT_RUNNING}, if this service has been
	 *         shut down.
	 */
	public HttpClient createHttpClient(AzureRestConfig config) {
		if (_clients.isClosed()) {
			throw notRunning();
		}
		HttpClientOptions options = new HttpClientOptions()
			.setConnectTimeout(Duration.ofMillis(config.getConnectTimeout()))
			.setResponseTimeout(Duration.ofMillis(config.getRequestTimeout()))
			.setReadTimeout(Duration.ofMillis(config.getRequestTimeout()));
		if (isProviderSelected()) {
			return HttpClient.createDefault(options);
		}
		java.net.http.HttpClient.Builder builder =
			new TrackingHttpClientBuilder(java.net.http.HttpClient.newBuilder(), _clients);
		HttpClient client = new JdkHttpClientBuilder(builder)
			.proxy(options.getProxyOptions())
			.configuration(options.getConfiguration())
			.connectionTimeout(options.getConnectTimeout())
			.writeTimeout(options.getWriteTimeout())
			.responseTimeout(options.getResponseTimeout())
			.readTimeout(options.getReadTimeout())
			.build();
		return decorate(client);
	}

	/**
	 * Whether the Azure configuration selects a {@link com.azure.core.http.HttpClientProvider}
	 * other than the JDK HTTP client.
	 */
	private static boolean isProviderSelected() {
		String selected =
			Configuration.getGlobalConfiguration().get(Configuration.PROPERTY_AZURE_HTTP_CLIENT_IMPLEMENTATION);
		return !StringServices.isEmpty(selected) && !JdkHttpClientProvider.class.getName().equals(selected);
	}

	/**
	 * Hook for a subclass adding behavior to the requests of the clients this service builds, e.g.
	 * recording them.
	 *
	 * @param client
	 *        The client sending requests with a JDK HTTP client of this service.
	 * @return The client handed to the Azure SDK client.
	 */
	protected HttpClient decorate(HttpClient client) {
		return client;
	}

	@Override
	protected void shutDown() {
		try {
			_clients.close();
		} finally {
			try {
				Schedulers.shutdownNow();
			} finally {
				try {
					SharedExecutorService.getInstance().reset();
				} finally {
					super.shutDown();
				}
			}
		}
	}

	/**
	 * Module for {@link AzureRuntime}.
	 */
	public static final class Module extends TypedRuntimeModule<AzureRuntime> {

		/** Singleton. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton.
		}

		@Override
		public Class<AzureRuntime> getImplementation() {
			return AzureRuntime.class;
		}

		@Override
		public Class<? extends BasicRuntimeModule<?>> getExtendedService() {
			return SecretStoreService.Module.class;
		}
	}

}
