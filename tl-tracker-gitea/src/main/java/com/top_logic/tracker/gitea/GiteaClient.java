/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.gitea;

import java.net.HttpURLConnection;
import java.time.Duration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.FileUpload;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.RepositoryPlace;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.TrackerClient;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.gitea.client.ApiClient;
import com.top_logic.tracker.gitea.client.ApiException;
import com.top_logic.tracker.gitea.client.api.IssueApi;
import com.top_logic.tracker.gitea.client.api.RepositoryApi;
import com.top_logic.tracker.gitea.client.api.SettingsApi;
import com.top_logic.tracker.gitea.client.api.UserApi;
import com.top_logic.tracker.gitea.client.model.Repository;
import com.top_logic.util.error.TopLogicException;

/**
 * The API of a Gitea, through the client generated from its OpenAPI description.
 */
final class GiteaClient extends TrackerClient {

	/** Path of the API below the URL of the server. */
	private static final String API_PATH = "api/v1";

	/** Field of an error answer with its description. */
	private static final String ERROR_MESSAGE = "message";

	/** Form field of an attachment. */
	private static final String ATTACHMENT_FIELD = "attachment";

	private final Duration _timeout;

	private final ApiClient _client;

	private final IssueApi _issues;

	private final RepositoryApi _repositories;

	private final UserApi _users;

	private final SettingsApi _settings;

	/**
	 * Creates a {@link GiteaClient}; it does not contact the server.
	 */
	GiteaClient(TrackerConnectionSettings settings, Duration timeout) {
		super(settings);
		_timeout = timeout;
		_client = client();
		_client.setRequestInterceptor(this::prepare);
		_issues = new IssueApi(_client);
		_repositories = new RepositoryApi(_client);
		_users = new UserApi(_client);
		_settings = new SettingsApi(_client);
	}

	private ApiClient client() {
		ApiClient result =
			new ApiClient(httpClient(_timeout), ApiClient.createDefaultObjectMapper(), url() + API_PATH);
		result.setReadTimeout(_timeout);
		return result;
	}

	/**
	 * The operations on issues.
	 */
	IssueApi issues() {
		return _issues;
	}

	/**
	 * The operations on issues with the given file as body of the request.
	 *
	 * @implNote The operation is described without its file, which the {@link FileUpload} adds.
	 */
	IssueApi issues(BinaryData file) {
		FileUpload upload = FileUpload.create(ATTACHMENT_FIELD, file);
		ApiClient client = client();
		client.setRequestInterceptor(request -> {
			prepare(request);
			upload.applyTo(request);
		});
		return new IssueApi(client);
	}

	/**
	 * The operations on repositories.
	 */
	RepositoryApi repositories() {
		return _repositories;
	}

	/**
	 * The operations on the user of the credentials.
	 */
	UserApi users() {
		return _users;
	}

	/**
	 * The operations on the settings of the server.
	 */
	SettingsApi settings() {
		return _settings;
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
		Repository repository;
		try {
			repository = call(() -> repositories().repoGet(place.owner(), place.repository()));
		} catch (RequestFailure ex) {
			if (ex.status() == HttpURLConnection.HTTP_NOT_FOUND) {
				throw noPlace(place);
			}
			throw refusal(ex, place.name());
		}
		if (!hasIssues(repository)) {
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

	@Override
	public String message(RequestFailure failure) {
		if (failure.body() != null) {
			try {
				JsonNode message = _client.getObjectMapper().readTree(failure.body()).path(ERROR_MESSAGE);
				if (!message.asText().isBlank()) {
					return message.asText();
				}
			} catch (JsonProcessingException ex) {
				// Not from Gitea, e.g. the page of a proxy.
				return super.message(failure);
			}
		}
		return super.message(failure);
	}

}
