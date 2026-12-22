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

import com.top_logic.layout.view.job.JobBody;
import com.top_logic.search.SearchIndexService;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link RebuildSearchIndexJob}, {@link ModelDownloadJob}, {@link ModelFilesMissing} and
 * {@link SearchIndexStatusSource} in an application without the search index service.
 */
public class TestSearchJobsWithoutService extends TestCase {

	/**
	 * Without the service, the rebuild fails with a message for the user and starts nothing.
	 */
	public void testRebuildWithoutService() throws Exception {
		assertFailsWithoutService(new RebuildSearchIndexJob());
	}

	/**
	 * Without the service, the download fails with a message for the user and starts nothing.
	 */
	public void testDownloadWithoutService() throws Exception {
		assertFailsWithoutService(new ModelDownloadJob());
	}

	/**
	 * Without the service, the download command is hidden.
	 */
	public void testRuleWithoutService() {
		assertTrue(new ModelFilesMissing(null, null).isExecutable(null).isHidden());
	}

	/**
	 * Without the service, there is no status to publish.
	 */
	public void testStatusWithoutService() {
		assertNull(SearchIndexStatusSource.currentStatus());
	}

	private void assertFailsWithoutService(JobBody body) throws Exception {
		assertFalse(SearchIndexService.Module.INSTANCE.isActive());
		RecordingMonitor job = new RecordingMonitor();
		try {
			body.run(job, List.of());
			fail("The job needs the search index.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.search.script.I18NConstants.ERROR_SEARCH_INDEX_NOT_ACTIVE, ex.getErrorKey());
		}
		assertTrue("Nothing was started.", job._messages.isEmpty());
		assertTrue("Nothing was started.", job._progress.isEmpty());
	}

	/**
	 * The suite without the search index service.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestSearchJobsWithoutService.class), ModelService.Module.INSTANCE));
	}

}
