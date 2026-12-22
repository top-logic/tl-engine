/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.top_logic.basic.Logger;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.HttpClients;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;

/**
 * Helper for discovering model IDs from <code>OpenAI</code>-compatible {@code /v1/models} endpoints.
 *
 * <p>
 * Used by provider configs that support model discovery. Every answer is kept for 5 minutes, also
 * the empty one of an endpoint that cannot be asked, so that a provider whose models are discovered
 * on use neither sends a request nor logs its failure on every use. A request waits at most
 * {@link #CONNECT_TIMEOUT} for the connection and {@link #REQUEST_TIMEOUT} for the answer: listing
 * models is quick, and a user may be waiting for it.
 * </p>
 */
public final class ModelDiscoveryHelper {

	/**
	 * The path of the API version, which a base URL of a provider does not end with: the provider
	 * adds it to its paths itself.
	 *
	 * @see #normalizeBaseUrl(String)
	 */
	public static final String API_VERSION_PATH = "/v1";

	/** How long a discovery request waits for the connection. */
	public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

	/** How long a discovery request waits for the answer. */
	public static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

	private static final long CACHE_TTL_MILLIS = Duration.ofMinutes(5).toMillis();

	private static final ConcurrentMap<String, CachedModelList> CACHE = new ConcurrentHashMap<>();

	private ModelDiscoveryHelper() {
		// Utility class.
	}

	/**
	 * Clears the model discovery cache.
	 */
	public static void clearCache() {
		CACHE.clear();
	}

	/**
	 * Fetches model IDs from the given provider's {@code /v1/models} endpoint.
	 *
	 * @param credentials
	 *        Authentication of the request.
	 * @param tls
	 *        The client TLS of the connection, <code>null</code> for the default TLS settings of
	 *        the JVM.
	 * @param baseUrl
	 *        The provider base URL (without trailing slash or {@code /v1}).
	 * @return List of discovered model IDs, or empty list on failure.
	 */
	public static List<String> fetchModels(CredentialProvider credentials, ClientTLS tls, String baseUrl) {
		return fetchModels(credentials, tls, baseUrl, Map.of());
	}

	/**
	 * Fetches model IDs from the given provider's {@code /v1/models} endpoint, sending additional
	 * headers.
	 *
	 * @param credentials
	 *        Authentication of the request.
	 * @param tls
	 *        The client TLS of the connection, <code>null</code> for the default TLS settings of
	 *        the JVM.
	 * @param baseUrl
	 *        The provider base URL (without trailing slash or {@code /v1}).
	 * @param headers
	 *        Additional HTTP headers the provider requires (e.g. its API version).
	 * @return List of discovered model IDs, or empty list on failure.
	 */
	public static List<String> fetchModels(CredentialProvider credentials, ClientTLS tls, String baseUrl,
			Map<String, String> headers) {
		long now = System.currentTimeMillis();
		String cacheKey = baseUrl;
		try {
			Map<String, String> requestHeaders = requestHeaders(credentials, headers);
			cacheKey = cacheKey(baseUrl, requestHeaders);

			CachedModelList cached = CACHE.get(cacheKey);
			if (cached != null && (now - cached._loadedAtMillis) < CACHE_TTL_MILLIS) {
				return cached._models;
			}

			HttpResponse<String> response = send(tls, baseUrl, requestHeaders);
			if (response.statusCode() == HttpURLConnection.HTTP_UNAUTHORIZED) {
				// Cached credentials (an access token) may have expired or been revoked: one more
				// attempt with fresh ones.
				credentials.invalidate();
				requestHeaders = requestHeaders(credentials, headers);
				cacheKey = cacheKey(baseUrl, requestHeaders);
				response = send(tls, baseUrl, requestHeaders);
			}

			if (response.statusCode() != 200) {
				return failed(cacheKey, now, baseUrl, "HTTP " + response.statusCode());
			}

			List<String> models = parseModelIds(response.body());
			CACHE.put(cacheKey, new CachedModelList(models, now));
			return models;
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return failed(cacheKey, now, baseUrl, "interrupted");
		} catch (Exception ex) {
			return failed(cacheKey, now, baseUrl, ex.getMessage());
		}
	}

	/**
	 * Logs that the discovery at the given endpoint failed and keeps the empty answer like a
	 * result, so that the endpoint is asked again only after the cache time.
	 */
	private static List<String> failed(String cacheKey, long now, String baseUrl, String reason) {
		Logger.warn("Model discovery failed for " + baseUrl + ": " + reason
			+ "; asking again in " + Duration.ofMillis(CACHE_TTL_MILLIS).toMinutes() + " minutes at the earliest.",
			ModelDiscoveryHelper.class);
		CACHE.put(cacheKey, new CachedModelList(List.of(), now));
		return List.of();
	}

	/**
	 * The headers of a discovery request: the given ones and the current credentials.
	 */
	private static Map<String, String> requestHeaders(CredentialProvider credentials, Map<String, String> headers) {
		Map<String, String> result = new LinkedHashMap<>(headers);
		credentials.authenticate(result::put);
		return result;
	}

	/**
	 * The key of the discovery result for the given endpoint, distinguishing the credentials used.
	 */
	private static String cacheKey(String baseUrl, Map<String, String> requestHeaders) {
		return baseUrl + "|" + requestHeaders.hashCode();
	}

	private static HttpResponse<String> send(ClientTLS tls, String baseUrl,
			Map<String, String> requestHeaders)
			throws IOException, InterruptedException {
		HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
			.uri(URI.create(baseUrl + API_VERSION_PATH + "/models"))
			.GET()
			.timeout(REQUEST_TIMEOUT);
		for (Map.Entry<String, String> header : requestHeaders.entrySet()) {
			requestBuilder.header(header.getKey(), header.getValue());
		}

		HttpClient client = HttpClients.newBuilder(tls).connectTimeout(CONNECT_TIMEOUT).build();
		try {
			return client.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		} finally {
			// Ends the client without waiting for an exchange that was interrupted.
			HttpClients.close(client);
		}
	}

	/**
	 * Normalizes a base URL by stripping trailing slashes and {@code /v1} suffix.
	 */
	public static String normalizeBaseUrl(String baseUrl) {
		if (baseUrl == null) {
			return null;
		}
		String trimmed = baseUrl.trim();
		while (trimmed.endsWith("/")) {
			trimmed = trimmed.substring(0, trimmed.length() - 1);
		}
		if (trimmed.endsWith(API_VERSION_PATH)) {
			trimmed = trimmed.substring(0, trimmed.length() - API_VERSION_PATH.length());
		}
		return trimmed;
	}

	private static List<String> parseModelIds(String json) {
		List<String> models = new ArrayList<>();
		try (JsonReader reader = new JsonReader(new StringR(json))) {
			reader.beginObject();
			while (reader.hasNext()) {
				String field = reader.nextName();
				if ("data".equals(field)) {
					reader.beginArray();
					while (reader.hasNext()) {
						String modelId = parseModelEntry(reader);
						if (modelId != null && !modelId.isBlank()) {
							models.add(modelId);
						}
					}
					reader.endArray();
				} else {
					reader.skipValue();
				}
			}
			reader.endObject();
		} catch (Exception ex) {
			Logger.warn("Failed to parse model list JSON: " + ex.getMessage(), ModelDiscoveryHelper.class);
		}
		return models;
	}

	private static String parseModelEntry(JsonReader reader) throws Exception {
		String id = null;
		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			if ("id".equals(field)) {
				id = reader.nextString();
			} else {
				reader.skipValue();
			}
		}
		reader.endObject();
		return id;
	}

	private static final class CachedModelList {
		final List<String> _models;
		final long _loadedAtMillis;

		CachedModelList(List<String> models, long loadedAtMillis) {
			_models = List.copyOf(models);
			_loadedAtMillis = loadedAtMillis;
		}
	}
}
