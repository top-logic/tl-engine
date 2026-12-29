/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.script;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.SearchIndexService;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Without an active {@link SearchIndexService} the TL-Script functions of the index fail with a
 * message for the user.
 */
public class TestSearchScriptFunctionsWithoutService extends BasicTestCase {

	/** {@code searchIndex} fails with the message that the index is not active. */
	public void testSearchFails() throws Exception {
		assertNotActive("x -> searchIndex(\"pump\")");
	}

	/** {@code searchStatus} fails with the message that the index is not active. */
	public void testStatusFails() throws Exception {
		assertNotActive("x -> searchStatus()");
	}

	private static void assertNotActive(String script) throws Exception {
		assertFalse(SearchIndexService.Module.INSTANCE.isActive());
		try {
			TestSearchScriptFunctions.run(script, null);
			fail("Without the service the function must fail.");
		} catch (RuntimeException ex) {
			assertEquals(I18NConstants.ERROR_SEARCH_INDEX_NOT_ACTIVE, errorKey(ex));
		}
	}

	private static ResKey errorKey(Throwable ex) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			if (cause instanceof TopLogicException error) {
				return error.getErrorKey();
			}
		}
		throw new AssertionError("No message for the user.", ex);
	}

	/** The knowledge base with the test model, accounts and TL-Script, but no search index. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestSearchScriptFunctionsWithoutService.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE));
	}

}
