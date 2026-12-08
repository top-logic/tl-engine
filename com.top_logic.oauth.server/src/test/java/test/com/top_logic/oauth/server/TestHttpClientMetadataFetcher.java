/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.oauth.server;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.BasicTestSetup;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import com.nimbusds.oauth2.sdk.OAuth2Error;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.oauth.server.HttpClientMetadataFetcher;
import com.top_logic.oauth.server.I18NConstants;
import com.top_logic.oauth.server.OAuthException;

/**
 * Test of the reasons the {@link HttpClientMetadataFetcher} gives when a client ID metadata
 * document cannot be retrieved, against an HTTP server on the loopback interface.
 *
 * <p>
 * The fetcher itself takes any URL; the requirement of an <code>https</code> URL is checked by the
 * {@link com.top_logic.oauth.server.OAuthAuthorizationServer} before it asks the fetcher, so a
 * plain <code>http</code> server suffices here.
 * </p>
 */
public class TestHttpClientMetadataFetcher extends TestCase {

	/** The time limit of the fetcher in milliseconds. */
	private static final long TIMEOUT = 500;

	/** The size limit of the fetcher in bytes. */
	private static final int MAX_SIZE = 100;

	/** The path the test server answers on. */
	private static final String DOCUMENT_PATH = "/client.json";

	/** A valid document. */
	private static final String DOCUMENT = "{\"client_id\": \"x\"}";

	private HttpServer _server;

	private ExecutorService _executor;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		_executor = Executors.newCachedThreadPool();
		_server.setExecutor(_executor);
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		_executor.shutdownNow();
		_server = null;
		_executor = null;
		super.tearDown();
	}

	/**
	 * A document answered with <code>200</code> within the limits is returned as it is.
	 */
	public void testFetch() throws Exception {
		serve(exchange -> send(exchange, 200, DOCUMENT));

		assertEquals(DOCUMENT, fetcher().fetch(documentUrl()));
	}

	/**
	 * A status other than <code>200</code> is the reason, with the status.
	 */
	public void testNotFound() throws Exception {
		serve(exchange -> {
			exchange.sendResponseHeaders(404, -1);
			exchange.close();
		});

		ResKey reason = assertRefused();
		assertEquals(I18NConstants.ERROR_CLIENT_METADATA_STATUS__URL_STATUS.fill(documentUrl().toString(),
			Integer.valueOf(404)), reason);
	}

	/**
	 * A document larger than the size limit is refused.
	 */
	public void testTooLarge() throws Exception {
		serve(exchange -> send(exchange, 200, "x".repeat(MAX_SIZE + 1)));

		ResKey reason = assertRefused();
		assertEquals(I18NConstants.ERROR_CLIENT_METADATA_TOO_LARGE__URL_MAX.fill(documentUrl().toString(),
			Integer.valueOf(MAX_SIZE)), reason);
	}

	/**
	 * A document whose body still arrives when the time limit has passed is abandoned.
	 */
	public void testTimeout() throws Exception {
		serve(exchange -> {
			exchange.sendResponseHeaders(200, 0);
			try (OutputStream out = exchange.getResponseBody()) {
				// Each part arrives within the read timeout, all of them not within the time limit.
				for (int n = 0; n < 4; n++) {
					out.write('{');
					out.flush();
					sleep(TIMEOUT * 3 / 5);
				}
			}
		});

		ResKey reason = assertRefused();
		assertEquals(I18NConstants.ERROR_CLIENT_METADATA_TIMEOUT__URL.fill(documentUrl().toString()), reason);
	}

	/**
	 * A server that does not answer within the time limit makes the document unreachable.
	 */
	public void testNoAnswer() throws Exception {
		serve(exchange -> {
			sleep(TIMEOUT * 3);
			send(exchange, 200, DOCUMENT);
		});

		ResKey reason = assertRefused();
		assertEquals(I18NConstants.ERROR_CLIENT_METADATA_UNREACHABLE__URL_PROBLEM.fill("", "").getKey(),
			reason.getKey());
		assertEquals(documentUrl().toString(), reason.arguments()[0]);
	}

	/**
	 * Without {@link HttpClientMetadataFetcher.Config#getAllowPrivateNetwork()}, a document on the
	 * loopback interface is not fetched.
	 */
	public void testPrivateHost() throws Exception {
		serve(exchange -> send(exchange, 200, DOCUMENT));

		try {
			fetcher(false).fetch(documentUrl());
			fail("A document on the loopback interface must not be fetched.");
		} catch (OAuthException ex) {
			assertEquals(I18NConstants.ERROR_CLIENT_METADATA_PRIVATE_HOST__URL.fill(documentUrl().toString()),
				ex.getErrorKey());
		}
	}

	private ResKey assertRefused() throws Exception {
		try {
			fetcher().fetch(documentUrl());
		} catch (OAuthException ex) {
			assertEquals(ex.description(), OAuth2Error.INVALID_CLIENT.getCode(), ex.getError().getCode());
			return ex.getErrorKey();
		}
		fail("The document must not be accepted.");
		return null;
	}

	private void serve(HttpHandler handler) {
		_server.createContext(DOCUMENT_PATH, handler);
	}

	private URI documentUrl() {
		InetSocketAddress address = _server.getAddress();
		return URI.create("http://" + address.getAddress().getHostAddress() + ':' + address.getPort() + DOCUMENT_PATH);
	}

	private static HttpClientMetadataFetcher fetcher() {
		return fetcher(true);
	}

	private static HttpClientMetadataFetcher fetcher(boolean allowPrivateNetwork) {
		HttpClientMetadataFetcher.Config<?> config =
			TypedConfiguration.newConfigItem(HttpClientMetadataFetcher.Config.class);
		update(config, HttpClientMetadataFetcher.Config.TIMEOUT, Long.valueOf(TIMEOUT));
		update(config, HttpClientMetadataFetcher.Config.MAX_SIZE, Integer.valueOf(MAX_SIZE));
		update(config, HttpClientMetadataFetcher.Config.ALLOW_PRIVATE_NETWORK, Boolean.valueOf(allowPrivateNetwork));
		return (HttpClientMetadataFetcher) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(config);
	}

	private static void update(HttpClientMetadataFetcher.Config<?> config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	private static void send(HttpExchange exchange, int status, String body)
			throws IOException {
		byte[] content = body.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(status, content.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(content);
		}
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(TestHttpClientMetadataFetcher.class);
	}

}
