/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The {@link HttpClient}s of one owner, which ends them all when it stops.
 *
 * <p>
 * A client keeps a thread of its own, which the JDK ends only after the client is no longer
 * referenced and collected. The code that creates clients for an owner {@link #register(HttpClient)
 * registers} each one, and the owner {@link #close() closes} the registry when it stops: the
 * clients that are still alive end at once, with their running requests.
 * </p>
 *
 * @see HttpClients#close(HttpClient)
 * @see LazyHttpClient
 */
public final class HttpClientRegistry implements AutoCloseable {

	private final Set<HttpClient> _clients;

	private boolean _closed;

	private HttpClientRegistry(Set<HttpClient> clients) {
		_clients = clients;
	}

	/**
	 * Creates a registry that does not keep its clients alive: a client that nobody else uses is
	 * released by the JDK as without the registry.
	 *
	 * <p>
	 * For clients of short-lived users that are created in numbers, e.g. one per request.
	 * </p>
	 */
	public static HttpClientRegistry weak() {
		return new HttpClientRegistry(Collections.newSetFromMap(new WeakHashMap<>()));
	}

	/**
	 * Creates a registry that keeps its clients until it is {@link #close() closed}.
	 *
	 * <p>
	 * For clients whose user is not known to release them, e.g. a library that was handed a builder.
	 * </p>
	 */
	public static HttpClientRegistry strong() {
		return new HttpClientRegistry(Collections.newSetFromMap(new IdentityHashMap<>()));
	}

	/**
	 * Registers a client of the owner.
	 *
	 * <p>
	 * After {@link #close()}, the client is ended at once: the owner has stopped and nobody else
	 * would end it. Requests sent with such a client fail.
	 * </p>
	 *
	 * @param client
	 *        The client to end with the owner.
	 * @return The given client.
	 */
	public HttpClient register(HttpClient client) {
		boolean closed;
		synchronized (this) {
			closed = _closed;
			if (!closed) {
				_clients.add(client);
			}
		}
		if (closed) {
			HttpClients.close(client);
		}
		return client;
	}

	/**
	 * Whether {@link #close()} was called.
	 */
	public synchronized boolean isClosed() {
		return _closed;
	}

	/**
	 * Ends every registered client that is still alive, aborting its running requests. A client
	 * that fails to end does not keep the others from ending.
	 *
	 * @see #register(HttpClient)
	 */
	@Override
	public void close() {
		List<HttpClient> clients;
		synchronized (this) {
			_closed = true;
			clients = new ArrayList<>(_clients);
			_clients.clear();
		}
		RuntimeException problem = null;
		for (HttpClient client : clients) {
			try {
				HttpClients.close(client);
			} catch (RuntimeException ex) {
				if (problem == null) {
					problem = ex;
				} else {
					problem.addSuppressed(ex);
				}
			}
		}
		if (problem != null) {
			throw problem;
		}
	}

}
