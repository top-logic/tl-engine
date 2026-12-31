/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.net.ssl.SSLContext;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.service.signin.SignIn;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.customizer.McpHttpClientTransportAuthorizationErrorHandler;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.modern.client.transport.HttpClientMcpTransport;
import io.modelcontextprotocol.modern.client.transport.McpHttpAuthorizationErrorHandler;
import io.modelcontextprotocol.modern.client.transport.McpHttpRequestCustomizer;
import io.modelcontextprotocol.spec.McpClientTransport;

/**
 * {@link McpTransportConfig} creating an MCP HTTP transport (Streamable HTTP).
 *
 * <p>
 * The MCP server runs as an external HTTP service. Each call of the client is authenticated by the
 * configured {@link Config#getCredentials() credentials} at the moment it is made, e.g. with a bearer
 * token read from an environment variable:
 * </p>
 *
 * <pre>
 * &lt;transport class="com.top_logic.ai.core.mcp.HttpMcpTransport" url="https://mcp.example.com/mcp"&gt;
 *   &lt;credentials class="com.top_logic.basic.credential.HeaderCredentials" scheme="Bearer"&gt;
 *     &lt;secret name="MY_MCP_TOKEN"/&gt;
 *   &lt;/credentials&gt;
 * &lt;/transport&gt;
 * </pre>
 *
 * <p>
 * When the server rejects the credentials (HTTP 401), they are invalidated and the call is sent
 * once more with fresh ones.
 * </p>
 *
 * <p>
 * Without credentials, the server runs in the context of the person: the {@link Config#getSignIn()
 * sign-in} decides whether and how each person signs in at the server, and each request carries the
 * sign-in of the person the agent works for.
 * </p>
 */
@InApp
public class HttpMcpTransport implements McpTransportConfig {

	/**
	 * Configuration for {@link HttpMcpTransport}.
	 */
	@DisplayOrder({ Config.URL, Config.SIGN_IN, Config.CREDENTIALS })
	public interface Config extends PolymorphicConfiguration<HttpMcpTransport>, ClientTLSConfig {

		/** Configuration property name for {@link #getUrl()}. */
		String URL = "url";

		/** Configuration property name for {@link #getHeaders()}. */
		String HEADERS = "headers";

		/** Configuration property name for {@link #getCredentials()}. */
		String CREDENTIALS = "credentials";

		/** Configuration property name for {@link #getSignIn()}. */
		String SIGN_IN = "sign-in";

		/**
		 * The full address of the MCP server endpoint (e.g., {@code "https://mcp.example.com/mcp"}).
		 *
		 * <p>
		 * It must be an absolute http or https URL with a host. The client uses the path and the
		 * query of this URL as given, e.g. {@code "https://host/app/mcp"} for the MCP endpoint of
		 * an application with the context path {@code /app}. A URL without a path addresses the
		 * root path {@code /}.
		 * </p>
		 */
		@Name(URL)
		@Mandatory
		String getUrl();

		/**
		 * Static HTTP headers sent with every request.
		 *
		 * <p>
		 * Each entry is a header name and the value to send under it, e.g. a routing header the
		 * server expects in addition to the credentials.
		 * </p>
		 */
		@Name(HEADERS)
		@Hidden
		@Key(NamedValueConfig.NAME_ATTRIBUTE)
		@EntryTag("entry")
		Map<String, NamedValueConfig> getHeaders();

		/**
		 * How the requests to the MCP server are authenticated.
		 *
		 * <p>
		 * E.g. a bearer token from an environment variable or a file, or an access token from an
		 * OAuth2 authorization server. With them, the server is used with the account of the
		 * application for all persons, and the {@link #getSignIn() sign-in} does not apply.
		 * </p>
		 */
		@Name(CREDENTIALS)
		@Nullable
		PolymorphicConfiguration<? extends CredentialProvider> getCredentials();

		/**
		 * How each person signs in at the MCP server.
		 *
		 * <p>
		 * The server sees the account of the person at the service, not one account of the
		 * application: each request carries the sign-in of the person the agent works for. The
		 * application connects to the server only when a person needs it. Not used with
		 * {@link #getCredentials() credentials}.
		 * </p>
		 *
		 * <p>
		 * By default the application asks the server which sign-in it expects, also none, see
		 * {@link AutomaticSignIn}.
		 * </p>
		 */
		@Name(SIGN_IN)
		@NonNullable
		@ImplementationClassDefault(AutomaticSignIn.class)
		@ItemDefault(AutomaticSignIn.class)
		PolymorphicConfiguration<? extends SignIn<?>> getSignIn();

		/**
		 * Set only in the configuration file: the default TLS settings of the JVM fit nearly every
		 * server.
		 */
		@Override
		@Name(TLS)
		@Label("Client TLS")
		@Hidden
		PolymorphicConfiguration<? extends ClientTLS> getTls();

	}

	private final String _url;

	private final Map<String, NamedValueConfig> _headers;

	private final CredentialProvider _credentials;

	/**
	 * The {@link Config#getSignIn() sign-in}, <code>null</code> for a server used with the
	 * {@link Config#getCredentials() credentials} for all persons.
	 */
	private final SignIn<?> _signIn;

	/**
	 * The TLS context of the {@link Config#getTls() client TLS}, <code>null</code> for the default
	 * TLS settings of the JVM.
	 */
	private final SSLContext _sslContext;

	/**
	 * Creates a new {@link HttpMcpTransport} from configuration.
	 */
	@CalledByReflection
	public HttpMcpTransport(InstantiationContext context, Config config) {
		_url = checkUrl(config.getUrl());
		_headers = config.getHeaders();
		_credentials = CredentialProvider.create(context, _url, config.getCredentials(), null, null, null);
		_signIn = isUserContext(config) ? context.getInstance(config.getSignIn()) : null;
		ClientTLS tls = context.getInstance(config.getTls());
		_sslContext = tls == null ? null : tls.getSSLContext();
	}

	/**
	 * Whether a server with the given configuration runs in the context of the person: it has no
	 * {@link Config#getCredentials() credentials} of the application.
	 */
	static boolean isUserContext(Config config) {
		return config.getCredentials() == null && config.getSignIn() != null;
	}

	/**
	 * The given URL, if the transport can send requests to it.
	 *
	 * <p>
	 * The library of the transport accepts a URL without a host (e.g. {@code "localhost:8080/mcp"}
	 * or {@code "http:///mcp"}) when the transport is built, and fails with a
	 * {@link NullPointerException} when it sends the first request.
	 * </p>
	 */
	private static String checkUrl(String url) {
		if (url == null || !isHttpUrl(url)) {
			throw new ConfigurationError(I18NConstants.ERROR_INVALID_URL__URL.fill(url));
		}
		return url;
	}

	private static boolean isHttpUrl(String url) {
		URI uri;
		try {
			uri = new URI(url);
		} catch (URISyntaxException ex) {
			return false;
		}
		String scheme = uri.getScheme();
		return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) && uri.getHost() != null;
	}

	/**
	 * What a {@link McpTransportConfig.Connection} that sends credentials tells its transport about
	 * them.
	 */
	interface CredentialState extends Connection {

		/**
		 * The credential headers of a request that the library sends by itself, on the thread of
		 * the library: the headers of the last call that succeeded, or for a server in the context
		 * of a person the current sign-in of that person.
		 */
		CredentialHeaders ownRequestHeaders();

		/**
		 * Called when the server rejects the credential headers of a request (HTTP 401).
		 */
		void credentialsRejected();

	}

	/**
	 * Creates the transport of one connection.
	 *
	 * <p>
	 * A request carries the credentials of the {@link McpTransportContext} of its call. A request
	 * that the library sends by itself gets the headers of
	 * {@link CredentialState#ownRequestHeaders()}, if the connection is a {@link CredentialState}, and
	 * none otherwise. The library does not close the HTTP client of the transport: the client is
	 * built with {@link Connection#httpClientBuilder()}, so the connection ends it.
	 * </p>
	 */
	@Override
	public McpClientTransport createTransport(Connection connection) {
		return HttpClientStreamableHttpTransport.builder(_url)
			// The protocol version the library sets on the builder it creates by default.
			.clientBuilder(connection.httpClientBuilder().version(HttpClient.Version.HTTP_1_1))
			// Without an endpoint, the library resolves its default endpoint "/mcp" against the
			// URL, which replaces the path and the query of the URL.
			.endpoint(_url)
			.customizeClient(this::configureClient)
			.addHttpRequestCustomizer((request, method, uri, body, context) -> {
				staticHeaders().forEach(request::header);
				// The stream of server messages (GET) carries the context of the initialize of its
				// session: the library opens it once, right after the server accepted this
				// initialize.
				credentialsOf(context, connection).addTo(RequestAuthentication.of(request));
			})
			.authorizationErrorHandler(McpHttpClientTransportAuthorizationErrorHandler.fromSync(
				(request, response, context) -> refused(response.statusCode(), connection)))
			.build();
	}

	/**
	 * Creates the transport of one connection to a server without sessions, whose requests carry
	 * the same headers as those of {@link #createTransport(McpTransportConfig.Connection)}.
	 */
	@Override
	public io.modelcontextprotocol.modern.client.transport.McpClientTransport createStatelessTransport(
			Connection connection) {
		return HttpClientMcpTransport.builder(_url)
			.clientBuilder(connection.httpClientBuilder().version(HttpClient.Version.HTTP_1_1))
			.customizeClient(this::configureClient)
			.requestCustomizer(McpHttpRequestCustomizer.fromSync((request, headers, context) -> {
				staticHeaders().forEach(headers::add);
				credentialsOf(context, connection).values().forEach(headers::set);
			}))
			.authorizationErrorHandler(McpHttpAuthorizationErrorHandler.fromSync(
				(request, response, context) -> refused(response.statusCode(), connection)))
			.build();
	}

	/** The {@link Config#getHeaders() headers} of every request, by name. */
	private Map<String, String> staticHeaders() {
		Map<String, String> result = new LinkedHashMap<>();
		if (_headers != null) {
			for (NamedValueConfig entry : _headers.values()) {
				result.put(entry.getName(), entry.getValue());
			}
		}
		return result;
	}

	/**
	 * The credential headers of a request with the given context.
	 */
	private static CredentialHeaders credentialsOf(McpTransportContext context, Connection connection) {
		if (context.get(CredentialHeaders.KEY) instanceof CredentialHeaders resolved) {
			return resolved;
		}
		// A request that the library sends by itself has no caller, e.g. the new initialize after the
		// server forgot the session, or the tools/list after the server said that its tools changed.
		// It gets the headers of the connection, so callers with different credentials must not share
		// a connection.
		return connection instanceof CredentialState state ? state.ownRequestHeaders() : CredentialHeaders.NONE;
	}

	/**
	 * Tells the connection that the server refused a request.
	 *
	 * @return Whether the library repeats the request: never, because it would send the same headers
	 *         again. Fresh headers come only from the credential provider on the thread of a caller,
	 *         and the next caller invalidates the credentials first.
	 */
	private static boolean refused(int status, Connection connection) {
		if (status == HttpURLConnection.HTTP_UNAUTHORIZED && connection instanceof CredentialState state) {
			// Cached credentials (an access token) may have expired or been revoked.
			state.credentialsRejected();
		}
		return false;
	}

	private void configureClient(HttpClient.Builder builder) {
		if (_sslContext != null) {
			builder.sslContext(_sslContext);
		}
	}

	/**
	 * The {@link Config#getCredentials() credentials}, which the {@link McpClientConnection} calls on
	 * the thread of its caller.
	 */
	CredentialProvider credentials() {
		return _credentials;
	}

	/**
	 * The {@link Config#getUrl() address} of the MCP server endpoint.
	 */
	String url() {
		return _url;
	}

	/**
	 * Asks the server which sign-in it expects, with a request without credentials.
	 *
	 * @throws IOException
	 *         If the server cannot be reached.
	 */
	McpAuthorizationDiscovery.Result discoverAuthorization() throws IOException {
		HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(McpAuthorizationDiscovery.TIMEOUT);
		configureClient(builder);
		try (HttpClient client = builder.build()) {
			return McpAuthorizationDiscovery.discover(client, URI.create(_url), staticHeaders());
		}
	}

	/**
	 * The {@link Config#getSignIn() sign-in} of each person, <code>null</code> for a server for all
	 * persons.
	 */
	SignIn<?> signIn() {
		return _signIn;
	}

	/**
	 * The headers that the {@link Config#getCredentials() credentials} set for one call, resolved on
	 * the thread of the caller.
	 *
	 * <p>
	 * The transport itself never calls the credential provider: it runs inside the wait that a stop
	 * of the run ends, and on threads of the MCP library. A credential provider may read the
	 * knowledge base, which such a wait must not touch, and it may take the person from the thread,
	 * which a thread of the library does not have. The {@link McpClientConnection} calls the
	 * provider on the thread of its caller and gives these headers to the transport in the
	 * {@link McpTransportContext} of the call.
	 * </p>
	 *
	 * @param values
	 *        The header values by header name.
	 */
	record CredentialHeaders(Map<String, String> values) {

		/** The key of the headers in the {@link McpTransportContext} of a call. */
		static final String KEY = CredentialHeaders.class.getName();

		/** No headers, before a call succeeded. */
		static final CredentialHeaders NONE = new CredentialHeaders(Map.of());

		/** Copies the given values, which the caller may change later. */
		CredentialHeaders {
			values = Map.copyOf(values);
		}

		/**
		 * The {@link McpTransportContext} that gives these headers to the transport.
		 */
		McpTransportContext context() {
			return McpTransportContext.create(Map.of(KEY, this));
		}

		void addTo(RequestAuthentication request) {
			values.forEach(request::setHeader);
		}

		/**
		 * The header names only: the values are secrets.
		 */
		@Override
		public String toString() {
			return "CredentialHeaders" + values.keySet();
		}
	}

}
