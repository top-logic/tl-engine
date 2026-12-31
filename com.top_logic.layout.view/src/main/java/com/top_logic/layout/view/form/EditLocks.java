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

import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.base.locking.token.Token;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

/**
 * The locks of the objects edited together: in one {@link FormControl}, or with one row of a table
 * editing its rows without a form, see {@link RowByRowEdit}.
 *
 * <p>
 * Every editor is a holder of at most one object. An object with several holders is locked once,
 * until the last of them releases it. Where the lock strategy of the application locks an object
 * together with others, only those {@link Token}s are acquired that are not held already: the edit
 * would stand in its own way otherwise.
 * </p>
 *
 * <p>
 * A dialog that edits on top of another edit has {@link #EditLocks(EditLocks) nested} locks. An
 * object locked there is locked by the outer edit until that edit ends, however the dialog is
 * closed: once confirmed, its changes are unsaved changes of the outer edit. The object the dialog
 * itself edits is locked only as long as the dialog may have changed it: when the dialog is closed
 * without being {@link #confirm() confirmed}, it is released, see {@link #lockEdited(TLObject)}.
 * </p>
 */
public final class EditLocks {

	/**
	 * A locked object.
	 */
	private static final class Entry {

		/** What must be locked for the object. */
		final List<Token> _tokens;

		/** What is locked by this entry: the {@link #_tokens} other entries did not hold. */
		List<Token> _held = List.of();

		/** Holds all {@link #_tokens}, or {@code null}. */
		LockHandler _handler;

		/** Holds {@link #_held} if there is no {@link #_handler}, {@code null} if that is nothing. */
		Lock _lock;

		/** Empty for an object that stays locked only because other entries need its lock. */
		final Set<Object> _holders = Collections.newSetFromMap(new IdentityHashMap<>());

		Entry(List<Token> tokens) {
			_tokens = tokens;
		}

		boolean isLocked() {
			return _handler != null || _lock != null;
		}

		/** Extends the validity of the lock, unless it has expired. */
		boolean renew() {
			if (_handler != null) {
				try {
					_handler.updateLock();
					return true;
				} catch (TopLogicException ex) {
					return false;
				}
			}
			return _lock == null || _lock.renew();
		}

		void unlock() {
			if (_handler != null) {
				_handler.releaseLock();
			} else if (_lock != null) {
				_lock.unlock();
			}
			_handler = null;
			_lock = null;
			_held = List.of();
		}
	}

	private final Supplier<? extends LockHandler> _handlers;

	/** The locks of the edit this one is confirmed into, {@code null} for none. */
	private final EditLocks _outer;

	private final Map<TLObject, Entry> _entries = new LinkedHashMap<>();

	/** The holders of nested locks by their object: they never release it. */
	private final Map<TLObject, Object> _kept = new IdentityHashMap<>();

	/**
	 * The holders of the objects locked by {@link #lockEdited(TLObject)} in the outermost locks, by
	 * their object.
	 */
	private final Map<TLObject, Object> _edited = new IdentityHashMap<>();

	/** The open dialogs, see {@link #openDialog()}. */
	private int _dialogs;

	/** See {@link #setDialogsClosed(Runnable)}. */
	private Runnable _dialogsClosed = () -> {
		// The edit goes on.
	};

	/**
	 * Creates {@link EditLocks}.
	 *
	 * @param handlers
	 *        Creates the handler of a lock. A handler that is given out again while it
	 *        {@link LockHandler#hasLock() holds a lock} only {@link LockHandler#createLock(Object)
	 *        defines} the further locks.
	 */
	EditLocks(Supplier<? extends LockHandler> handlers) {
		_handlers = handlers;
		_outer = null;
	}

	/**
	 * Creates {@link EditLocks} of a dialog.
	 *
	 * @param outer
	 *        The locks of the edit the dialog is confirmed into. They keep each object locked here
	 *        until they are {@link #releaseAll() all released}.
	 */
	EditLocks(EditLocks outer) {
		_handlers = null;
		_outer = outer;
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
		releaseUnused();
	}

	/** The entry of the given object, which is locked if it is not yet. */
	private Entry lock(TLObject object) {
		Entry entry = _entries.get(object);
		if (entry == null) {
			if (_outer != null) {
				_outer.keep(object);
				entry = new Entry(List.of());
			} else {
				entry = new Entry(_handlers.get().createLock(object).getTokens());
				acquireMissing(object, entry);
			}
			_entries.put(object, entry);
		}
		return entry;
	}

	/** Locks the given object until {@link #releaseAll()}. */
	private void keep(TLObject object) {
		if (!_kept.containsKey(object)) {
			Object holder = new Object();
			acquire(holder, object);
			_kept.put(object, holder);
		}
	}

	/**
	 * Locks the object edited in the dialog of these nested locks, until they are
	 * {@link #releaseAll() all released}, or until the outer edit ends, if the dialog is
	 * {@link #confirm() confirmed} before.
	 *
	 * @param object
	 *        The stored object.
	 * @throws TopLogicException
	 *         If someone else has locked the object. A lock of the outer edit is no conflict.
	 */
	void lockEdited(TLObject object) throws TopLogicException {
		if (_edited.containsKey(object)) {
			return;
		}
		Object holder = new Object();
		outermost().acquire(holder, object);
		_edited.put(object, holder);
	}

	/**
	 * Hands what is locked by {@link #lockEdited(TLObject)} over to the outer edit, which holds the
	 * changes of the dialog now.
	 */
	void confirm() {
		if (_edited.isEmpty()) {
			return;
		}
		EditLocks outermost = outermost();
		_edited.forEach((object, holder) -> {
			if (_outer == outermost) {
				outermost.keep(object);
			} else if (_outer._edited.putIfAbsent(object, holder) == null) {
				return;
			}
			outermost.release(holder);
		});
		_edited.clear();
	}

	private EditLocks outermost() {
		EditLocks result = this;
		while (result._outer != null) {
			result = result._outer;
		}
		return result;
	}

	/** Locks what the given entry needs and no other entry holds. */
	private void acquireMissing(TLObject object, Entry entry) {
		LockHandler handler = _handlers.get();
		List<Token> missing = missing(entry, _entries.values());
		if (missing.size() == entry._tokens.size() && !handler.hasLock()) {
			handler.acquireLock(object);
			entry._handler = handler;
		} else if (!missing.isEmpty()) {
			Lock lock = Lock.createLock(handler.createLock(object).getLockTimeout(), missing);
			lock.lock();
			entry._lock = lock;
		}
		entry._held = missing;
	}

	/**
	 * What would have to be locked for the given object in addition to the locks held already.
	 */
	List<Token> missingTokens(TLObject object) {
		return missing(new Entry(_handlers.get().createLock(object).getTokens()), _entries.values());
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
		_entries.get(object)._holders.remove(holder);
		releaseUnused();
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
			if (others.stream().filter(entry -> !entry._holders.isEmpty())
				.allMatch(entry -> missing(entry, others).isEmpty())) {
				_entries.remove(candidate.getKey());
				unused.unlock();
			}
		}
	}

	/**
	 * Extends the validity of all locks. One that has expired is left alone, see
	 * {@link #ensureLocked(TLObject)}.
	 */
	void renew() {
		_entries.values().forEach(Entry::renew);
	}

	/**
	 * Extends the validity of all locks, and acquires those again that have expired.
	 *
	 * @param edited
	 *        The object the user knows to be edited, {@code null} if it needs no lock.
	 * @throws TopLogicException
	 *         If someone else holds one of them now. The message names the object, unless it is the
	 *         edited one.
	 */
	void ensureLocked(TLObject edited) throws TopLogicException {
		for (Map.Entry<TLObject, Entry> locked : _entries.entrySet()) {
			TLObject object = locked.getKey();
			Entry entry = locked.getValue();
			if (!object.tValid()) {
				continue;
			}
			if (entry.isLocked()) {
				if (entry.renew()) {
					continue;
				}
				entry.unlock();
			}
			try {
				acquireMissing(object, entry);
			} catch (TopLogicException ex) {
				throw object == edited ? ex : ViewMessages.namingObject(ex, object);
			}
		}
	}

	/**
	 * Releases everything.
	 */
	void releaseAll() {
		List<Entry> entries = new ArrayList<>(_entries.values());
		_entries.clear();
		_kept.clear();
		entries.forEach(Entry::unlock);
		if (!_edited.isEmpty()) {
			EditLocks outermost = outermost();
			_edited.values().forEach(outermost::release);
			_edited.clear();
		}
	}

	/**
	 * Announces a dialog that may be confirmed into this edit.
	 *
	 * @return To be called when the dialog is closed. A further call has no effect.
	 */
	Runnable openDialog() {
		_dialogs++;
		return new Runnable() {
			private boolean _closed;

			@Override
			public void run() {
				if (_closed) {
					return;
				}
				_closed = true;
				_dialogs--;
				if (_dialogs == 0) {
					_dialogsClosed.run();
				}
			}
		};
	}

	/** Whether a {@link #openDialog() dialog} is open. */
	boolean hasOpenDialog() {
		return _dialogs > 0;
	}

	/**
	 * Sets the action called when the last {@link #openDialog() open dialog} is closed.
	 */
	void setDialogsClosed(Runnable action) {
		_dialogsClosed = action;
	}

	/** What the given entry needs and none of the given ones holds. */
	private static List<Token> missing(Entry entry, Collection<Entry> entries) {
		return entry._tokens.stream().filter(token -> entries.stream()
			.flatMap(other -> other._held.stream())
			.noneMatch(held -> held.getKey().equals(token.getKey())
				&& (held.getKind() == Token.Kind.EXCLUSIVE || token.getKind() == Token.Kind.SHARED)))
			.toList();
	}

}
