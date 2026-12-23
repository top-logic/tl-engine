/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.scripting;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.util.StopWatch;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.action.AbstractApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertions;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.SearchIndexService;

/**
 * Implementation of {@link WaitForSearchIndexAction}.
 *
 * <p>
 * Waits up to {@link WaitForSearchIndexAction#getMaxSleep()} until the index holds the last
 * revision of the knowledge base, and fails if it does not.
 * </p>
 */
public class WaitForSearchIndexActionOp extends AbstractApplicationActionOp<WaitForSearchIndexAction> {

	/**
	 * Creates a {@link WaitForSearchIndexActionOp} from configuration.
	 */
	@CalledByReflection
	public WaitForSearchIndexActionOp(InstantiationContext context, WaitForSearchIndexAction config) {
		super(context, config);
	}

	@Override
	protected Object processInternal(ActionContext context, Object argument) throws Throwable {
		if (!SearchIndexService.Module.INSTANCE.isActive()) {
			throw ApplicationAssertions.fail(config, "The search index is not active.");
		}
		SearchIndex index = SearchIndexService.getInstance().index();
		long revision = PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
		long maxSleep = Math.max(0, config.getMaxSleep());
		if (!index.awaitRevision(revision, maxSleep)) {
			throw ApplicationAssertions.fail(config, "The search index did not reach revision " + revision
				+ " in " + StopWatch.toStringMillis(maxSleep) + ".");
		}
		return argument;
	}

}
