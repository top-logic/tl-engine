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

import junit.framework.TestCase;

import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.base.locking.token.I18NConstants;
import com.top_logic.base.locking.token.Token;
import com.top_logic.base.locking.token.Token.Kind;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests {@link EditLocks} with objects whose lock includes the one of another object.
 */
@SuppressWarnings("javadoc")
public class TestEditLocks extends TestCase {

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

	/** The lock of the object before stands in the way of the next one. */
	public void testOverlappingObjects() {
		_strategy.put(_a, tokens("a", "shared"));
		_strategy.put(_b, tokens("b", "shared"));
		_locks.acquire("1", _a);
		_locks.acquire("1", _b);
		assertEquals(List.of(_b), _locked);
		assertSame(_b, _locks.lockedBy("1"));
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

}
