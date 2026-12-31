/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.dev.tools;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Checks that the method only the model editor needs is no TL-Script function.
 */
public class TestPageFunctionsNotRegistered extends TestCase {

	/** Names of what only the model editor needs. */
	private static final List<String> PAGE_ONLY = List.of(
		"modelPartI18n");

	/** A function every application has, proving that the functions are found at all. */
	private static final List<String> REGISTERED = List.of(
		"toString");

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
