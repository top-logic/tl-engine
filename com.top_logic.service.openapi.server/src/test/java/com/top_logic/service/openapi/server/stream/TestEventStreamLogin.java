/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.time.Clock;
import java.util.Date;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.service.openapi.server.RequestProcessing;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.accesstoken.AccessTokenAuthentication;
import com.top_logic.service.openapi.server.authentication.accesstoken.AccessTokenFixture;
import com.top_logic.service.openapi.server.stream.EventStreams.Intervals;

/**
 * Test that an {@link EventStream} ends, when the login of its client has become invalid.
 */
@SuppressWarnings("javadoc")
public class TestEventStreamLogin extends BasicTestCase {

	private final AccessTokenFixture _tokens = new AccessTokenFixture();

	private EventStreams _streams;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_streams = new EventStreams(10, 10, Clock.systemUTC(), new Intervals(20, 20, 3_600_000, 3_600_000));
	}

	@Override
	protected void tearDown() throws Exception {
		_streams.shutDown();
		assertEquals(0, _streams.size());
		setLocked(false);
		_tokens.revokeAll();
		super.tearDown();
	}

	public void testLockedAccount() throws Exception {
		assertEndsAfter(_tokens.create(AccessTokenFixture.SUBMIT), () -> setLocked(true));
	}

	public void testRevokedToken() throws Exception {
		assertEndsAfter(_tokens.create(AccessTokenFixture.SUBMIT), _tokens::revokeAll);
	}

	public void testExpiredToken() throws Exception {
		String token = _tokens.create(AccessTokenFixture.SUBMIT);
		assertEndsAfter(token, () -> AccessTokenFixture.expire(token));
	}

	/** Opening a stream uses the token, checking the login again and again does not. */
	public void testRepeatedCheckIsNoUse() throws Exception {
		String token = _tokens.create(AccessTokenFixture.SUBMIT);
		assertNull(AccessTokenFixture.lastUsed(token));

		StreamClient client = client(token);
		process(client);
		assertNotNull(AccessTokenFixture.lastUsed(token));

		AccessTokenFixture.setLastUsed(token, new Date(0));
		client.awaitReceived(15);
		assertEquals(new Date(0), AccessTokenFixture.lastUsed(token));
	}

	/** An account that is locked from the start gets no stream. */
	public void testLockedBefore() throws Exception {
		setLocked(true);
		StreamClient client = client(_tokens.create(AccessTokenFixture.SUBMIT));
		try {
			process(client);
			fail("The account is locked.");
		} catch (AuthenticationFailure ex) {
			assertFalse(client.isStarted());
		}
	}

	private void assertEndsAfter(String token, Runnable change) throws Exception {
		StreamClient client = client(token);
		process(client);
		// The login has been checked several times.
		client.awaitReceived(5);
		assertFalse(client.isCompleted());
		change.run();
		client.awaitCompleted();
	}

	private static StreamClient client(String token) {
		return new StreamClient().header(AuthorizationUtil.AUTHORIZATION_HEADER_NAME,
			AccessTokenAuthentication.headerValue(token));
	}

	private void process(StreamClient client) throws Exception {
		EventStreamMethod method =
			new EventStreamMethod("/events", List.of(), false, 3_600_000, () -> _streams);
		RequestProcessing.process(method, authenticator(), client.request(), client.response());
	}

	private static Authenticator authenticator() {
		AccessTokenAuthentication.Config<?> config =
			TypedConfiguration.newConfigItem(AccessTokenAuthentication.Config.class);
		config.setDomain("tokens");
		config.setScopePrefix(AccessTokenFixture.MY_ENDPOINT);
		return TypedConfigUtil.createInstance(config).createAuthenticator(List.of());
	}

	private static void setLocked(boolean value) {
		ThreadContext.inSystemContext(TestEventStreamLogin.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				AccessTokenFixture.owner().setLocked(value);
				tx.commit();
			}
			return null;
		});
	}

	/** Suite of the tests. */
	public static Test suite() {
		return AccessTokenFixture.suite(TestEventStreamLogin.class, SchedulerService.Module.INSTANCE);
	}

}
