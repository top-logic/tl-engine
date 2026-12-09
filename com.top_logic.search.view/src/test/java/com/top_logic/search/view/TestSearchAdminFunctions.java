/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.view.job.JobMonitor;
import com.top_logic.layout.view.job.JobPhase;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.sync.IndexStatus;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link SearchAdminFunctions}.
 */
public class TestSearchAdminFunctions extends TestCase {

	/**
	 * The rebuild runs as a job: it reports what it does, ends when the new index serves, and
	 * answers with the revision the new index holds.
	 */
	public void testRebuild() {
		SearchIndex index = SearchIndexService.getInstance().index();
		long head = PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
		RecordingMonitor job = new RecordingMonitor();

		ResKey result = SearchAdminFunctions.rebuild(job);

		IndexStatus status = index.status();
		assertFalse("The job ends when the new index serves.", status.rebuilding());
		assertTrue(status.ready());
		assertTrue(status.indexedRevision() >= head);
		assertEquals(I18NConstants.REBUILT__REVISION.fill(status.indexedRevision()), result);
		assertEquals(List.of(I18NConstants.REBUILDING), job._messages);
	}

	/**
	 * A minimal {@link JobMonitor} recording the messages of the job.
	 */
	static class RecordingMonitor implements JobMonitor {

		final List<ResKey> _messages = new ArrayList<>();

		@Override
		public void setPhases(List<JobPhase> phases) {
			// Not recorded.
		}

		@Override
		public void beginPhase(String name) {
			// Not recorded.
		}

		@Override
		public void progress(double done, double total) {
			assertTrue("Progress stays in its bounds.", done >= 0 && done <= total);
		}

		@Override
		public void fraction(double fraction) {
			// Not recorded.
		}

		@Override
		public void indeterminate() {
			// Not recorded.
		}

		@Override
		public void message(ResKey message) {
			_messages.add(message);
		}

		@Override
		public void checkCancelled() {
			// Never cancelled.
		}

		@Override
		public void uncancelable() {
			// Not recorded.
		}
	}

	/**
	 * The suite running the search index service.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestSearchAdminFunctions.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, SearchIndexService.Module.INSTANCE));
	}

}
