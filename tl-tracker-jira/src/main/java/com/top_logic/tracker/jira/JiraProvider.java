/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.jira;

import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link TrackerProvider} of a connection to a Jira.
 *
 * <p>
 * A Jira of the other {@link JiraEdition} than the one of the connection is refused with an error
 * that says so.
 * </p>
 *
 * @see JiraProviderType
 */
public class JiraProvider implements TrackerProvider {

	/** Ends of the host names of the sites of Jira Cloud. */
	private static final List<String> CLOUD_HOSTS = List.of(".atlassian.net", ".jira.com");

	private final JiraEdition _edition;

	private final JiraClient _client;

	private final String _issueType;

	/**
	 * Creates a {@link JiraProvider}; it does not contact the server.
	 *
	 * @param edition
	 *        The edition of the Jira.
	 * @param settings
	 *        The URL of the Jira with its context path, and the credentials of the connection.
	 * @param timeout
	 *        How long connecting and reading an answer may take.
	 * @param issueType
	 *        See {@link JiraProviderType.Config#getIssueType()}.
	 * @throws TopLogicException
	 *         If the URL is the one of a site of Jira Cloud, but the edition is another one.
	 */
	public JiraProvider(JiraEdition edition, TrackerConnectionSettings settings, Duration timeout, String issueType) {
		if (edition == JiraEdition.DATA_CENTER && isCloudHost(URI.create(settings.url()).getHost())) {
			throw new TopLogicException(I18NConstants.ERROR_CLOUD_SITE__URL.fill(settings.url()));
		}
		_edition = edition;
		_issueType = issueType;
		_client = edition == JiraEdition.CLOUD ? new CloudJiraClient(settings, timeout)
			: new DataCenterJiraClient(settings, timeout);
	}

	private static boolean isCloudHost(String host) {
		String name = host.toLowerCase(Locale.ROOT);
		return CLOUD_HOSTS.stream().anyMatch(name::endsWith);
	}

	@Override
	public String url() {
		return _client.url();
	}

	/**
	 * The keys of the projects the credentials see, sorted.
	 */
	@Override
	public List<String> places() {
		try {
			// A Jira may answer the projects everybody sees to rejected credentials.
			_client.myself();
		} catch (RequestFailure ex) {
			throw connectionRefusal(ex);
		}
		try {
			return _client.projectKeys().stream().sorted().toList();
		} catch (RequestFailure ex) {
			throw _client.refusal(ex, null);
		}
	}

	private TopLogicException connectionRefusal(RequestFailure failure) {
		if (failure.status() == HttpURLConnection.HTTP_NOT_FOUND) {
			return new TopLogicException(_edition == JiraEdition.CLOUD
				? I18NConstants.ERROR_NO_CLOUD_SITE__URL.fill(url())
				: I18NConstants.ERROR_NO_JIRA__URL.fill(url()));
		}
		if (_edition == JiraEdition.DATA_CENTER && _client.isAuthentication(failure) && isCloud()) {
			// The credentials of the other edition may be right.
			return new TopLogicException(I18NConstants.ERROR_CLOUD_SITE__URL.fill(url()));
		}
		return _client.refusal(failure, null);
	}

	private boolean isCloud() {
		try {
			return _client.isCloud();
		} catch (RequestFailure ex) {
			// Rejected credentials are reported.
			return false;
		}
	}

	@Override
	public IssueTracker tracker(String place) {
		return new JiraIssues(_client, place, _issueType);
	}

}
