/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.junit;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.ai.core.provider.AbstractStreamingProvider;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.basic.credential.HttpClientRegistry;
import com.top_logic.basic.thread.LiveThreads;

/**
 * What a test has opened and must close when it ends, e.g. a provider, a search engine or an HTTP
 * client with threads of its own.
 *
 * <p>
 * A test wraps the creation in {@link #closeAfterTest(AutoCloseable)} and calls {@link #closeAll()}
 * in its <code>tearDown()</code>. This way, no thread of a test outlives it and disturbs a test that
 * checks which threads a component leaves behind, see {@link LiveThreads}.
 * </p>
 */
public final class TestResources {

	private static final List<AutoCloseable> OPEN = new ArrayList<>();

	private TestResources() {
		// Static utility.
	}

	/**
	 * Remembers the given resource for {@link #closeAll()}.
	 *
	 * @return The given resource, for chaining.
	 */
	public static <T extends AutoCloseable> T closeAfterTest(T resource) {
		synchronized (OPEN) {
			OPEN.add(resource);
		}
		return resource;
	}

	/**
	 * Remembers the HTTP client of the given provider for {@link #closeAll()}.
	 *
	 * @return The given provider, for chaining.
	 */
	public static <P extends LLMProvider> P closeAfterTest(P provider) {
		if (provider instanceof AbstractStreamingProvider streaming) {
			HttpClientRegistry clients = HttpClientRegistry.strong();
			streaming.ownedBy(clients);
			closeAfterTest(clients);
		}
		return provider;
	}

	/**
	 * Closes everything given to {@link #closeAfterTest(AutoCloseable)} since the last call, the
	 * last opened first.
	 *
	 * @throws Exception
	 *         The first failure of a close, after all resources were closed.
	 */
	public static void closeAll() throws Exception {
		List<AutoCloseable> open;
		synchronized (OPEN) {
			open = new ArrayList<>(OPEN);
			OPEN.clear();
		}
		Exception failure = null;
		for (int n = open.size() - 1; n >= 0; n--) {
			try {
				open.get(n).close();
			} catch (Exception ex) {
				if (failure == null) {
					failure = ex;
				} else {
					failure.addSuppressed(ex);
				}
			}
		}
		if (failure != null) {
			throw failure;
		}
	}

}
