/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.trac;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.apache.xmlrpc.XmlRpcException;
import org.apache.xmlrpc.XmlRpcRequest;
import org.apache.xmlrpc.client.XmlRpcClient;
import org.apache.xmlrpc.client.XmlRpcClientException;
import org.apache.xmlrpc.client.XmlRpcHttpClientConfig;
import org.apache.xmlrpc.client.XmlRpcHttpTransport;
import org.apache.xmlrpc.client.XmlRpcHttpTransportException;
import org.apache.xmlrpc.client.XmlRpcTransport;
import org.apache.xmlrpc.client.XmlRpcTransportFactoryImpl;
import org.apache.xmlrpc.common.TypeFactory;
import org.apache.xmlrpc.common.XmlRpcStreamRequestConfig;
import org.apache.xmlrpc.parser.XmlRpcResponseParser;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;

/**
 * Transport of the XML-RPC client of a Trac over {@link HttpClient}, with the credentials of the
 * connection added to every request. The answer of the server, which is not trusted, is read
 * without anything the server could abuse.
 *
 * <p>
 * Apache XML-RPC writes the requests and parses the answers; compared with its default transport:
 * </p>
 * <ul>
 * <li>The credentials are added to each request, so that replaced ones take effect at once; they are
 * never part of the configuration of the client.</li>
 * <li>Redirects are not followed: the credentials go to the URL of the connection only, a redirect
 * is refused with its status.</li>
 * <li>An answer that is no success discards the connections of the client: tracd answers a refused
 * request, e.g. with 401, without reading its body, which would otherwise be read as the start of
 * the next request on the same connection.</li>
 * <li>An answer with a document type declaration is refused, so that no entity of the answer reads
 * a file or a URL.</li>
 * <li>The cause of a fault ({@code faultCause}, a serialized Java exception, an extension of Apache
 * XML-RPC that Trac never sends) is dropped before the parser would deserialize it.</li>
 * </ul>
 */
final class TracTransportFactory extends XmlRpcTransportFactoryImpl {

	/**
	 * Feature of the XML parser refusing a document type declaration.
	 */
	private static final String DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";

	/**
	 * Member of a fault holding a serialized Java exception.
	 */
	private static final String FAULT_CAUSE = "faultCause";

	/**
	 * Headers the {@link HttpClient} sets itself and refuses to be given.
	 */
	private static final Set<String> CLIENT_HEADERS = Set.of("content-length", "connection", "host");

	private static final int FIRST_SUCCESS = 200;

	private static final int LAST_SUCCESS = 299;

	private final HttpClient.Builder _clients;

	private final Consumer<HttpRequest.Builder> _authentication;

	private final Duration _timeout;

	private final AtomicReference<HttpClient> _http = new AtomicReference<>();

	/**
	 * Creates a {@link TracTransportFactory}.
	 *
	 * @param client
	 *        The client using the transports.
	 * @param http
	 *        Creates the clients sending the requests.
	 * @param authentication
	 *        Adds the credentials to a request.
	 * @param timeout
	 *        How long connecting and answering a request may take.
	 */
	TracTransportFactory(XmlRpcClient client, HttpClient.Builder http, Consumer<HttpRequest.Builder> authentication,
			Duration timeout) {
		super(client);
		_clients = http;
		_authentication = authentication;
		_timeout = timeout;
		_http.set(_clients.build());
	}

	/**
	 * Replaces the given client, whose connections may be unusable, by a new one.
	 */
	private void discard(HttpClient used) {
		if (_http.compareAndSet(used, _clients.build())) {
			used.shutdown();
		}
	}

	@Override
	public XmlRpcTransport getTransport() {
		return new Transport(getClient());
	}

	/**
	 * The transport of one request.
	 */
	private final class Transport extends XmlRpcHttpTransport {

		private final Map<String, String> _headers = new LinkedHashMap<>();

		private HttpRequest.Builder _request;

		private InputStream _answer;

		Transport(XmlRpcClient client) {
			super(client, USER_AGENT);
		}

		@Override
		public Object sendRequest(XmlRpcRequest request) throws XmlRpcException {
			XmlRpcHttpClientConfig config = (XmlRpcHttpClientConfig) request.getConfig();
			try {
				_request = HttpRequest.newBuilder(config.getServerURL().toURI()).timeout(_timeout);
			} catch (URISyntaxException ex) {
				throw new XmlRpcClientException("Invalid URL of the server: " + ex.getMessage(), ex);
			}
			return super.sendRequest(request);
		}

		@Override
		protected void setRequestHeader(String header, String value) {
			_headers.put(header, value);
		}

		@Override
		protected void initHttpHeaders(XmlRpcRequest request) throws XmlRpcClientException {
			super.initHttpHeaders(request);
			_authentication.accept(_request);
		}

		@Override
		protected void writeRequest(ReqWriter writer) throws XmlRpcException, IOException, SAXException {
			ByteArrayOutputStream body = new ByteArrayOutputStream();
			writer.write(body);
			for (Map.Entry<String, String> header : _headers.entrySet()) {
				if (!CLIENT_HEADERS.contains(header.getKey().toLowerCase(Locale.ROOT))) {
					_request.setHeader(header.getKey(), header.getValue());
				}
			}
			_request.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
			HttpClient http = _http.get();
			HttpResponse<InputStream> response;
			try {
				response = http.send(_request.build(), HttpResponse.BodyHandlers.ofInputStream());
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new IOException("Interrupted while waiting for the server.", ex);
			}
			int status = response.statusCode();
			if (status < FIRST_SUCCESS || status > LAST_SUCCESS) {
				response.body().close();
				discard(http);
				throw new XmlRpcHttpTransportException(status, "HTTP " + status);
			}
			_answer = response.body();
		}

		@Override
		protected InputStream getInputStream() throws XmlRpcException {
			return _answer;
		}

		@Override
		protected boolean isResponseGzipCompressed(XmlRpcStreamRequestConfig config) {
			return false;
		}

		@Override
		protected void close() throws XmlRpcClientException {
			if (_answer != null) {
				try {
					_answer.close();
				} catch (IOException ex) {
					throw new XmlRpcClientException("Failed to close the answer of the server.", ex);
				}
			}
		}

		@Override
		protected XMLReader newXMLReader() throws XmlRpcException {
			XMLReader reader = super.newXMLReader();
			try {
				reader.setFeature(DISALLOW_DOCTYPE, true);
			} catch (SAXException ex) {
				throw new XmlRpcException("The XML parser cannot refuse document type declarations.", ex);
			}
			return reader;
		}

		@Override
		protected Object readResponse(XmlRpcStreamRequestConfig config, InputStream stream) throws XmlRpcException {
			XMLReader reader = newXMLReader();
			ResponseParser parser = new ResponseParser(config, getClient().getTypeFactory());
			try {
				reader.setContentHandler(parser);
				reader.parse(new InputSource(stream));
			} catch (SAXException ex) {
				throw new XmlRpcClientException("Failed to parse the answer of the server: " + ex.getMessage(), ex);
			} catch (IOException ex) {
				throw new XmlRpcClientException("Failed to read the answer of the server: " + ex.getMessage(), ex);
			}
			if (parser.isSuccess()) {
				return parser.getResult();
			}
			throw new XmlRpcException(parser.getErrorCode(), parser.getErrorMessage());
		}
	}

	/**
	 * {@link XmlRpcResponseParser} dropping the cause of a fault before it is deserialized.
	 */
	private static final class ResponseParser extends XmlRpcResponseParser {

		ResponseParser(XmlRpcStreamRequestConfig config, TypeFactory types) {
			super(config, types);
		}

		@Override
		protected void addResult(Object result) throws SAXException {
			if (!isSuccess() && result instanceof Map<?, ?> fault && fault.containsKey(FAULT_CAUSE)) {
				Map<Object, Object> safe = new HashMap<>(fault);
				safe.remove(FAULT_CAUSE);
				super.addResult(safe);
				return;
			}
			super.addResult(result);
		}
	}

}
