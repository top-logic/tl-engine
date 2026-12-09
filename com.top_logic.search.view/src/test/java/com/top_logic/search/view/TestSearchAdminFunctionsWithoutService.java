/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.search.SearchIndexService;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link SearchAdminFunctions} in an application without the search index service.
 */
public class TestSearchAdminFunctionsWithoutService extends TestCase {

	/**
	 * Without the service, the rebuild fails with a message for the user and starts nothing.
	 */
	public void testRebuildWithoutService() {
		assertFalse(SearchIndexService.Module.INSTANCE.isActive());
		TestSearchAdminFunctions.RecordingMonitor job = new TestSearchAdminFunctions.RecordingMonitor();
		try {
			SearchAdminFunctions.rebuild(job);
			fail("The rebuild needs the search index.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.search.script.I18NConstants.ERROR_SEARCH_INDEX_NOT_ACTIVE, ex.getErrorKey());
		}
		assertTrue("Nothing was started.", job._messages.isEmpty());
	}

	/**
	 * The suite without the search index service.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestSearchAdminFunctionsWithoutService.class), ModelService.Module.INSTANCE));
	}

}
