/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.util.regex.Pattern;

import com.top_logic.util.error.TopLogicException;

/**
 * The place of a tracker that keeps the issues of repositories, named {@code <owner>/<repository>}.
 *
 * @param owner
 *        The user or organization the repository belongs to.
 * @param repository
 *        The name of the repository.
 */
public record RepositoryPlace(String owner, String repository) {

	private static final char SEPARATOR = '/';

	/**
	 * The names the servers allow. In particular, the names "." and "..", which would change the path
	 * of a request, are none.
	 */
	private static final Pattern NAME = Pattern.compile("(?!\\.{1,2}$)[A-Za-z0-9._-]+");

	/**
	 * Parses the {@link #name()} of a place.
	 *
	 * @param url
	 *        The URL of the tracker, for the error.
	 * @param place
	 *        The name of the place.
	 * @throws TopLogicException
	 *         If the text does not name a repository, and therefore no place of the tracker.
	 */
	public static RepositoryPlace parse(String url, String place) {
		String name = place.strip();
		int separator = name.indexOf(SEPARATOR);
		if (separator >= 0) {
			String owner = name.substring(0, separator);
			String repository = name.substring(separator + 1);
			if (NAME.matcher(owner).matches() && NAME.matcher(repository).matches()) {
				return new RepositoryPlace(owner, repository);
			}
		}
		throw new TopLogicException(I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(url, place));
	}

	/**
	 * The name of the place: {@code <owner>/<repository>}.
	 */
	public String name() {
		return owner + SEPARATOR + repository;
	}

}
