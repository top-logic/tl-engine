/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.trac;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link TrackerProvider} of a connection to a Trac: the places are the components of the
 * Trac, the issues of a place the tickets of the component ({@link TracIssues}), through the XML-RPC
 * interface of the environment ({@link TracClient}), authenticated with the user name and password
 * of the connection.
 */
public class TracProvider implements TrackerProvider {

	private final TracClient _client;

	/**
	 * Creates a {@link TracProvider}; it does not contact the Trac.
	 *
	 * @param settings
	 *        The URL of the environment and the credentials of the connection.
	 * @param timeout
	 *        How long connecting and reading an answer may take.
	 */
	public TracProvider(TrackerConnectionSettings settings, Duration timeout) {
		_client = new TracClient(settings, timeout);
	}

	@Override
	public String url() {
		return _client.url();
	}

	/**
	 * The names of the components of the Trac, sorted.
	 */
	@Override
	public List<String> places() {
		Object[] components;
		try {
			components = _client.array(_client.invoke(TracClient.COMPONENT_GET_ALL));
		} catch (TracClient.Fault ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_NO_COMPONENT_ACCESS__TRACKER_PROBLEM.fill(_client.url(), ex.getMessage()));
		}
		List<String> result = new ArrayList<>();
		for (Object component : components) {
			result.add(String.valueOf(component));
		}
		result.sort(null);
		return result;
	}

	/**
	 * The tickets of the given component.
	 */
	@Override
	public IssueTracker tracker(String place) {
		return new TracIssues(_client, place);
	}

}
