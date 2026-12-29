/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.embed;

/**
 * Receives the progress of a {@link ModelDownloader#download(DownloadProgress) download} and
 * decides whether it goes on.
 *
 * <p>
 * The download calls both methods in its own thread, after each block it has written.
 * </p>
 */
public interface DownloadProgress {

	/**
	 * A progress that reports nowhere and never cancels.
	 */
	DownloadProgress NONE = new DownloadProgress() {
		// Defaults only.
	};

	/**
	 * Reports how much of a file has arrived.
	 *
	 * @param file
	 *        The name of the file, see {@link ModelFiles.ModelFile#getName()}.
	 * @param done
	 *        The bytes of the file written so far.
	 * @param total
	 *        The size of the file, -1 when the server does not tell it.
	 */
	default void progress(String file, long done, long total) {
		// Reported nowhere.
	}

	/**
	 * Whether the download stops: the file being downloaded is deleted, the files installed before
	 * stay.
	 */
	default boolean isCancelled() {
		return false;
	}

}
