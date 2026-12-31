/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.github;

import java.net.HttpURLConnection;
import java.net.http.HttpRequest;
import java.time.Duration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;

import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.RepositoryPlace;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.TrackerClient;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.github.client.ApiClient;
import com.top_logic.tracker.github.client.ApiException;
import com.top_logic.tracker.github.client.api.IssuesApi;
import com.top_logic.tracker.github.client.api.ReposApi;
import com.top_logic.tracker.github.client.api.SearchApi;
import com.top_logic.tracker.github.client.model.FullRepository;
import com.top_logic.tracker.github.client.model.Repository;
import com.top_logic.util.error.TopLogicException;

/**
 * The API of github.com or of a GitHub Enterprise Server, through the client generated from the OpenAPI
 * description of the GitHub REST API.
 */
final class GitHubClient extends TrackerClient {

	/** The largest page of the lists of the API. */
	static final int PAGE_SIZE = 100;

	/** The API of github.com. */
	private static final String GITHUB_API = "https://api.github.com";

	/** Path of the API of a GitHub Enterprise Server below its URL. */
	private static final String API_PATH = "api/v3";

	/** Header of a request with the version of the API. */
	private static final String API_VERSION_HEADER = "X-GitHub-Api-Version";

	private static final String API_VERSION = "2022-11-28";

	/** Header of an answer with the number of requests left. */
	private static final String RATE_LIMIT_REMAINING_HEADER = "X-RateLimit-Remaining";

	/** Header of an answer refusing a request that came too soon. */
	private static final String RETRY_AFTER_HEADER = "Retry-After";

	/** Field of an error answer with its description. */
	private static final String ERROR_MESSAGE = "message";

	/** Field of an error answer with the single errors. */
	private static final String ERROR_ERRORS = "errors";

	private final ApiClient _client;

	private final IssuesApi _issues;

	private final ReposApi _repositories;

	private final SearchApi _search;

	/**
	 * Creates a {@link GitHubClient}; it does not contact the server.
	 */
	GitHubClient(TrackerConnectionSettings settings, Duration timeout) {
		super(settings);
		_client = new ApiClient(httpClient(timeout), ApiClient.createDefaultObjectMapper(),
			GitHubProviderType.GITHUB_URL.equals(url()) ? GITHUB_API : url() + API_PATH);
		_client.setReadTimeout(timeout);
		_client.setRequestInterceptor(this::prepare);
		_issues = new IssuesApi(_client);
		_repositories = new ReposApi(_client);
		_search = new SearchApi(_client);
	}

	@Override
	protected void prepare(HttpRequest.Builder request) {
		request.setHeader(API_VERSION_HEADER, API_VERSION);
		super.prepare(request);
	}

	/**
	 * The operations on issues.
	 */
	IssuesApi issues() {
		return _issues;
	}

	/**
	 * The operations on repositories.
	 */
	ReposApi repositories() {
		return _repositories;
	}

	/**
	 * The search.
	 */
	SearchApi search() {
		return _search;
	}

	/**
	 * Whether the issues of the given repository are switched on.
	 */
	static boolean hasIssues(Repository repository) {
		return !Boolean.FALSE.equals(repository.getHasIssues());
	}

	/**
	 * Checks that the given repository is a place with issues.
	 *
	 * @throws TopLogicException
	 *         If the credentials do not see the repository, its issues are switched off, or the server
	 *         cannot be asked.
	 */
	void checkIssues(RepositoryPlace place) {
		FullRepository repository;
		try {
			repository = call(() -> repositories().reposGet(place.owner(), place.repository()));
		} catch (RequestFailure ex) {
			if (ex.status() == HttpURLConnection.HTTP_NOT_FOUND) {
				throw noPlace(place);
			}
			throw refusal(ex, place.name());
		}
		if (Boolean.FALSE.equals(repository.getHasIssues())) {
			throw noPlace(place);
		}
	}

	/**
	 * The error that the given repository is no place with issues.
	 */
	TopLogicException noPlace(RepositoryPlace place) {
		return new TopLogicException(I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(url(), place.name()));
	}

	@Override
	protected RequestFailure failure(Exception ex) {
		if (ex instanceof ApiException api) {
			return new RequestFailure(api.getCode(), api.getResponseBody(),
				api.getResponseHeaders() == null ? null : api.getResponseHeaders().map(), api.getCause());
		}
		return null;
	}

	/**
	 * GitHub refuses a request beyond the rate limit with the status of a missing permission.
	 */
	@Override
	protected boolean isPermissionDenied(RequestFailure failure) {
		return super.isPermissionDenied(failure) && !"0".equals(failure.header(RATE_LIMIT_REMAINING_HEADER))
			&& failure.header(RETRY_AFTER_HEADER) == null;
	}

	/**
	 * The description of the error with the descriptions of the single errors.
	 */
	@Override
	public String message(RequestFailure failure) {
		if (failure.body() == null) {
			return super.message(failure);
		}
		JsonNode answer;
		try {
			answer = _client.getObjectMapper().readTree(failure.body());
		} catch (JsonProcessingException ex) {
			// Not from GitHub, e.g. the page of a proxy.
			return super.message(failure);
		}
		StringBuilder result = new StringBuilder(answer.path(ERROR_MESSAGE).asText());
		if (result.isEmpty()) {
			return super.message(failure);
		}
		for (JsonNode error : answer.path(ERROR_ERRORS)) {
			String detail = error.isTextual() ? error.asText() : error.path(ERROR_MESSAGE).asText();
			if (!detail.isBlank()) {
				result.append(" (").append(detail).append(')');
			}
		}
		return result.toString();
	}

}
