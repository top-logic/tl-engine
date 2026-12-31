/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.util.error.TopLogicException;

/**
 * An issue tracker reached with the credentials of a connection, created by the
 * {@link TrackerProviderType} of its server.
 *
 * <p>
 * The issues of a tracker live in places, e.g. repositories, projects or components. The issues of
 * one place are reached through {@link #tracker(String)}.
 * </p>
 */
public interface TrackerProvider {

	/**
	 * The URL of the server; no secret.
	 */
	String url();

	/**
	 * The places of the tracker the credentials can see.
	 *
	 * @return The names of the places, sorted.
	 * @throws TopLogicException
	 *         If the tracker cannot be reached, rejects the credentials, or does not let them see
	 *         the places; the error names the reason.
	 */
	List<String> places();

	/**
	 * The issues of the given place of the tracker.
	 *
	 * <p>
	 * Creating the {@link IssueTracker} does not contact the server; its operations refuse a place
	 * the tracker does not have.
	 * </p>
	 *
	 * @param place
	 *        The name of the place, one of the {@link #places()}.
	 * @return The issues of the place.
	 * @throws TopLogicException
	 *         If the text cannot be the name of a place of the tracker.
	 */
	IssueTracker tracker(String place);

	/**
	 * Why the issues of the given place cannot be reached: the tracker cannot be asked (see
	 * {@link #places()}) or has no such place.
	 *
	 * @param place
	 *        The name of the place.
	 * @return The problem, {@code null} if the place is one of the {@link #places()}.
	 */
	default ResKey checkPlace(String place) {
		List<String> places;
		try {
			places = places();
		} catch (TopLogicException ex) {
			return ex.getErrorKey();
		}
		return places.contains(place) ? null
			: I18NConstants.ERROR_UNKNOWN_PLACE__PLACE_TRACKER_PLACES.fill(place, url(), String.join(", ", places));
	}

}
