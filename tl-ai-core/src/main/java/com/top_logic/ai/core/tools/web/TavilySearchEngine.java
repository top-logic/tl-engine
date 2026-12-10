/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.HttpClients;
import com.top_logic.basic.credential.LazyHttpClient;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.ai.core.tools.util.DataClassSerializer;
import com.top_logic.ai.core.tools.web.messages.TavilySearchRequest;
import com.top_logic.ai.core.tools.web.messages.TavilySearchResponse;
import com.top_logic.ai.core.tools.web.messages.TavilySearchResult;

/**
 * Searches the web with the service Tavily. Needs an API key of Tavily.
 *
 * <p>
 * An agent can limit a search to the results of the last day, week, month or year, but not to a
 * language.
 * </p>
 *
 * @implNote A {@link WebSearchEngine} backed by the Tavily Search API ({@code POST /search}). The
 *           age of the results is the parameter {@code time_range} of Tavily.
 */
@InApp
@Label("Tavily")
public final class TavilySearchEngine implements WebSearchEngine {

	/**
	 * Configuration of {@link TavilySearchEngine}.
	 */
	@DisplayOrder({
		Config.API_KEY,
		Config.SEARCH_DEPTH,
		Config.INCLUDE_ANSWER,
		Config.INCLUDE_RAW_CONTENT,
		Config.BASE_URL,
		Config.CREDENTIALS,
		ClientTLSConfig.TLS,
	})
	public interface Config extends PolymorphicConfiguration<TavilySearchEngine>, ClientTLSConfig {

		/**
		 * Configuration property name for the API key.
		 *
		 * @see #getApiKey()
		 */
		String API_KEY = "api-key";

		/**
		 * Configuration property name for the credentials.
		 *
		 * @see #getCredentials()
		 */
		String CREDENTIALS = "credentials";

		/**
		 * Configuration property name for the API base URL.
		 *
		 * @see #getBaseUrl()
		 */
		String BASE_URL = "base-url";

		/**
		 * Configuration property name for the search depth.
		 *
		 * @see #getSearchDepth()
		 */
		String SEARCH_DEPTH = "search-depth";

		/**
		 * Configuration property name for whether to request a synthesized answer.
		 *
		 * @see #getIncludeAnswer()
		 */
		String INCLUDE_ANSWER = "include-answer";

		/**
		 * Configuration property name for whether to request full raw page content.
		 *
		 * @see #getIncludeRawContent()
		 */
		String INCLUDE_RAW_CONTENT = "include-raw-content";

		/**
		 * The API key of Tavily.
		 *
		 * <p>
		 * Choose where the key is stored and enter the name of the secret, so that the key itself
		 * is no part of the configuration. Set either an API key or {@link #getCredentials()}, not
		 * both.
		 * </p>
		 *
		 * @implNote Sent as bearer token in the header {@link CredentialProvider#AUTHORIZATION}. In a configuration file, a reference to
		 *           the key by its secret name is an element <code>api-key</code> with the
		 *           attribute <code>name</code>.
		 *
		 * @see #API_KEY
		 */
		@Name(API_KEY)
		@Format(SecretSourceFormat.class)
		@Label("API key")
		PolymorphicConfiguration<? extends SecretSource> getApiKey();

		/**
		 * Another way to authenticate the requests to Tavily than the API key.
		 *
		 * <p>
		 * Needed only in a special case, for example if a gateway between the application and
		 * Tavily adds the key: choose
		 * {@link com.top_logic.basic.credential.NoCredentials} then. Leave this empty if an API key is
		 * set. Setting both is an error.
		 * </p>
		 *
		 * @see #CREDENTIALS
		 */
		@Name(CREDENTIALS)
		@Nullable
		@Advanced
		PolymorphicConfiguration<? extends CredentialProvider> getCredentials();

		/**
		 * The address of the service of Tavily. Change it only if the requests go through a
		 * gateway of your own.
		 *
		 * @see #BASE_URL
		 */
		@Name(BASE_URL)
		@StringDefault("https://api.tavily.com")
		@Label("Service address")
		@Advanced
		String getBaseUrl();

		/**
		 * How thoroughly Tavily searches: {@link SearchDepth#BASIC} is faster,
		 * {@link SearchDepth#ADVANCED} finds more and takes longer.
		 *
		 * @see #SEARCH_DEPTH
		 */
		@Name(SEARCH_DEPTH)
		@FormattedDefault("BASIC")
		SearchDepth getSearchDepth();

		/**
		 * Whether Tavily also writes a short answer to the search query from the pages it found.
		 * The agent gets this answer together with the results.
		 *
		 * @see #INCLUDE_ANSWER
		 */
		@Name(INCLUDE_ANSWER)
		@BooleanDefault(true)
		@Label("Request a short answer")
		boolean getIncludeAnswer();

		/**
		 * Whether Tavily delivers the full text of each page it found, not only an excerpt. The
		 * results of a search then are much longer.
		 *
		 * @see #INCLUDE_RAW_CONTENT
		 */
		@Name(INCLUDE_RAW_CONTENT)
		@BooleanDefault(false)
		@Label("Request the full text of the pages")
		boolean getIncludeRawContent();

		@Override
		@Advanced
		PolymorphicConfiguration<? extends ClientTLS> getTls();
	}

	/** The name of the search engine, in messages. */
	private static final String LABEL = "Tavily";

	private static final Duration TIMEOUT = Duration.ofSeconds(30);

	private final CredentialProvider _credentials;

	private final String _baseUrl;

	private final SearchDepth _searchDepth;

	private final boolean _includeAnswer;

	private final boolean _includeRawContent;

	private final SearchHttp _http;

	/**
	 * Creates a {@link TavilySearchEngine} from configuration.
	 */
	@CalledByReflection
	public TavilySearchEngine(InstantiationContext context, Config config) {
		this(context, config, SearchHttp.Sleeper.SYSTEM);
	}

	/**
	 * Creates a {@link TavilySearchEngine} that waits with {@code sleeper}. Package-visible for
	 * testing.
	 */
	TavilySearchEngine(InstantiationContext context, Config config, SearchHttp.Sleeper sleeper) {
		_credentials = CredentialProvider.create(context, LABEL, config.getCredentials(), config.getApiKey(),
			CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER);
		_baseUrl = config.getBaseUrl();
		_searchDepth = config.getSearchDepth();
		_includeAnswer = config.getIncludeAnswer();
		_includeRawContent = config.getIncludeRawContent();
		ClientTLS tls = context.getInstance(config.getTls());
		// The TLS settings are those of now, the client is created with the first request.
		LazyHttpClient client = new LazyHttpClient(HttpClients.newPinnedBuilder(tls).connectTimeout(TIMEOUT)::build);
		_http = new SearchHttp(LABEL, client, _credentials, sleeper, Clock.systemUTC());
	}

	@Override
	public boolean supportsFreshness() {
		return true;
	}

	@Override
	public void close() {
		_http.close();
	}

	@Override
	public boolean supportsLanguage() {
		return false;
	}

	@Override
	public WebSearchResults search(WebSearchQuery query) throws IOException, InterruptedException {
		TavilySearchRequest request = TavilySearchRequest.create();
		request.setQuery(query.query());
		request.setMaxResults(Math.max(1, Math.min(query.count(), WebSearchQuery.MAX_COUNT)));
		request.setSearchDepth(_searchDepth.apiValue());
		request.setIncludeAnswer(_includeAnswer);
		request.setIncludeRawContent(_includeRawContent);
		if (!query.includeDomains().isEmpty()) {
			request.setIncludeDomains(query.includeDomains());
		}
		if (!query.excludeDomains().isEmpty()) {
			request.setExcludeDomains(query.excludeDomains());
		}
		if (query.freshness() != null) {
			request.setTimeRange(query.freshness().externalName());
		}

		String payload = DataClassSerializer.toJson(request, TavilySearchEngine.class, "search()");

		String base = _baseUrl.endsWith("/") ? _baseUrl.substring(0, _baseUrl.length() - 1) : _baseUrl;
		HttpRequest.Builder httpRequest = HttpRequest.newBuilder(URI.create(base + "/search"))
			.header("Content-Type", "application/json")
			.timeout(TIMEOUT)
			.POST(BodyPublishers.ofString(payload, UTF_8));

		HttpResponse<String> response = _http.send(httpRequest);
		if (response.statusCode() / 100 != 2) {
			throw new IOException("Tavily search failed (HTTP " + response.statusCode() + "): " + response.body());
		}
		return parseResponse(response.body());
	}

	/**
	 * Parses a Tavily JSON response body into provider-neutral {@link WebSearchResults}.
	 *
	 * <p>
	 * Package-visible and side-effect free so it can be unit-tested without network access.
	 * </p>
	 */
	static WebSearchResults parseResponse(String json) {
		TavilySearchResponse parsed;
		try {
			parsed = TavilySearchResponse.readTavilySearchResponse(new JsonReader(new StringR(json)));
		} catch (IOException ex) {
			throw new IllegalArgumentException("Malformed Tavily response: " + ex.getMessage(), ex);
		}
		List<WebSearchHit> hits = new ArrayList<>();
		for (TavilySearchResult result : parsed.getResults()) {
			String rawContent = result.getRawContent();
			String content = (rawContent == null || rawContent.isEmpty()) ? null : rawContent;
			hits.add(new WebSearchHit(result.getTitle(), result.getUrl(), result.getContent(), content));
		}
		String answer = parsed.getAnswer();
		if (answer != null && answer.isEmpty()) {
			answer = null;
		}
		return new WebSearchResults(answer, hits);
	}
}
