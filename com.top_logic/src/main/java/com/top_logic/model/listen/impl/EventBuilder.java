/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.listen.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.top_logic.basic.Logger;
import com.top_logic.basic.listener.ListenerRegistration;
import com.top_logic.basic.tools.NameBuilder;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.util.MetaObjectUtils;
import com.top_logic.knowledge.event.ItemChange;
import com.top_logic.knowledge.event.ItemEvent;
import com.top_logic.knowledge.event.ItemUpdate;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.util.Utils;

/**
 * Builder for a {@link ModelChangeEvent}.
 */
public class EventBuilder {

	private final class ModelChangeEventImpl implements ModelChangeEvent {

		private final Map<TLStructuredType, List<TLStructuredType>> _typeIndex;

		private final Set<ObjectKey> _updatedKeys;

		private ModelChangeEventImpl(Map<TLStructuredType, List<TLStructuredType>> typeIndex, Set<ObjectKey> updatedKeys) {
			_typeIndex = typeIndex;
			_updatedKeys = updatedKeys;
		}

		@Override
		public ChangeType getChange(TLObject existingObject) {
			if (_updatedKeys.contains(existingObject.tId())) {
				return ChangeType.UPDATED;
			}
			if (_deletes.containsKey(existingObject.tId())) {
				return ChangeType.DELETED;
			}
			if (_creates.containsKey(existingObject.tId())) {
				return ChangeType.CREATED;
			}
			return ChangeType.NONE;
		}

		@Override
		public Stream<? extends TLObject> getUpdated() {
			return _updates.values().stream();
		}

		@Override
		public Stream<? extends TLObject> getUpdated(TLStructuredType type) {
			return specializations(type).flatMap(this::updates);
		}

		private Stream<TLObject> updates(TLStructuredType specialization) {
			return streamValue(_updatedByType, specialization);
		}

		@Override
		public Stream<? extends TLObject> getCreated() {
			return _creates.values().stream();
		}

		@Override
		public Stream<? extends TLObject> getCreated(TLStructuredType type) {
			return specializations(type).flatMap(this::creations);
		}

		private Stream<TLObject> creations(TLStructuredType specialization) {
			return streamValue(_createdByType, specialization);
		}

		@Override
		public Stream<? extends TLObject> getDeleted() {
			return _deletes.values().stream();
		}

		@Override
		public Stream<? extends TLObject> getDeleted(TLStructuredType type) {
			return specializations(type).flatMap(this::deletions);
		}

		private Stream<TLObject> deletions(TLStructuredType specialization) {
			return streamValue(_deletedByType, specialization);
		}

		private Stream<TLStructuredType> specializations(TLStructuredType type) {
			return streamValue(_typeIndex, type);
		}

		private <K, V> Stream<V> streamValue(Map<K, List<V>> map, K key) {
			return map.getOrDefault(key, Collections.emptyList()).stream();
		}

		@Override
		public String toString() {
			NameBuilder builder = new NameBuilder(this);
			if (!_creates.isEmpty()) {
				builder.add("creates", _creates.size());
			}
			if (!_updates.isEmpty()) {
				builder.add("updates", _updates.size());
			}
			if (!_deletes.isEmpty()) {
				builder.add("deletes", _deletes.size());
			}
			return builder.build();
		}

	}

	private final ModelEventSettings _settings;

	private final Map<ObjectKey, ModelListeners> _objectListeners;

	private final Map<TLStructuredType, ModelListeners> _typeListeners;

	private final ModelListeners _globalListeners;

	private final Map<TLStructuredType, List<TLObject>> _updatedByType = new HashMap<>();

	private final Map<TLStructuredType, List<TLObject>> _createdByType = new HashMap<>();

	private final Map<TLStructuredType, List<TLObject>> _deletedByType = new HashMap<>();

	private final Map<ObjectKey, TLObject> _creates = new HashMap<>();

	private final Set<ObjectKey> _recreates = new HashSet<>();

	private final Map<ObjectKey, TLObject> _updates = new HashMap<>();

	private final Map<ObjectKey, TLObject> _deletes = new HashMap<>();

	/**
	 * Creates an {@link EventBuilder} without listeners that only builds a {@link #summary()}.
	 * 
	 * @see #summarize(ModelEventSettings, UpdateEvent)
	 */
	public EventBuilder(ModelEventSettings settings) {
		this(settings, Collections.emptyMap(), Collections.emptyMap(), new ModelListeners());
	}

	/**
	 * Creates an {@link EventBuilder}.
	 */
	public EventBuilder(ModelEventSettings settings, Map<ObjectKey, ModelListeners> objectListeners,
			Map<TLStructuredType, ModelListeners> typeListeners, ModelListeners globalListeners) {
		super();

		_settings = settings;
		_objectListeners = objectListeners;
		_typeListeners = typeListeners;
		_globalListeners = globalListeners;
	}

	/**
	 * Adds changes from the given {@link UpdateEvent}.
	 */
	public void add(UpdateEvent updateEvent) {
		// Remember creations and drop deletes of newly (re-)created objects.
		handleCreations(updateEvent);

		// Collect modified object keys.
		handleUpdates(updateEvent);

		if (!updateEvent.getDeletedObjectKeys().isEmpty()) {
			long commitNumber = updateEvent.getCommitNumber();

			// Process in context where the deleted object is still accessible.
			_settings.kb().inRevision(commitNumber - 1, () -> {
				// Drop updates and creations of deleted objects.
				handleDeletions(updateEvent);

				return null;
			});
		}
	}

	private void handleUpdates(UpdateEvent event) {
		for (Entry<ObjectKey, KnowledgeItem> entry : event.getUpdatedObjects().entrySet()) {
			ObjectKey key = entry.getKey();
	
			if (_settings.isAssociationType(key.getObjectType())) {
				// Optimization: Ignore pure links.
				continue;
			}
	
			if (_creates.containsKey(key)) {
				// Drop updates to not-yet-published creates.
				continue;
			}
	
			_updates.put(key, entry.getValue().getWrapper());
		}
	
		// Referenced objects of deletions are modified objects.
		addReferenceEnds(event.getChanges().getDeletions());
	
		// Referenced objects of creations are modified objects.
		addReferenceEnds(event.getChanges().getCreations());
	
		// Referenced objects of updates are modified objects.
		addReferenceEnds(event.getChanges().getUpdates());
	}

	private void handleCreations(UpdateEvent event) {
		KnowledgeBase kb = _settings.kb();
		for (ObjectKey key : event.getCreatedObjectKeys()) {
			if (_settings.isAssociationType(key.getObjectType())) {
				// Optimization: Ignore links by type.
				continue;
			}
	
			KnowledgeItem object = kb.resolveObjectKey(key);
			_creates.put(key, object.getWrapper());
	
			// If an object was deleted and re-created later on, only the create must be published.
			TLObject recreated = _deletes.remove(key);
			if (recreated != null) {
				_recreates.add(key);
			}
		}
	}

	private void handleDeletions(UpdateEvent event) {
		for (KnowledgeItem item : event.getCachedDeletedObjects()) {
			ObjectKey key = item.tId();

			if (_settings.isAssociationType(key.getObjectType())) {
				// Optimization: Ignore pure links.
				continue;
			}

			// Cancel creation and update. Do not try to resolve object that is already deleted.
			_creates.remove(key);
			_recreates.remove(key);
			_updates.remove(key);

			TLObject object = item.getWrapper();
			_deletes.put(key, object);
			addToTypeList(_deletedByType, object);
		}
	}

	/**
	 * Adds all reference ends of the given created, deleted, or updated objects to the updated
	 * objects.
	 * 
	 * @see #forEachReferenceEnd(ModelEventSettings, Iterable, Consumer)
	 */
	private void addReferenceEnds(Iterable<? extends ItemChange> changeEvents) {
		forEachReferenceEnd(_settings, changeEvents, this::addEndKey);
	}

	/**
	 * Reports the objects that count as changed, because a reference to them was set, changed, or
	 * removed.
	 * 
	 * @param settings
	 *        Decides which references are relevant, see
	 *        {@link ModelEventSettings#relevanceByReference(MetaObject)}.
	 * @param changeEvents
	 *        A collection of {@link ItemEvent}s. The touched reference valued attributes are
	 *        considered.
	 * @param ends
	 *        Receives the keys of the former and the new values of the references. The same key may
	 *        be reported several times.
	 */
	public static void forEachReferenceEnd(ModelEventSettings settings, Iterable<? extends ItemChange> changeEvents,
			Consumer<? super ObjectKey> ends) {
		for (ItemChange change : changeEvents) {
			MetaObject linkType = change.getObjectType();

			List<? extends MOReference> referenceAttributes = MetaObjectUtils.getReferences(linkType);
			if (referenceAttributes.isEmpty()) {
				// No ends to check.
				continue;
			}

			Map<MOReference, Boolean> relevanceByReference = settings.relevanceByReference(linkType);
			if (relevanceByReference == null) {
				// nothing defined for type: treat as nothing is configured
				relevanceByReference = Collections.emptyMap();
			}

			Map<String, Object> values = change.getValues();
			Map<String, Object> oldValues;
			if (change instanceof ItemUpdate) {
				oldValues = ((ItemUpdate) change).getOldValues();
				if (oldValues == null) {
					// ItemUpdates may not keep old values: ItemUpdate#ItemUpdate(long,
					// ObjectBranchId, boolean)
					oldValues = Collections.emptyMap();
				}
			} else {
				oldValues = Collections.emptyMap();
			}
			for (MOReference attribute : referenceAttributes) {
				Boolean isRelevant = relevanceByReference.get(attribute);
				if (Utils.isFalse(isRelevant)) {
					// reference attribute is marked as not relevant.
					continue;
				}
				String attrName = attribute.getName();
				ObjectKey formerReference = (ObjectKey) oldValues.get(attrName);
				ObjectKey newReference = (ObjectKey) values.get(attrName);

				if (formerReference != null) {
					ends.accept(formerReference);
				}
				if (newReference != null) {
					ends.accept(newReference);
				}
			}
		}
	}

	private void addEndKey(ObjectKey key) {
		// Created objects are not also updated.
		if (_creates.containsKey(key)) {
			// Object was created in the same event, it must not be marked as updated.
			return;
		}
		if (_deletes.containsKey(key)) {
			// Object was deleted in the same event, it must not be marked as updated.
			return;
		}
		KnowledgeItem object = _settings.kb().resolveCachedObjectKey(key);
		if (object != null) {
			_updates.put(key, object.getWrapper());
		}
	}

	/**
	 * Adds the types and all their super-types of all given items to the given set.
	 */
	private static void indexItems(Map<TLStructuredType, List<TLObject>> objectsByType,
			Collection<TLObject> items) {
		for (TLObject item : items) {
			addToTypeList(objectsByType, item);
		}
	}

	/**
	 * Adds the given type and all of it's super-types to the given set.
	 */
	private static void addToTypeList(Map<TLStructuredType, List<TLObject>> objectsByType, TLObject object) {
		TLStructuredType type = object.tType();

		// Filter out legacy object without type.
		if (type != null) {
			List<TLObject> objects = objectsByType.computeIfAbsent(type, x -> new ArrayList<>());
			objects.add(object);
		}
	}

	/**
	 * The {@link ModelChangeSummary} of the given {@link UpdateEvent}.
	 * 
	 * @param settings
	 *        The settings the {@link ModelChangeEvent}s are built with, whose registrations the
	 *        summary is checked against.
	 * @param event
	 *        The committed change.
	 */
	public static ModelChangeSummary summarize(ModelEventSettings settings, UpdateEvent event) {
		EventBuilder builder = new EventBuilder(settings);
		builder.add(event);
		return builder.summary();
	}

	/**
	 * The {@link ModelChangeSummary} of the changes {@link #add(UpdateEvent) added} so far.
	 * 
	 * <p>
	 * The summary names exactly the objects and types whose listeners {@link #notifyListeners()}
	 * would notify.
	 * </p>
	 */
	public ModelChangeSummary summary() {
		Set<ObjectKey> changedObjects = new HashSet<>(_updates.keySet());
		changedObjects.addAll(_creates.keySet());
		changedObjects.addAll(_deletes.keySet());
		return new ModelChangeSummary(changedObjects, collectTouchedTypes());
	}

	/**
	 * Forwards the built {@link ModelChangeEvent} to relevant listeners.
	 * 
	 * @return Whether a listener was triggered.
	 */
	public boolean notifyListeners() {
		indexItems(_updatedByType, _updates.values());
		indexItems(_createdByType, _creates.values());

		Set<TLStructuredType> touchedTypes = collectTouchedTypes();
		List<ListenerRegistration<ModelListener>> listeners = new ArrayList<>(_globalListeners.getRegistrations());

		/* All touched sub-types (reflexive, transitive) of the key type. */
		Map<TLStructuredType, List<TLStructuredType>> typeIndex = new HashMap<>();
		for (TLStructuredType touchedType : touchedTypes) {
			computeListenersAndIndex(typeIndex, listeners, touchedType);
		}

		addObjectListeners(listeners);

		if (listeners.isEmpty()) {
			return false;
		}
		notifyListeners(typeIndex, listeners);
		return true;
	}

	/**
	 * The types of the updated, created and deleted objects, without deleted types.
	 */
	private Set<TLStructuredType> collectTouchedTypes() {
		Set<TLStructuredType> touchedTypes = new HashSet<>();
		addTypes(touchedTypes, _updates.values());
		addTypes(touchedTypes, _creates.values());
		// The type of a deleted object is only accessible in the revision before its deletion.
		touchedTypes.addAll(_deletedByType.keySet());
		removeDeleted(touchedTypes);
		return touchedTypes;
	}

	private static void addTypes(Set<TLStructuredType> types, Collection<TLObject> objects) {
		for (TLObject object : objects) {
			TLStructuredType type = object.tType();

			// Filter out legacy object without type.
			if (type != null) {
				types.add(type);
			}
		}
	}

	/**
	 * Adds the listeners observing one of the changed objects.
	 *
	 * <p>
	 * A created object is a changed one, too: who observes it already has seen it before this event is
	 * delivered, and what was changed since then is reported by the creation only.
	 * </p>
	 */
	private void addObjectListeners(List<ListenerRegistration<ModelListener>> listeners) {
		Set<ObjectKey> updatedKeys = _updates.keySet();
		Set<ObjectKey> createdKeys = _creates.keySet();
		Set<ObjectKey> deletedKeys = _deletes.keySet();

		if (!_objectListeners.isEmpty()) {
			int changeSize = updatedKeys.size() + createdKeys.size() + deletedKeys.size();
			if (changeSize > _objectListeners.size()) {
				for (Entry<ObjectKey, ModelListeners> entry : _objectListeners.entrySet()) {
					ObjectKey key = entry.getKey();
					if (updatedKeys.contains(key) || createdKeys.contains(key) || deletedKeys.contains(key)) {
						listeners.addAll(entry.getValue().getRegistrations());
					}
				}
			} else {
				addListenersFor(listeners, updatedKeys);
				addListenersFor(listeners, createdKeys);
				addListenersFor(listeners, deletedKeys);
			}
		}
	}

	private void addListenersFor(List<ListenerRegistration<ModelListener>> result, Set<ObjectKey> changedKeys) {
		for (ObjectKey key : changedKeys) {
			ModelListeners listeners = _objectListeners.get(key);
			if (listeners != null) {
				result.addAll(listeners.getRegistrations());
			}
		}
	}

	/**
	 * Removes the deleted types from the given collection. In most applications, a type is almost
	 * never deleted while the application is running.
	 */
	private static void removeDeleted(Collection<? extends TLObject> types) {
		types.removeIf(type -> !type.tValid());
	}

	private void computeListenersAndIndex(Map<TLStructuredType, List<TLStructuredType>> typeIndex,
			List<ListenerRegistration<ModelListener>> listeners, TLStructuredType touchedType) {
		for (TLStructuredType generalization : ModelChangeSummary.typesObserving(touchedType)) {
			addDirect(typeIndex, listeners, generalization, touchedType);
		}
	}

	private void addDirect(Map<TLStructuredType, List<TLStructuredType>> typeIndex,
			List<ListenerRegistration<ModelListener>> listeners,
			TLStructuredType generalization, TLStructuredType specialization) {
		addToIndex(typeIndex, generalization, specialization);
		addToListeners(listeners, generalization);
	}

	private void addToListeners(List<ListenerRegistration<ModelListener>> listeners,
			TLStructuredType generalization) {
		ModelListeners typeListeners = _typeListeners.get(generalization);
		if (typeListeners != null) {
			listeners.addAll(typeListeners.getRegistrations());
		}
	}

	private void addToIndex(Map<TLStructuredType, List<TLStructuredType>> typeIndex, TLStructuredType generalization, TLStructuredType specialization) {
		typeIndex.computeIfAbsent(generalization, x -> new ArrayList<>()).add(specialization);
	}

	/**
	 * Delivers the change to the listeners of the given registrations.
	 * 
	 * <p>
	 * A registration that is disposed before the delivery reaches it (e.g. by a listener notified
	 * earlier) is skipped. A listener with multiple matching registrations is notified only once.
	 * </p>
	 */
	private void notifyListeners(Map<TLStructuredType, List<TLStructuredType>> typeIndex,
			List<ListenerRegistration<ModelListener>> registrations) {
		ModelChangeEvent change = new ModelChangeEventImpl(typeIndex, _updates.keySet());

		Set<ModelListener> notified = new HashSet<>();
		for (ListenerRegistration<ModelListener> registration : registrations) {
			ModelListener listener = registration.getListener();
			if (listener == null) {
				// Disposed in the meantime.
				continue;
			}
			if (!notified.add(listener)) {
				// Already notified through another registration.
				continue;
			}
			try {
				listener.notifyChange(change);
			} catch (Exception ex) {
				Logger.error("Failed to deliver change event to listener: " + listener, ex, EventBuilder.class);
			}
		}
	}

}