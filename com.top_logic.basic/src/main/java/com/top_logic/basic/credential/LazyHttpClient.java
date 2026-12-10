/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.io.IOException;
import java.net.http.HttpClient;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * An {@link HttpClient} that is created with the first request of its owner and ended when the
 * owner is {@link #close() closed}.
 *
 * <p>
 * A client keeps a thread of its own from its creation on. An object that is created from
 * configuration may be discarded before anybody could close it, e.g. when a later part of the
 * configuration is refused. Such an object holds a {@link LazyHttpClient}: without a request, there
 * is no client and nothing to end.
 * </p>
 *
 * @see HttpClientRegistry
 */
public final class LazyHttpClient implements AutoCloseable {

	private final Supplier<? extends HttpClient> _factory;

	private HttpClient _client;

	private boolean _closed;

	/**
	 * Creates a {@link LazyHttpClient}.
	 *
	 * @param factory
	 *        Creates the client, called at most once.
	 */
	public LazyHttpClient(Supplier<? extends HttpClient> factory) {
		_factory = Objects.requireNonNull(factory);
	}

	/**
	 * The client, created with the first call.
	 *
	 * @throws IOException
	 *         After {@link #close()}: a request of a closed owner fails like a request sent with a
	 *         closed client.
	 */
	public synchronized HttpClient get() throws IOException {
		if (_closed) {
			throw new IOException("The HTTP client is closed, its owner sends no more requests.");
		}
		if (_client == null) {
			_client = Objects.requireNonNull(_factory.get());
		}
		return _client;
	}

	/**
	 * Ends the client if one was created, aborting its running requests. Afterwards, {@link #get()}
	 * fails.
	 */
	@Override
	public void close() {
		HttpClient client;
		synchronized (this) {
			_closed = true;
			client = _client;
			_client = null;
		}
		HttpClients.close(client);
	}

}
