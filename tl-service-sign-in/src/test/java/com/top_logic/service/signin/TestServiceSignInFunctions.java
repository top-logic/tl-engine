/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Checks which methods are TL-Script functions: those of {@link ServiceSignInFunctions}, but not the
 * label of {@link ServiceSignInPage}, which only the dialog needs.
 */
public class TestServiceSignInFunctions extends TestCase {

	/** Asks the {@link SearchBuilder} for the names. */
	public void testRegistration() {
		List<String> functions = SearchBuilder.getInstance().getMethodNames().stream()
			.filter(name -> name.startsWith("serviceSignIn")).sorted().toList();
		assertEquals(List.of("serviceSignInAvailable", "serviceSignInHint", "serviceSignInServices",
			"serviceSignInTakesAccount", "serviceSignInTakesPassword", "serviceSignInTakesSharedAccount",
			"serviceSignInTakesToken"), functions);
	}

	/** The suite of tests. */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestServiceSignInFunctions.class), TypeIndex.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE));
	}

}
