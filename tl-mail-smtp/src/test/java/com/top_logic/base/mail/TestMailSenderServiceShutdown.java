/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.mail;

import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.LiveThreads;

/**
 * Test that {@link MailSenderService} ends the eviction of idle connections of its pool of
 * connections to the mail server when it shuts down.
 *
 * <p>
 * The pool evicts through a timer thread of the pool library that lives as long as a pool with
 * eviction is open. The suite starts only what the service depends on and thereby no other service
 * with such a pool, so that thread lives exactly as long as the pool of the service.
 * </p>
 */
public class TestMailSenderServiceShutdown extends BasicTestCase {

	/**
	 * Name prefix of the thread of a {@link java.util.Timer} without a name of its own, which the
	 * pool library evicts with.
	 */
	private static final String TIMER_THREAD_PREFIX = "Timer-";

	/**
	 * The eviction thread lives while the service runs and has ended after its shutdown, also
	 * after a restart.
	 */
	public void testShutdownEndsTheEvictionOfThePool() throws Exception {
		LiveThreads timers = LiveThreads.withPrefix(TIMER_THREAD_PREFIX);
		Set<Thread> before = timers.live();

		for (int run = 1; run <= 2; run++) {
			ModuleUtil.INSTANCE.startUp(MailSenderService.Module.INSTANCE);
			try {
				timers.assertSomeStartedSince("The running service evicts idle connections (start " + run + ")",
					before);
			} finally {
				ModuleUtil.INSTANCE.shutDown(MailSenderService.Module.INSTANCE);
			}
			timers.assertNoneStartedSince("The stopped service has closed its pool (start " + run + ")", before);
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestMailSenderServiceShutdown.class, SecretStoreService.Module.INSTANCE));
	}

}
