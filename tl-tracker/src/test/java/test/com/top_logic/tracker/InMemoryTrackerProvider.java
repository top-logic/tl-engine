/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link TrackerProvider} for tests without a server: its places are {@link InMemoryTracker}s.
 *
 * <p>
 * Asking for the {@link #places()} reads the credentials like a request to a server.
 * </p>
 */
public class InMemoryTrackerProvider implements TrackerProvider {

	private final TrackerConnectionSettings _settings;

	private final Map<String, InMemoryTracker> _trackers = new LinkedHashMap<>();

	private TopLogicException _failure;

	private String _authorization;

	private int _requests;

	/**
	 * Creates an {@link InMemoryTrackerProvider} without places.
	 */
	public InMemoryTrackerProvider(TrackerConnectionSettings settings) {
		_settings = settings;
	}

	/**
	 * The settings of the connection.
	 */
	public TrackerConnectionSettings settings() {
		return _settings;
	}

	/**
	 * Adds the given place unless it exists.
	 *
	 * @return The tracker of the place.
	 */
	public synchronized InMemoryTracker addPlace(String place) {
		return _trackers.computeIfAbsent(place, name -> new InMemoryTracker(url(), name));
	}

	/**
	 * Sets the failure every following question for the places throws, {@code null} for none.
	 */
	public synchronized void setFailure(TopLogicException failure) {
		_failure = failure;
	}

	/**
	 * The header {@link CredentialProvider#AUTHORIZATION} of the last question for the places.
	 */
	public synchronized String lastAuthorization() {
		return _authorization;
	}

	/**
	 * How often the places were asked for.
	 */
	public synchronized int requests() {
		return _requests;
	}

	@Override
	public String url() {
		return _settings.url();
	}

	@Override
	public synchronized List<String> places() {
		_requests++;
		Map<String, String> headers = new HashMap<>();
		RequestAuthentication request = headers::put;
		_settings.authenticate(request);
		_authorization = headers.get(CredentialProvider.AUTHORIZATION);
		if (_failure != null) {
			throw _failure;
		}
		List<String> result = new ArrayList<>(_trackers.keySet());
		result.sort(null);
		return result;
	}

	@Override
	public synchronized InMemoryTracker tracker(String place) {
		InMemoryTracker existing = _trackers.get(place);
		return existing != null ? existing : new InMemoryTracker(url(), place);
	}

}
