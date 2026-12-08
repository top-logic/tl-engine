/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.InetAddress;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.Executor;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

/**
 * An {@link java.net.http.HttpClient.Builder} that remembers the clients it builds, so that its
 * creator can end them.
 *
 * <p>
 * For a library that takes a builder, builds its client itself and never closes it: the code
 * handing the builder to the library stays the owner of the client and {@link #close() closes} it
 * when the library object is no longer used.
 * </p>
 */
public final class TrackingHttpClientBuilder implements HttpClient.Builder, AutoCloseable {

	private final HttpClient.Builder _builder;

	private final HttpClientRegistry _clients;

	/**
	 * Creates a {@link TrackingHttpClientBuilder} with the default settings of
	 * {@link HttpClient#newBuilder()}.
	 */
	public TrackingHttpClientBuilder() {
		this(HttpClient.newBuilder());
	}

	/**
	 * Creates a {@link TrackingHttpClientBuilder} keeping the clients it builds: the library that
	 * built them is not known to release them.
	 *
	 * @param builder
	 *        The builder that takes the settings and builds the clients.
	 */
	public TrackingHttpClientBuilder(HttpClient.Builder builder) {
		this(builder, HttpClientRegistry.strong());
	}

	/**
	 * Creates a {@link TrackingHttpClientBuilder} adding the clients it builds to the given
	 * registry.
	 *
	 * @param builder
	 *        The builder that takes the settings and builds the clients.
	 * @param clients
	 *        The registry of the owner of the clients. {@link #close()} closes it.
	 */
	public TrackingHttpClientBuilder(HttpClient.Builder builder, HttpClientRegistry clients) {
		_builder = builder;
		_clients = clients;
	}

	/**
	 * Ends every client built so far, aborting its running requests. A client built afterwards is
	 * ended at once.
	 */
	@Override
	public void close() {
		_clients.close();
	}

	@Override
	public HttpClient build() {
		return _clients.register(_builder.build());
	}

	@Override
	public HttpClient.Builder cookieHandler(CookieHandler cookieHandler) {
		_builder.cookieHandler(cookieHandler);
		return this;
	}

	@Override
	public HttpClient.Builder connectTimeout(Duration duration) {
		_builder.connectTimeout(duration);
		return this;
	}

	@Override
	public HttpClient.Builder sslContext(SSLContext sslContext) {
		_builder.sslContext(sslContext);
		return this;
	}

	@Override
	public HttpClient.Builder sslParameters(SSLParameters sslParameters) {
		_builder.sslParameters(sslParameters);
		return this;
	}

	@Override
	public HttpClient.Builder executor(Executor executor) {
		_builder.executor(executor);
		return this;
	}

	@Override
	public HttpClient.Builder followRedirects(HttpClient.Redirect policy) {
		_builder.followRedirects(policy);
		return this;
	}

	@Override
	public HttpClient.Builder version(HttpClient.Version version) {
		_builder.version(version);
		return this;
	}

	@Override
	public HttpClient.Builder priority(int priority) {
		_builder.priority(priority);
		return this;
	}

	@Override
	public HttpClient.Builder proxy(ProxySelector proxySelector) {
		_builder.proxy(proxySelector);
		return this;
	}

	@Override
	public HttpClient.Builder authenticator(Authenticator authenticator) {
		_builder.authenticator(authenticator);
		return this;
	}

	@Override
	public HttpClient.Builder localAddress(InetAddress localAddress) {
		_builder.localAddress(localAddress);
		return this;
	}

}
