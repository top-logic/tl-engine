/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.locking.token;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.AbstractCollection;
import java.util.Collection;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.locking.token.Token.Kind;
import com.top_logic.basic.DateUtil;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a {@link PersistentTokenService} hands out no conflicting {@link Token}s to
 * transactions running at the same time.
 * 
 * <p>
 * Each test stops the transaction of a first request before its commit, starts a second request and
 * lets the first one continue afterwards.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestPersistentTokenService extends BasicTestCase {

	private static final String LOCK_TABLE = "TL_LOCK";

	private static final String TOKEN_TABLE = "TL_LOCK_TOKEN";

	private static final String NAME_1 = TestPersistentTokenService.class.getSimpleName() + "1";

	private static final String NAME_2 = TestPersistentTokenService.class.getSimpleName() + "2";

	/** Time in milliseconds given to a request to reach the rows used by the other transaction. */
	private static final long WAIT_OBSERVATION = 500;

	/** Time in milliseconds after which a request is considered to hang. */
	private static final long TIMEOUT = 30000;

	private TokenService _service;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_service = TokenService.getInstance();
		assertInstanceof(_service, PersistentTokenService.class);
		clearTables();
	}

	@Override
	protected void tearDown() throws Exception {
		clearTables();
		_service = null;
		super.tearDown();
	}

	private static void clearTables() throws SQLException {
		ConnectionPool pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		PooledConnection connection = pool.borrowWriteConnection();
		try (Statement statement = connection.createStatement()) {
			for (String table : List.of(TOKEN_TABLE, LOCK_TABLE)) {
				statement.executeUpdate("DELETE FROM " + pool.getSQLDialect().tableRef(table));
			}
			connection.commit();
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Two exclusive requests for an object without lock.
	 */
	public void testExclusiveRequests() throws Exception {
		assertOnlyFirstSucceeds(token(Kind.EXCLUSIVE), token(Kind.EXCLUSIVE));
	}

	/**
	 * Two exclusive requests for an object whose exclusive lock has expired.
	 */
	public void testExclusiveRequestsAfterExpiration() throws Exception {
		_service.acquire(expired(), List.of(token(Kind.EXCLUSIVE)));

		assertOnlyFirstSucceeds(token(Kind.EXCLUSIVE), token(Kind.EXCLUSIVE));
	}

	/**
	 * A shared and an exclusive request for an object whose shared lock has expired.
	 */
	public void testExclusiveDuringSharedRequest() throws Exception {
		_service.acquire(expired(), List.of(token(Kind.SHARED)));

		assertOnlyFirstSucceeds(token(Kind.SHARED), token(Kind.EXCLUSIVE));
	}

	private void assertOnlyFirstSucceeds(Token first, Token second) throws Exception {
		AtomicReference<Boolean> firstAcquired = new AtomicReference<>();
		AtomicReference<Boolean> secondAcquired = new AtomicReference<>();

		StoppingTokens firstTokens = new StoppingTokens(1, first);
		runConcurrently(firstTokens,
			() -> firstAcquired.set(tryAcquire(firstTokens)),
			() -> secondAcquired.set(tryAcquire(List.of(second))));

		assertEquals("First request succeeds.", Boolean.TRUE, firstAcquired.get());
		assertEquals("Second request is refused.", Boolean.FALSE, secondAcquired.get());
		assertTrue(_service.allValid(List.of(first)));
	}

	/**
	 * A shared token requested while the last other one is released protects the object.
	 */
	public void testSharedRequestDuringRelease() throws Exception {
		Token released = token(Kind.SHARED);
		_service.acquire(valid(), List.of(released));

		Token requested = token(Kind.SHARED);
		StoppingTokens releasedTokens = new StoppingTokens(1, released);
		runConcurrently(releasedTokens,
			() -> _service.release(releasedTokens),
			() -> _service.acquire(valid(), List.of(requested)));

		assertFalse(_service.allValid(List.of(released)));
		assertTrue(_service.allValid(List.of(requested)));
		assertFalse("Exclusive token handed out while a shared one is held.",
			tryAcquire(List.of(token(Kind.EXCLUSIVE))));
	}

	/**
	 * Two requests locking the same objects in opposite order both succeed.
	 */
	public void testOppositeOrder() throws Exception {
		_service.acquire(valid(), List.of(token(Kind.SHARED), token(Kind.SHARED, NAME_2)));

		StoppingTokens first = new StoppingTokens(1, token(Kind.SHARED), token(Kind.SHARED, NAME_2));
		StoppingTokens second = new StoppingTokens(1, token(Kind.SHARED, NAME_2), token(Kind.SHARED));

		TestFuture firstResult = inParallel(() -> _service.acquire(valid(), first));
		TestFuture secondResult = inParallel(() -> _service.acquire(valid(), second));
		try {
			first.awaitStopped();
			second.awaitStopped();
		} finally {
			first.resume();
			second.resume();
		}
		firstResult.check("First request failed.", TIMEOUT);
		secondResult.check("Second request failed.", TIMEOUT);

		assertTrue(_service.allValid(first));
		assertTrue(_service.allValid(second));
	}

	/**
	 * Runs the first request until its transaction stops before its end, starts the second request
	 * and lets the first one continue.
	 */
	private void runConcurrently(StoppingTokens firstTokens, Execution first, Execution second) throws Exception {
		TestFuture firstResult = inParallel(first);
		TestFuture secondResult;
		try {
			firstTokens.awaitStopped();
			secondResult = inParallel(second);
			Thread.sleep(WAIT_OBSERVATION);
		} finally {
			firstTokens.resume();
		}
		firstResult.check("First request failed.", TIMEOUT);
		secondResult.check("Second request failed.", TIMEOUT);
	}

	private boolean tryAcquire(Collection<Token> tokens) {
		try {
			_service.acquire(valid(), tokens);
			return true;
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_LOCK_CONFLICT, ex.getErrorKey());
			return false;
		}
	}

	private static Token token(Kind kind) {
		return token(kind, NAME_1);
	}

	private static Token token(Kind kind, String name) {
		return Token.newGlobalToken(kind, name);
	}

	private static Date valid() {
		return new Date(System.currentTimeMillis() + DateUtil.HOUR_MILLIS);
	}

	private static Date expired() {
		return new Date(System.currentTimeMillis() - DateUtil.HOUR_MILLIS);
	}

	/**
	 * Tokens whose iteration stops after a given number of tokens until it is told to
	 * {@link #resume()}.
	 * 
	 * <p>
	 * Since the {@link TokenService} iterates over the tokens within its transaction, the changes for
	 * the tokens already delivered are made but not yet committed at this time.
	 * </p>
	 */
	private static class StoppingTokens extends AbstractCollection<Token> {

		private final int _stopAfter;

		private final List<Token> _tokens;

		private final CountDownLatch _stopped = new CountDownLatch(1);

		private final CountDownLatch _resumed = new CountDownLatch(1);

		StoppingTokens(int stopAfter, Token... tokens) {
			_stopAfter = stopAfter;
			_tokens = List.of(tokens);
		}

		void awaitStopped() throws InterruptedException {
			assertTrue("Transaction did not start in time.", _stopped.await(TIMEOUT, TimeUnit.MILLISECONDS));
		}

		void resume() {
			_resumed.countDown();
		}

		@Override
		public int size() {
			return _tokens.size();
		}

		@Override
		public Iterator<Token> iterator() {
			return new Iterator<>() {

				private int _delivered;

				@Override
				public boolean hasNext() {
					if (_delivered == _stopAfter) {
						stop();
					}
					return _delivered < _tokens.size();
				}

				@Override
				public Token next() {
					return _tokens.get(_delivered++);
				}
			};
		}

		void stop() {
			_stopped.countDown();
			try {
				assertTrue("Transaction not resumed in time.", _resumed.await(TIMEOUT, TimeUnit.MILLISECONDS));
			} catch (InterruptedException ex) {
				throw new RuntimeException(ex);
			}
		}
	}

	public static Test suite() {
		return KBSetup.getKBTest(TestPersistentTokenService.class, (testCase, suiteName) -> {
			TestSuite suite = new TestSuite(testCase);
			suite.setName(suiteName);
			return ServiceTestSetup.createSetup(suite, TokenService.Module.INSTANCE);
		});
	}

}
