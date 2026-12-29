/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.util.List;
import java.util.Objects;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.job.JobBody;
import com.top_logic.layout.view.job.JobMonitor;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.sync.IndexStatus;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link JobBody} building the search index anew from all indexed objects, waiting until the new
 * index serves.
 *
 * <p>
 * The current index answers searches and follows commits meanwhile. The job reports how many
 * objects the new index holds of all to index. It ends with the revision the new index holds once
 * it serves, and fails when the index reports an error during the rebuild or is stopped.
 * </p>
 *
 * <p>
 * Used as <code>&lt;start-job job="job"&gt;&lt;body class="com.top_logic.search.view.RebuildSearchIndexJob"/&gt;&lt;/start-job&gt;</code>;
 * the job takes no arguments.
 * </p>
 */
public class RebuildSearchIndexJob implements JobBody {

	/** How long the job waits for the next progress of the index before it looks again. */
	private static final long PROGRESS_WAIT_MILLIS = 1_000;

	/**
	 * Creates the job body; it has no configuration.
	 */
	public RebuildSearchIndexJob() {
		// No configuration.
	}

	/**
	 * Rebuilds the index.
	 *
	 * @return What the user reads when the rebuild has ended: the revision the new index holds.
	 * @throws TopLogicException
	 *         When the search index is not active, it reports an error, or it is stopped before the
	 *         rebuild ends.
	 */
	@Override
	public ResKey run(JobMonitor job, List<Object> arguments) {
		SearchIndex index = SearchIndexService.activeInstance().index();
		String errorBefore = index.status().lastError();
		index.rebuild();
		job.message(I18NConstants.REBUILDING);
		while (true) {
			IndexStatus status = index.status();
			String error = status.lastError();
			if (error != null && !Objects.equals(error, errorBefore)) {
				throw new TopLogicException(I18NConstants.ERROR_REBUILD_FAILED__ERROR.fill(error));
			}
			if (!status.rebuilding()) {
				return I18NConstants.REBUILT__REVISION.fill(status.indexedRevision());
			}
			if (status.buildTotal() > 0) {
				job.progress(status.buildDone(), status.buildTotal());
			} else {
				job.indeterminate();
			}
			if (!index.awaitProgress(PROGRESS_WAIT_MILLIS)) {
				throw new TopLogicException(I18NConstants.ERROR_INDEX_STOPPED);
			}
		}
	}

}
