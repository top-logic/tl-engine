/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.gitea;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.RepositoryPlace;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.gitea.client.model.Repository;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link TrackerProvider} of a connection to a Gitea.
 *
 * @see GiteaProviderType
 */
public class GiteaProvider implements TrackerProvider {

	private final GiteaClient _client;

	/**
	 * Creates a {@link GiteaProvider}; it does not contact the server.
	 *
	 * @param settings
	 *        The URL of the server and the credentials of the connection.
	 * @param timeout
	 *        How long connecting and reading an answer may take.
	 */
	public GiteaProvider(TrackerConnectionSettings settings, Duration timeout) {
		_client = new GiteaClient(settings, timeout);
	}

	@Override
	public String url() {
		return _client.url();
	}

	/**
	 * The repositories the user owns or is a collaborator or member of, sorted, except for those
	 * without issues.
	 */
	@Override
	public List<String> places() {
		List<String> result = new ArrayList<>();
		for (int number = 1;; number++) {
			Integer page = Integer.valueOf(number);
			List<Repository> repositories;
			try {
				repositories = _client.call(() -> _client.users().userCurrentListRepos(page,
					Integer.valueOf(IssueTracker.MAX_PAGE_SIZE)));
			} catch (RequestFailure ex) {
				throw _client.refusal(ex, null);
			}
			// A server may allow smaller pages only.
			if (repositories == null || repositories.isEmpty()) {
				result.sort(null);
				return result;
			}
			for (Repository repository : repositories) {
				if (GiteaClient.hasIssues(repository)) {
					result.add(repository.getFullName());
				}
			}
		}
	}

	@Override
	public IssueTracker tracker(String place) {
		return new GiteaIssues(_client, RepositoryPlace.parse(url(), place));
	}

	/**
	 * Accepts every repository with issues the credentials can see, also a public one that is not
	 * among the {@link #places()}.
	 */
	@Override
	public ResKey checkPlace(String place) {
		try {
			_client.checkIssues(RepositoryPlace.parse(url(), place));
			return null;
		} catch (TopLogicException ex) {
			return ex.getErrorKey();
		}
	}

}
