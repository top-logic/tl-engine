/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.component.configuration;

import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.basic.Command;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Test for {@link LoginDialogDeadline}.
 */
public class TestLoginDialogDeadline extends BasicTestCase {

	private final AtomicInteger _discarded = new AtomicInteger();

	private final Command _discard = context -> {
		_discarded.incrementAndGet();
		return HandlerResult.DEFAULT_RESULT;
	};

	/**
	 * Before the deadline the login continues.
	 */
	public void testInTime() {
		HandlerResult result = LoginDialogDeadline.check(LoginDeadline.NONE, null, _discard, account());

		assertTrue(result.isSuccess());
		assertEquals(0, _discarded.get());
	}

	/**
	 * After the deadline the dialog is closed and the login is refused.
	 */
	public void testExpired() {
		LoginDeadline expired = LoginDeadline.after(System.currentTimeMillis() - 1000, 10);

		HandlerResult result = LoginDialogDeadline.check(expired, null, _discard, account());

		assertFalse(result.isSuccess());
		assertTrue(result.getEncodedErrors().contains(expired.getExpiredMessage()));
		assertEquals(1, _discarded.get());
	}

	private static Person account() {
		return ThreadContext.inSystemContext(TestLoginDialogDeadline.class, () -> PersonManager.getManager().getRoot());
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestLoginDialogDeadline.class));
	}

}
