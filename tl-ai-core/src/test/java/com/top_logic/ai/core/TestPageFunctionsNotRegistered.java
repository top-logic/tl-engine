/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Checks that the methods only a single page of this module needs are no TL-Script functions, while
 * the functions of general use beside them are.
 */
public class TestPageFunctionsNotRegistered extends TestCase {

	/** Names of what only the security page or the sign-in dialog needs. */
	private static final List<String> PAGE_ONLY = List.of(
		"aiToolAccessState", "aiToolAccessRunning", "aiToolAccessPending", "aiToolAccessService",
		"mcpSignInLabel");

	/** Functions a script calls. */
	private static final List<String> REGISTERED = List.of(
		"aiToolAccessCatalog", "aiToolAccessToolName", "aiToolAccessToolDescription",
		"aiToolAccessToolGroup", "aiToolAccessToolRisk", "aiToolAccessToolGroupSource",
		"aiToolAccessToolReachableFor", "aiToolAccessToolUnclassified", "aiToolAccessRiskLabel",
		"aiToolAccessRiskNeedsCare", "aiToolAccessSubjects", "aiToolAccessSubjectLabel",
		"aiToolAccessRunModes", "aiToolAccessRunModeLabel", "aiToolAccessReport",
		"aiToolAccessHeldRoles", "aiToolAccessRows", "aiToolAccessChildren", "aiToolAccessRowLabel",
		"aiToolAccessRowAllowed", "aiToolAccessRowVerdict", "aiToolAccessRowRisk",
		"aiToolAccessRowCount", "aiToolAccessRowProvenance", "aiToolAccessNotes",
		"aiToolAccessNoteText", "aiToolAccessNoteWarning", "mcpSignInAvailable", "mcpSignInServers",
		"mcpSignInTakesToken", "mcpSignInHint");

	/** Asks the {@link SearchBuilder} for the names. */
	public void testRegistration() {
		List<String> functions = SearchBuilder.getInstance().getMethodNames();
		assertEquals(List.of(), PAGE_ONLY.stream().filter(functions::contains).toList());
		assertEquals(List.of(), REGISTERED.stream().filter(name -> !functions.contains(name)).toList());
	}

	/** The suite of tests. */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestPageFunctionsNotRegistered.class), TypeIndex.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE));
	}

}
