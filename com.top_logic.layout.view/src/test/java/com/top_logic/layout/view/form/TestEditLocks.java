/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.base.locking.token.I18NConstants;
import com.top_logic.base.locking.token.Token;
import com.top_logic.base.locking.token.Token.Kind;
import com.top_logic.base.locking.token.TokenService;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests {@link EditLocks} with objects whose lock includes the one of another object.
 */
@SuppressWarnings("javadoc")
public class TestEditLocks extends AbstractModelAccessTest {

	private static final long TIMEOUT = 60000;

	/** The validity of the locks a {@link TokenHandler} acquires. */
	private long _timeout = TIMEOUT;

	private final TLObject _a = object("a");

	private final TLObject _b = object("b");

	private final TLObject _c = object("c");

	/** What the lock strategy locks for an object. */
	private final Map<TLObject, List<Token>> _strategy = new HashMap<>();

	private final List<TLObject> _locked = new ArrayList<>();

	/** The locks acquired and released. */
	private final List<String> _log = new ArrayList<>();

	private final EditLocks _locks = new EditLocks(Handler::new);

	public void testSharedObjectLockedOnce() {
		_strategy.put(_a, tokens("a"));
		_locks.acquire("1", _a);
		_locks.acquire("2", _a);
		assertEquals(List.of(_a), _locked);
		_locks.release("1");
		assertEquals(List.of(_a), _locked);
		assertSame(_a, _locks.lockedBy("2"));
		assertNull(_locks.lockedBy("1"));
		_locks.release("2");
		assertEquals(List.of(), _locked);
	}

	public void testIncludedObject() {
		_strategy.put(_a, tokens("a", "b"));
		_strategy.put(_b, tokens("b"));
		_strategy.put(_c, tokens("c"));
		_locks.acquire("1", _a);
		_locks.acquire("2", _b);
		_locks.acquire("3", _c);
		assertEquals("The lock of the first object includes the second one.", List.of(_a, _c), _locked);
		assertSame(_b, _locks.lockedBy("2"));

		_locks.release("1");
		assertEquals("Still needed for the second object.", List.of(_a, _c), _locked);
		_locks.release("2");
		assertEquals(List.of(_c), _locked);
		_locks.releaseAll();
		assertEquals(List.of(), _locked);
		assertNull(_locks.lockedBy("3"));
	}

	public void testNextObjectLockedFirst() {
		_strategy.put(_a, tokens("a"));
		_strategy.put(_b, tokens("b"));
		_locks.acquire("1", _a);
		_locks.acquire("2", _a);
		_locks.acquire("1", _b);
		assertEquals("The second holder still needs the object.", List.of(_a, _b), _locked);
		_locks.acquire("2", _b);
		assertEquals(List.of(_b), _locked);
		assertEquals(List.of("+a", "+b", "-a"), _log);
	}

	/** Of an object locked in part with another one, only the rest is locked. */
	public void testOverlappingObjects() {
		_strategy.put(_a, tokens("a", "common"));
		_strategy.put(_b, tokens("b", "common"));
		EditLocks locks = new EditLocks(TokenHandler::new);
		locks.acquire("1", _a);
		assertHeld("a", "common");
		locks.acquire("2", _b);
		assertHeld("a", "common", "b");

		// The common part stays locked while one of them needs it.
		locks.release("1");
		assertTrue(held().containsAll(Set.of("b", "common")));
		locks.release("2");
		assertHeld();

		// The other way round.
		locks.acquire("1", _a);
		locks.acquire("2", _b);
		locks.release("2");
		assertHeld("a", "common");

		// One holder turning to the other object.
		locks.acquire("1", _b);
		assertSame(_b, locks.lockedBy("1"));
		assertTrue(held().containsAll(Set.of("b", "common")));
		locks.releaseAll();
		assertHeld();
	}

	/** Someone else holds the rest: nothing is acquired. */
	public void testOverlappingObjectLockedByOther() {
		_strategy.put(_a, tokens("a", "common"));
		_strategy.put(_b, tokens("b", "common"));
		EditLocks locks = new EditLocks(TokenHandler::new);
		Lock foreign = Lock.createLock(TIMEOUT, tokens("b"));
		foreign.lock();
		locks.acquire("1", _a);
		assertConflict(() -> locks.acquire("2", _b));
		assertNull(locks.lockedBy("2"));
		foreign.unlock();
		assertHeld("a", "common");
		locks.acquire("2", _b);
		assertHeld("a", "b", "common");
		locks.releaseAll();
	}

	/** Locks that expired are acquired again, unless someone else has the object now. */
	public void testExpired() throws InterruptedException {
		becomeUser(_responsible);
		_strategy.put(_project, tokens("a", "common"));
		_strategy.put(_category, tokens("b", "common"));
		EditLocks locks = new EditLocks(TokenHandler::new);
		_timeout = 1;
		locks.acquire("1", _project);
		locks.acquire("2", _category);
		Thread.sleep(20);
		assertHeld();
		_timeout = TIMEOUT;

		Lock foreign = Lock.createLock(TIMEOUT, tokens("b"));
		foreign.lock();
		String present = conflict(() -> locks.ensureLocked(_category)).getErrorKey().getKey();
		assertEquals(com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT_OWN.getKey(), present);
		// The user edits another object: the message names the one that is locked.
		for (TLObject edited : new TLObject[] { _project, null }) {
			assertEquals(com.top_logic.layout.view.I18NConstants.ERROR_LOCK_CONFLICT_OWN__TYPE_OBJECT.getKey(),
				conflict(() -> locks.ensureLocked(edited)).getErrorKey().getKey());
		}
		foreign.unlock();
		locks.ensureLocked(_project);
		assertHeld("a", "b", "common");
		locks.releaseAll();
		assertHeld();
	}

	/** What a dialog locks stays locked until the outer edit ends. */
	public void testNestedLocks() {
		_strategy.put(_a, tokens("a"));
		_strategy.put(_b, tokens("b"));
		_strategy.put(_c, tokens("c"));
		_locks.acquire("form", _a);
		EditLocks dialog = new EditLocks(_locks);
		dialog.acquire("1", _a);
		dialog.acquire("1", _b);
		assertSame(_b, dialog.lockedBy("1"));
		EditLocks inner = new EditLocks(dialog);
		inner.acquire("1", _c);
		inner.releaseAll();
		dialog.releaseAll();
		_locks.release("form");
		assertEquals(List.of(_a, _b, _c), _locked);
		_locks.releaseAll();
		assertEquals(List.of(), _locked);
	}

	/** The object edited in a dialog stays locked only after the dialog was confirmed. */
	public void testEditedObject() {
		_strategy.put(_a, tokens("a"));
		_strategy.put(_b, tokens("b"));
		_locks.acquire("form", _a);

		EditLocks dialog = new EditLocks(_locks);
		dialog.lockEdited(_a);
		dialog.lockEdited(_b);
		assertEquals(List.of(_a, _b), _locked);
		dialog.releaseAll();
		assertEquals(List.of(_a), _locked);

		dialog = new EditLocks(_locks);
		dialog.lockEdited(_b);
		EditLocks inner = new EditLocks(dialog);
		inner.lockEdited(_b);
		inner.releaseAll();
		assertEquals(List.of(_a, _b), _locked);

		inner = new EditLocks(dialog);
		inner.lockEdited(_b);
		inner.confirm();
		inner.releaseAll();
		assertEquals(List.of(_a, _b), _locked);
		dialog.releaseAll();
		assertEquals(List.of(_a), _locked);

		dialog = new EditLocks(_locks);
		dialog.lockEdited(_b);
		dialog.confirm();
		dialog.releaseAll();
		assertEquals(List.of(_a, _b), _locked);
		_locks.releaseAll();
		assertEquals(List.of(), _locked);
	}

	private static void assertConflict(Runnable action) {
		conflict(action);
	}

	private static TopLogicException conflict(Runnable action) {
		try {
			action.run();
		} catch (TopLogicException ex) {
			return ex;
		}
		throw new AssertionError("Someone else holds the lock.");
	}

	private static void assertHeld(String... names) {
		assertEquals(Set.of(names), held());
	}

	/** Those of the names used in the tests that are locked. */
	private static Set<String> held() {
		return Stream.of("a", "b", "common")
			.filter(name -> TokenService.getInstance().getConflictingLock(tokens(name)) != null)
			.collect(Collectors.toSet());
	}

	private static List<Token> tokens(String... names) {
		return Arrays.stream(names).map(name -> Token.newGlobalToken(Kind.EXCLUSIVE, name)).toList();
	}

	private static TLObject object(String name) {
		return (TLObject) Proxy.newProxyInstance(TestEditLocks.class.getClassLoader(), new Class<?>[] { TLObject.class },
			(self, method, arguments) -> switch (method.getName()) {
				case "equals" -> Boolean.valueOf(self == arguments[0]);
				case "hashCode" -> Integer.valueOf(System.identityHashCode(self));
				case "toString" -> name;
				case "tValid" -> Boolean.TRUE;
				default -> throw new UnsupportedOperationException(method.getName());
			});
	}

	private class Handler implements LockHandler {

		private TLObject _object;

		@Override
		public boolean hasLock() {
			return _object != null;
		}

		@Override
		public Lock getLock() {
			return null;
		}

		@Override
		public void acquireLock(Object model) {
			assertNull(_object);
			for (TLObject other : _locked) {
				for (Token held : _strategy.get(other)) {
					if (_strategy.get(model).stream().anyMatch(token -> token.getKey().equals(held.getKey()))) {
						throw new TopLogicException(I18NConstants.ERROR_LOCK_CONFLICT_OWN);
					}
				}
			}
			_object = (TLObject) model;
			_locked.add(_object);
			_log.add("+" + _object);
		}

		@Override
		public Lock createLock(Object model) {
			return Lock.createLock(1000, _strategy.get(model));
		}

		@Override
		public void releaseLock() {
			_locked.remove(_object);
			_log.add("-" + _object);
			_object = null;
		}

		@Override
		public void updateLock() {
			// Never expires.
		}
	}

	/** Acquires what the strategy defines from the {@link TokenService}. */
	private class TokenHandler implements LockHandler {

		private Lock _lock;

		@Override
		public boolean hasLock() {
			return _lock != null;
		}

		@Override
		public Lock getLock() {
			return _lock;
		}

		@Override
		public void acquireLock(Object model) {
			Lock lock = createLock(model);
			lock.lock();
			_lock = lock;
		}

		@Override
		public Lock createLock(Object model) {
			return Lock.createLock(_timeout, _strategy.get(model));
		}

		@Override
		public void releaseLock() {
			_lock.unlock();
			_lock = null;
		}

		@Override
		public void updateLock() {
			if (!_lock.renew()) {
				throw new TopLogicException(I18NConstants.ERROR_LOCK_CONFLICT_OWN);
			}
		}
	}

	public static Test suite() {
		return suiteWith(TestEditLocks.class, LockService.Module.INSTANCE);
	}

}
