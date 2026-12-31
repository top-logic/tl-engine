/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.listen;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import com.top_logic.basic.Logger;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.util.MetaObjectUtils;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.listen.impl.EventBuilder;
import com.top_logic.model.listen.impl.ModelEventSettings;
import com.top_logic.model.util.TLModelUtil;

/**
 * Collects the objects of certain types that are created, changed or deleted by any thread and any
 * cluster node, for an owner that processes them later in a thread of its own.
 *
 * <p>
 * Each commit with a change of an observed object calls the {@link Runnable waker} of the owner. The
 * owner then {@link #takeChanges() takes} the changes. Nothing is loaded and no code of the
 * application is called during the commit, so that commits are not slowed down.
 * </p>
 *
 * <p>
 * Which changes count as changes of an object is defined as for the listeners of a
 * {@link ModelScope}: also setting or removing a reference changes the objects at both of its ends.
 * In contrast to a {@link ModelScope}, an {@link ObjectObserver} belongs to no session, and it does
 * not miss the change of an object that is not in the cache of the {@link KnowledgeBase}.
 * </p>
 *
 * <p>
 * An {@link ObjectObserver} needs no thread. It must be {@link #close() closed}, when it is no
 * longer used.
 * </p>
 */
public class ObjectObserver implements AutoCloseable {

	/**
	 * The changes that happened since they were taken last.
	 *
	 * @param commitNumbers
	 *        The created and changed objects of the observed types that exist in the revision of the
	 *        current session, with the commit number of their last change.
	 * @param deleted
	 *        The keys of the deleted objects. The type of a deleted object without history that was
	 *        not in the cache is unknown. The key of such an object is included, whatever type the
	 *        object had.
	 */
	public record Changes(Map<TLObject, Long> commitNumbers, Set<ObjectKey> deleted) {

		/** No changes. */
		public static final Changes NONE = new Changes(Map.of(), Set.of());

		/** The created and changed objects. */
		public Set<TLObject> objects() {
			return commitNumbers.keySet();
		}

		/** Whether nothing has changed. */
		public boolean isEmpty() {
			return commitNumbers.isEmpty() && deleted.isEmpty();
		}

	}

	private final ModelEventSettings _settings;

	private final Runnable _waker;

	private final UpdateListener _listener = this::notifyUpdate;

	private volatile Set<TLStructuredType> _types;

	private volatile boolean _closed;

	/**
	 * The keys of the changed objects with the commit number of their last change.
	 *
	 * <p>
	 * Guarded by synchronizing on the map itself.
	 * </p>
	 */
	private final Map<ObjectKey, Long> _pending = new HashMap<>();

	private ObjectObserver(ModelEventSettings settings, Collection<? extends TLStructuredType> types,
			Runnable waker) {
		_settings = settings;
		_types = Set.copyOf(types);
		_waker = waker;
	}

	/**
	 * Starts observing objects.
	 *
	 * @param settings
	 *        The observed {@link KnowledgeBase} and the rules for changes of references.
	 * @param types
	 *        The observed types, see {@link #setTypes(Collection)}.
	 * @param waker
	 *        Called after each commit that may have changed an observed object. The call happens in
	 *        the committing thread, while all other commits wait: The waker must return at once, and
	 *        must neither access objects nor commit anything. It may also be called, if it turns out
	 *        later that no observed object has changed.
	 */
	public static ObjectObserver observe(ModelEventSettings settings, Collection<? extends TLStructuredType> types,
			Runnable waker) {
		ObjectObserver result = new ObjectObserver(settings, types, waker);
		settings.kb().addUpdateListener(result._listener);
		return result;
	}

	/**
	 * The observed types.
	 */
	public Set<TLStructuredType> getTypes() {
		return _types;
	}

	/**
	 * Sets the types whose objects are observed, including the objects of their specializations.
	 *
	 * <p>
	 * Changes that happened before to objects of an added type are not reported.
	 * </p>
	 */
	public void setTypes(Collection<? extends TLStructuredType> types) {
		_types = Set.copyOf(types);
	}

	/**
	 * Returns the changes that happened since the last call.
	 *
	 * <p>
	 * Only changes that are visible in the current session are returned. A later change is kept until
	 * the {@link com.top_logic.knowledge.service.HistoryManager#updateSessionRevision() revision of
	 * the session is updated}. The owner should therefore update it, after it was woken up and before
	 * it calls this method.
	 * </p>
	 */
	public Changes takeChanges() {
		KnowledgeBase kb = _settings.kb();
		Map<ObjectKey, Long> changes = takePending(kb.getHistoryManager().getSessionRevision());
		if (changes.isEmpty()) {
			return Changes.NONE;
		}
		try {
			return resolve(changes);
		} catch (RuntimeException ex) {
			// E.g. the database is not available: The changes are still to be processed.
			synchronized (_pending) {
				changes.forEach((key, commitNumber) -> _pending.merge(key, commitNumber, Math::max));
			}
			throw ex;
		}
	}

	/**
	 * Forgets the changes that {@link #takeChanges()} would return, without loading the objects.
	 *
	 * <p>
	 * For an owner that only needs to know, that something has changed.
	 * </p>
	 *
	 * @return Whether there were any changes. Also <code>true</code>, if it turns out only when loading
	 *         the changed objects that none of them is observed.
	 */
	public boolean discardChanges() {
		return !takePending(_settings.kb().getHistoryManager().getSessionRevision()).isEmpty();
	}

	private Changes resolve(Map<ObjectKey, Long> changes) {
		Map<ObjectKey, KnowledgeItem> existing = new HashMap<>();
		for (KnowledgeItem item : KBUtils.bulkLoad(_settings.kb(), changes.keySet())) {
			// A deleted object may still be in the cache.
			if (item.isAlive()) {
				existing.put(item.tId(), item);
			}
		}

		Map<TLObject, Long> objects = new HashMap<>();
		Set<ObjectKey> deleted = new HashSet<>();
		for (Entry<ObjectKey, Long> change : changes.entrySet()) {
			ObjectKey key = change.getKey();
			KnowledgeItem item = existing.get(key);
			if (item == null) {
				if (wasObserved(key, change.getValue())) {
					deleted.add(key);
				}
			} else if (isObserved(item)) {
				objects.put(item.getWrapper(), change.getValue());
			}
		}
		return new Changes(objects, deleted);
	}

	private Map<ObjectKey, Long> takePending(long sessionRevision) {
		Map<ObjectKey, Long> result = new HashMap<>();
		synchronized (_pending) {
			for (Iterator<Entry<ObjectKey, Long>> it = _pending.entrySet().iterator(); it.hasNext();) {
				Entry<ObjectKey, Long> entry = it.next();
				if (entry.getValue() <= sessionRevision) {
					result.put(entry.getKey(), entry.getValue());
					it.remove();
				}
			}
		}
		return result;
	}

	/**
	 * Ends the observation. Later commits no longer call the waker.
	 */
	@Override
	public void close() {
		_closed = true;
		_settings.kb().removeUpdateListener(_listener);
		synchronized (_pending) {
			_pending.clear();
		}
	}

	private void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
		try {
			if (addChanges(event)) {
				_waker.run();
			}
		} catch (RuntimeException ex) {
			// The data is stored, and the other listeners must still be notified.
			Logger.error("Failed to process the changes of commit '" + event.getCommitNumber() + "'.", ex,
				ObjectObserver.class);
		}
	}

	/**
	 * Remembers the relevant changes of the given event.
	 *
	 * @return Whether there are any.
	 */
	private boolean addChanges(UpdateEvent event) {
		if (_closed || _types.isEmpty()) {
			return false;
		}
		Set<ObjectKey> changed = new HashSet<>();
		addObserved(changed, event.getCreatedObjects());
		addObserved(changed, event.getUpdatedObjects());
		addReferenceEnds(changed, event);
		addDeleted(changed, event);
		if (changed.isEmpty()) {
			return false;
		}

		Long commitNumber = event.getCommitNumber();
		synchronized (_pending) {
			if (_closed) {
				return false;
			}
			for (ObjectKey key : changed) {
				_pending.put(key, commitNumber);
			}
		}
		return true;
	}

	private void addObserved(Set<ObjectKey> result, Map<ObjectKey, KnowledgeItem> items) {
		for (Entry<ObjectKey, KnowledgeItem> entry : items.entrySet()) {
			ObjectKey key = entry.getKey();
			if (isObject(key) && mayBeObserved(entry.getValue())) {
				result.add(key);
			}
		}
	}

	private void addReferenceEnds(Set<ObjectKey> result, UpdateEvent event) {
		Set<ObjectKey> ends = new HashSet<>();
		EventBuilder.forEachReferenceEnd(_settings, event.getChanges().getCreations(), ends::add);
		EventBuilder.forEachReferenceEnd(_settings, event.getChanges().getUpdates(), ends::add);
		EventBuilder.forEachReferenceEnd(_settings, event.getChanges().getDeletions(), ends::add);

		Set<ObjectKey> deleted = event.getDeletedObjectKeys();
		for (ObjectKey key : ends) {
			// A reference to a historic object does not change the current one.
			if (HistoryUtils.isCurrent(key) && isObject(key) && !deleted.contains(key)
				&& mayBeObserved(_settings.kb().resolveCachedObjectKey(key))) {
				result.add(key);
			}
		}
	}

	private void addDeleted(Set<ObjectKey> result, UpdateEvent event) {
		Set<ObjectKey> deleted = event.getDeletedObjectKeys();
		if (deleted.isEmpty()) {
			return;
		}
		Map<ObjectKey, KnowledgeItem> cached = new HashMap<>();
		for (KnowledgeItem item : event.getCachedDeletedObjects()) {
			cached.put(item.tId(), item);
		}
		// The type of a deleted object is only accessible in a revision in which the object exists.
		_settings.kb().inRevision(event.getCommitNumber() - 1, () -> {
			for (ObjectKey key : deleted) {
				if (isObject(key) && mayBeObserved(cached.get(key))) {
					result.add(key);
				}
			}
			return null;
		});
	}

	private boolean isObject(ObjectKey key) {
		return !_settings.isAssociationType(key.getObjectType());
	}

	/**
	 * Whether the given object is observed, or is not in the cache, so that its type is unknown.
	 */
	private boolean mayBeObserved(KnowledgeItem cachedItem) {
		return cachedItem == null || isObserved(cachedItem);
	}

	private boolean isObserved(KnowledgeItem item) {
		TLStructuredType type = item.<TLObject> getWrapper().tType();
		if (type == null) {
			return false;
		}
		for (TLStructuredType observed : _types) {
			if (TLModelUtil.isCompatibleType(observed, type)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the object deleted in the given commit was observed.
	 */
	private boolean wasObserved(ObjectKey key, long deletion) {
		if (!MetaObjectUtils.isVersioned(key.getObjectType())) {
			return true;
		}
		KnowledgeItem item = _settings.kb().resolveObjectKey(KBUtils.createHistoricObjectKey(key, deletion - 1));
		return item != null && isObserved(item);
	}

}
