/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.sync.IndexStatus;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link RebuildSearchIndexJob}.
 */
public class TestRebuildSearchIndexJob extends TestCase {

	/**
	 * The rebuild runs as a job: it reports what it does, ends when the new index serves, and
	 * answers with the revision the new index holds.
	 */
	public void testRebuild() {
		SearchIndex index = SearchIndexService.getInstance().index();
		long head = PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
		RecordingMonitor job = new RecordingMonitor();

		ResKey result = new RebuildSearchIndexJob().run(job, List.of());

		IndexStatus status = index.status();
		assertFalse("The job ends when the new index serves.", status.rebuilding());
		assertTrue(status.ready());
		assertTrue(status.indexedRevision() >= head);
		assertEquals(I18NConstants.REBUILT__REVISION.fill(status.indexedRevision()), result);
		assertEquals(List.of(I18NConstants.REBUILDING), job._messages);
		assertEquals("The page is told the status searchStatus() answers.",
			SearchIndexService.getInstance().statusSummary(), SearchIndexStatusSource.currentStatus());
	}

	/**
	 * The suite running the search index service.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestRebuildSearchIndexJob.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, SearchIndexService.Module.INSTANCE));
	}

}
