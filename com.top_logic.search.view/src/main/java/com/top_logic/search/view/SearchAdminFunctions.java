/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.util.Objects;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.job.JobMonitor;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.sync.IndexStatus;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions maintaining the search index of the application in the administration.
 *
 * <p>
 * The status of the index is <code>searchStatus()</code> of <code>tl-search</code>.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #rebuild(JobMonitor)} is called <code>searchAdminRebuild</code>. The functions
 *           change the state of the application and therefore require the operation
 *           {@link FunctionOperations#ADMINISTRATION} in a script evaluated with the access rights
 *           of the current user.
 */
@ScriptPrefix(SearchAdminFunctions.PREFIX)
@RequiresOperation(FunctionOperations.ADMINISTRATION)
public class SearchAdminFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "searchAdmin";

	/** How long the job waits for the next progress of the index before it looks again. */
	private static final long PROGRESS_WAIT_MILLIS = 1_000;

	/**
	 * Builds the search index anew from all indexed objects and waits until the new index serves.
	 *
	 * <p>
	 * The current index answers searches and follows commits meanwhile. The job reports how many
	 * objects the new index holds of all to index. It ends when the new index serves, or fails when
	 * the index reports an error during the rebuild or is stopped.
	 * </p>
	 *
	 * @param job
	 *        The job the rebuild runs in, see <code>start-job</code>.
	 * @return What the user reads when the rebuild has ended: the revision the new index holds.
	 * @throws TopLogicException
	 *         When the search index is not active, it reports an error, or it is stopped before the
	 *         rebuild ends.
	 */
	@Label("Rebuild the search index")
	public static ResKey rebuild(@Mandatory JobMonitor job) {
		SearchIndex index = index();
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

	private static SearchIndex index() {
		if (!SearchIndexService.Module.INSTANCE.isActive()) {
			throw new TopLogicException(com.top_logic.search.script.I18NConstants.ERROR_SEARCH_INDEX_NOT_ACTIVE);
		}
		return SearchIndexService.getInstance().index();
	}

}
