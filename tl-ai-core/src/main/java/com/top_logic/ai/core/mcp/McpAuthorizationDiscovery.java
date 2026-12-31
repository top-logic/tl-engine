/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.util.JSONObjectUtils;

import com.top_logic.basic.Logger;

import io.modelcontextprotocol.modern.McpHttp;
import io.modelcontextprotocol.modern.McpSchema;
import com.top_logic.basic.StringServices;

/**
 * What an MCP server says about the sign-in it expects, read from its answer to a request without
 * credentials (MCP authorization, RFC 9728).
 *
 * <p>
 * A server that wants an OAuth access token answers <code>401</code> with a challenge
 * <code>WWW-Authenticate: Bearer resource_metadata="..."</code>. The metadata of the protected
 * resource name its authorization server and the scopes it knows. A server that names no metadata
 * in its challenge may still publish them at the address of RFC 9728 below its host.
 * </p>
 */
final class McpAuthorizationDiscovery {

	/** The parameter of the challenge naming the metadata of the protected resource. */
	static final String RESOURCE_METADATA = "resource_metadata";

	/** The parameter of the challenge naming the scope the server asks for. */
	static final String SCOPE = "scope";

	/** The path below the host of the metadata of a protected resource (RFC 9728 §3.1). */
	static final String WELL_KNOWN = "/.well-known/oauth-protected-resource";

	/** How long a request of the discovery waits for the server. */
	static final Duration TIMEOUT = Duration.ofSeconds(10);

	/** The first request of the revisions up to 2025-11-25. */
	private static final String INITIALIZE = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{"
		+ "\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},"
		+ "\"clientInfo\":{\"name\":\"TopLogic\",\"version\":\"1\"}}}";

	/** The request of the revision 2026-07-28 that asks a server what it offers. */
	private static final String DISCOVER = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\""
		+ McpSchema.METHOD_SERVER_DISCOVER + "\",\"params\":{\"_meta\":{"
		+ "\"" + McpSchema.MetaKeys.PROTOCOL_VERSION + "\":\"" + McpSchema.LATEST_PROTOCOL_VERSION + "\","
		+ "\"" + McpSchema.MetaKeys.CLIENT_CAPABILITIES + "\":{}}}}";

	/** The headers that repeat the content of {@link #DISCOVER}. */
	private static final Map<String, String> DISCOVER_HEADERS = Map.of(
		McpHttp.Headers.MCP_PROTOCOL_VERSION, McpSchema.LATEST_PROTOCOL_VERSION,
		McpHttp.Headers.MCP_METHOD, McpSchema.METHOD_SERVER_DISCOVER);

	private static final Pattern AUTH_PARAM =
		Pattern.compile("([A-Za-z0-9_\\-]+)\\s*=\\s*(?:\"((?:[^\"\\\\]|\\\\.)*)\"|([^\\s,]+))");

	/**
	 * What the server said.
	 *
	 * @param status
	 *        The HTTP status of the answer to the request without credentials.
	 * @param issuer
	 *        The authorization server the metadata of the server name, <code>null</code> if it
	 *        names none.
	 * @param scope
	 *        The scope the server asks for in its challenge, else the scopes its metadata name,
	 *        <code>null</code> for none.
	 */
	record Result(int status, String issuer, String scope) {

		/** Whether the server refused the request without credentials. */
		boolean refused() {
			return isRefusal(status);
		}

	}

	private McpAuthorizationDiscovery() {
		// Static only.
	}

	/**
	 * Asks the server at the given address what sign-in it expects.
	 *
	 * @param client
	 *        The HTTP client for the requests, with the TLS settings of the server.
	 * @param url
	 *        The address of the MCP endpoint.
	 * @param headers
	 *        The static headers to send with each request to the MCP endpoint.
	 * @throws IOException
	 *         If the server cannot be reached.
	 */
	static Result discover(HttpClient client, URI url, Map<String, String> headers) throws IOException {
		HttpResponse<Void> answer = probe(client, url, headers, INITIALIZE, Map.of());
		if (answer.statusCode() >= HttpURLConnection.HTTP_BAD_REQUEST && !isRefusal(answer.statusCode())) {
			// A server of the revision 2026-07-28 does not know "initialize".
			answer = probe(client, url, headers, DISCOVER, DISCOVER_HEADERS);
		}
		int status = answer.statusCode();
		Map<String, String> challenge = bearerChallenge(answer.headers().allValues("WWW-Authenticate"));
		String challengeScope = StringServices.nonEmpty(challenge.get(SCOPE));

		List<URI> metadataUrls = new ArrayList<>();
		String named = StringServices.nonEmpty(challenge.get(RESOURCE_METADATA));
		if (named != null) {
			metadataUrls.add(url.resolve(named));
		}
		metadataUrls.addAll(wellKnownUrls(url));

		for (URI metadataUrl : metadataUrls) {
			Map<String, Object> metadata = readMetadata(client, metadataUrl);
			if (metadata == null) {
				continue;
			}
			String issuer = first(metadata.get("authorization_servers"));
			String scope = challengeScope != null ? challengeScope : joined(metadata.get("scopes_supported"));
			return new Result(status, issuer, scope);
		}
		return new Result(status, null, challengeScope);
	}

	private static HttpResponse<Void> probe(HttpClient client, URI url, Map<String, String> headers, String body,
			Map<String, String> protocolHeaders) throws IOException {
		HttpRequest.Builder probe = HttpRequest.newBuilder(url)
			.timeout(TIMEOUT)
			.header("Content-Type", "application/json")
			.header("Accept", "application/json, text/event-stream")
			.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
		protocolHeaders.forEach(probe::header);
		headers.forEach(probe::header);
		return send(client, probe.build(), HttpResponse.BodyHandlers.discarding());
	}

	/** Whether the given HTTP status refuses a request for missing credentials or rights. */
	private static boolean isRefusal(int status) {
		return status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN;
	}

	/**
	 * The addresses of RFC 9728 at which a server publishes the metadata of the resource at the
	 * given address: with the path of the resource behind the well-known path, then without.
	 */
	static List<URI> wellKnownUrls(URI url) {
		List<URI> result = new ArrayList<>();
		String path = url.getRawPath();
		URI origin = origin(url);
		if (path != null && !path.isEmpty() && !"/".equals(path)) {
			result.add(origin.resolve(WELL_KNOWN + path));
		}
		result.add(origin.resolve(WELL_KNOWN));
		return result;
	}

	/**
	 * Scheme, host and port of the given address.
	 */
	static URI origin(URI url) {
		return URI.create(url.getScheme() + "://" + url.getRawAuthority() + "/");
	}

	/**
	 * The parameters of the <code>Bearer</code> challenge among the given header values, empty if
	 * there is none.
	 */
	static Map<String, String> bearerChallenge(List<String> values) {
		for (String value : values) {
			int start = indexOfScheme(value);
			if (start < 0) {
				continue;
			}
			Map<String, String> params = new LinkedHashMap<>();
			Matcher matcher = AUTH_PARAM.matcher(value);
			matcher.region(start, value.length());
			while (matcher.find()) {
				String quoted = matcher.group(2);
				String param = quoted != null ? quoted.replaceAll("\\\\(.)", "$1") : matcher.group(3);
				params.putIfAbsent(matcher.group(1).toLowerCase(), param);
			}
			return params;
		}
		return Map.of();
	}

	private static int indexOfScheme(String value) {
		Matcher scheme = Pattern.compile("(?i)(?:^|[\\s,])bearer(?:\\s|$)").matcher(value);
		return scheme.find() ? scheme.end() : -1;
	}

	private static Map<String, Object> readMetadata(HttpClient client, URI metadataUrl) {
		HttpRequest request = HttpRequest.newBuilder(metadataUrl)
			.timeout(TIMEOUT)
			.header("Accept", "application/json")
			.GET()
			.build();
		HttpResponse<String> answer;
		try {
			answer = send(client, request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		} catch (IOException ex) {
			Logger.debug("No metadata of the protected resource at '" + metadataUrl + "': " + ex.getMessage(),
				McpAuthorizationDiscovery.class);
			return null;
		}
		if (answer.statusCode() != HttpURLConnection.HTTP_OK) {
			return null;
		}
		try {
			return JSONObjectUtils.parse(answer.body());
		} catch (ParseException ex) {
			Logger.info("Invalid metadata of the protected resource at '" + metadataUrl + "': " + ex.getMessage(),
				McpAuthorizationDiscovery.class);
			return null;
		}
	}

	private static <T> HttpResponse<T> send(HttpClient client, HttpRequest request,
			HttpResponse.BodyHandler<T> body) throws IOException {
		try {
			return client.send(request, body);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted while asking '" + request.uri() + "'.", ex);
		}
	}

	private static String first(Object value) {
		if (value instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof String text) {
			return StringServices.nonEmpty(text);
		}
		return null;
	}

	private static String joined(Object value) {
		if (!(value instanceof List<?> list)) {
			return null;
		}
		StringBuilder result = new StringBuilder();
		for (Object entry : list) {
			if (entry instanceof String text && !text.isBlank()) {
				if (result.length() > 0) {
					result.append(' ');
				}
				result.append(text);
			}
		}
		return result.length() == 0 ? null : result.toString();
	}

}
