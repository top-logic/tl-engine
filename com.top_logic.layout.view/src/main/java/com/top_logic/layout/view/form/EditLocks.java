/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.base.locking.token.Token;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

/**
 * The locks of the objects edited in one {@link FormControl}, each held by a {@link LockHandler} of
 * its own.
 *
 * <p>
 * Every editor of the form is a holder of at most one object. An object with several holders is
 * locked once, until the last of them releases it. An object that the lock of another one includes,
 * because the lock strategy of the application locks both together, is not locked again: the form
 * would stand in its own way.
 * </p>
 */
class EditLocks {

	/**
	 * An object locked by the form.
	 */
	private static final class Entry {

		/** Holds the lock, {@code null} while the locks of other entries include it. */
		LockHandler _handler;

		/** What must be locked for the object. */
		final List<Token> _tokens;

		/** Empty for an object that stays locked only because other entries need its lock. */
		final Set<Object> _holders = Collections.newSetFromMap(new IdentityHashMap<>());

		Entry(List<Token> tokens) {
			_tokens = tokens;
		}

		boolean isIncluded() {
			return _handler == null && !_holders.isEmpty();
		}
	}

	private final Supplier<? extends LockHandler> _handlers;

	private final Map<TLObject, Entry> _entries = new LinkedHashMap<>();

	/**
	 * Creates {@link EditLocks}.
	 *
	 * @param handlers
	 *        Creates the handler of a lock.
	 */
	EditLocks(Supplier<? extends LockHandler> handlers) {
		_handlers = handlers;
	}

	/**
	 * Locks the given object for the given holder, and then releases the one the holder has locked
	 * before, if any.
	 *
	 * @throws TopLogicException
	 *         If someone else has locked the object. The holder then holds nothing.
	 */
	void acquire(Object holder, TLObject object) throws TopLogicException {
		TLObject before = lockedBy(holder);
		if (before == object) {
			return;
		}
		if (before == null) {
			lock(object)._holders.add(holder);
			return;
		}
		Entry entry;
		try {
			entry = lock(object);
		} catch (TopLogicException ex) {
			// The lock of the object before may be what stands in the way.
			release(holder);
			lock(object)._holders.add(holder);
			return;
		}
		Entry left = _entries.get(before);
		entry._holders.add(holder);
		left._holders.remove(holder);
		dropUnlocked(before, left);
		releaseUnused();
	}

	/** The entry of the given object, which is locked if it is not yet. */
	private Entry lock(TLObject object) {
		Entry entry = _entries.get(object);
		if (entry == null) {
			LockHandler handler = _handlers.get();
			entry = new Entry(handler.createLock(object).getTokens());
			if (entry._tokens.isEmpty() || !isIncluded(entry, _entries.values())) {
				handler.acquireLock(object);
				entry._handler = handler;
			}
			_entries.put(object, entry);
		}
		return entry;
	}

	/**
	 * The object the given holder has locked, {@code null} for none.
	 */
	TLObject lockedBy(Object holder) {
		for (Map.Entry<TLObject, Entry> entry : _entries.entrySet()) {
			if (entry.getValue()._holders.contains(holder)) {
				return entry.getKey();
			}
		}
		return null;
	}

	/**
	 * Releases the object the given holder has locked, if any.
	 */
	void release(Object holder) {
		TLObject object = lockedBy(holder);
		if (object == null) {
			return;
		}
		Entry released = _entries.get(object);
		released._holders.remove(holder);
		dropUnlocked(object, released);
		releaseUnused();
	}

	private void dropUnlocked(TLObject object, Entry entry) {
		if (entry._holders.isEmpty() && entry._handler == null) {
			_entries.remove(object);
		}
	}

	/**
	 * Releases the locks without a holder that no other object needs.
	 */
	private void releaseUnused() {
		for (Map.Entry<TLObject, Entry> candidate : new ArrayList<>(_entries.entrySet())) {
			Entry unused = candidate.getValue();
			if (!unused._holders.isEmpty()) {
				continue;
			}
			List<Entry> others = new ArrayList<>(_entries.values());
			others.remove(unused);
			if (others.stream().filter(Entry::isIncluded).allMatch(entry -> isIncluded(entry, others))) {
				_entries.remove(candidate.getKey());
				unused._handler.releaseLock();
			}
		}
	}

	/**
	 * Releases everything.
	 */
	void releaseAll() {
		List<Entry> entries = new ArrayList<>(_entries.values());
		_entries.clear();
		for (Entry entry : entries) {
			if (entry._handler != null) {
				entry._handler.releaseLock();
			}
		}
	}

	/** Whether the locks held for the given entries include everything the given one needs. */
	private static boolean isIncluded(Entry entry, Collection<Entry> entries) {
		return entry._tokens.stream().allMatch(token -> entries.stream()
			.filter(other -> other._handler != null)
			.flatMap(other -> other._tokens.stream())
			.anyMatch(held -> held.getKey().equals(token.getKey())
				&& (held.getKind() == Token.Kind.EXCLUSIVE || token.getKind() == Token.Kind.SHARED)));
	}

}
