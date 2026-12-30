/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.util.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.col.MappedIterable;
import com.top_logic.basic.col.Mapping;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.dob.DataObjectException;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.changelog.ChangedValueOwners;
import com.top_logic.element.meta.MetaElementFactory;
import com.top_logic.element.meta.PersistentClass;
import com.top_logic.element.meta.kbbased.KBBasedMetaAttribute;
import com.top_logic.element.meta.kbbased.PersistentAssociation;
import com.top_logic.element.model.PersistentTLModel;
import com.top_logic.element.model.cache.ChangeHandledAttributes;
import com.top_logic.element.model.cache.ChangeHandledAttributes.HandledAttribute;
import com.top_logic.element.model.cache.ElementModelCacheService;
import com.top_logic.knowledge.objects.InvalidLinkException;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.objects.label.ObjectLabel;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.db2.AbstractAssociationQuery;
import com.top_logic.knowledge.service.event.Modification;
import com.top_logic.knowledge.service.event.PendingChanges;
import com.top_logic.knowledge.wrap.list.FastList;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLChangeHandler;
import com.top_logic.util.model.I18NConstants;
import com.top_logic.util.model.ModelService;

/**
 * {@link ModelService} for {@link TLModel} based on {@link TLClass} and {@link TLStructuredTypePart}.
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@ServiceDependencies({
	MetaElementFactory.Module.class
})
public class ElementModelService extends ModelService {

	private static final String APPLICATION_MODEL_NAME = "applicationModel";

	/**
	 * Creates a {@link ElementModelService} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ElementModelService(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	/**
	 * Finds or creates the {@link TLModel} for the model service.
	 */
	@Override
	protected TLModel fetchModel(KnowledgeBase kb) {
		return toTLModel(mkModel(kb));
	}

	private TLModel toTLModel(KnowledgeObject tlModelKI) {
		return (TLModel) tlModelKI.getWrapper();
	}

	private final KnowledgeObject mkModel(KnowledgeBase kb) {
		KnowledgeObject applicationModel = ObjectLabel.getLabeledObject(APPLICATION_MODEL_NAME);
		if (applicationModel != null) {
			try {
				loadModelElements(kb, toTLModel(applicationModel));
			} catch (InvalidLinkException ex) {
				String message = "Unable to preload model parts.";
				throw new KnowledgeBaseRuntimeException(message, ex);
			}
			return applicationModel;
		}
		Transaction tx = kb.beginTransaction(I18NConstants.CREATING_TL_MODEL);
		try {
			KnowledgeObject newModel = kb.createKnowledgeItem(PersistentTLModel.OBJECT_TYPE, KnowledgeObject.class);
			ObjectLabel.createLabel(APPLICATION_MODEL_NAME, newModel);
			tx.commit();
			return newModel;
		} catch (DataObjectException ex) {
			String message = "Unable to create new model of type " + PersistentTLModel.OBJECT_TYPE;
			throw new KnowledgeBaseRuntimeException(message, ex);
		} finally {
			tx.rollback();
		}
	}

	/**
	 * Reports the owners of the attribute values stored in the created, updated, or deleted rows.
	 *
	 * <p>
	 * A row in a separate table pulls an object into the constraint check only if it stores a value
	 * of a model attribute, see {@link ChangedValueOwners}. Rows not storing attribute values (e.g.
	 * technical associations) do not cause their source object to be checked.
	 * </p>
	 */
	@Override
	protected Collection<? extends KnowledgeItem> findChangedValueOwners(UpdateEvent event) {
		if (getModel() == null) {
			// The model itself is being created, no attribute values exist yet.
			return List.of();
		}
		Set<ObjectKey> owners = ChangedValueOwners.of(ElementModelCacheService.getApplicationModelTables(), event);
		if (owners.isEmpty()) {
			return List.of();
		}
		KnowledgeBase kb = event.getKnowledgeBase();
		List<KnowledgeItem> result = new ArrayList<>(owners.size());
		for (ObjectKey owner : owners) {
			KnowledgeItem item = kb.resolveObjectKey(owner);
			if (item != null && item.isAlive()) {
				result.add(item);
			}
		}
		return result;
	}

	/**
	 * Calls the {@link TLChangeHandler}s of the attributes whose values have changed in the current
	 * transaction since the handlers were called last.
	 *
	 * <p>
	 * The candidates are found through the {@link ChangeHandledAttributes} index of the
	 * {@link ElementModelCacheService#getApplicationModelTables() model tables}: Only tables of the
	 * pending changes that store values of attributes with handlers are inspected. Objects removed
	 * in the transaction are skipped, and objects created in it, unless their creation was
	 * {@link PendingChanges#isReported(ObjectKey) reported before}. A handler is only called, if the
	 * old value differs from the value in the transaction. The old value is the one
	 * {@link #recordState(KnowledgeBase, PendingChanges) recorded} after the last call of the
	 * handlers in this transaction, or the committed value, if the attribute was not changed until
	 * then.
	 * </p>
	 *
	 * <p>
	 * The handled attributes and the types of the changed objects are looked up in the committed
	 * model: The changes of the transaction have not yet been checked when the handlers are
	 * determined, the transaction may e.g. delete a type that is still the type of an attribute
	 * whose reference vetoes the deletion. An attribute deleted in the transaction reports no
	 * change.
	 * </p>
	 */
	@Override
	protected Modification createChangeHandling(KnowledgeBase kb, CommitActions commitActions,
			PendingChanges changes) {
		if (getModel() == null) {
			// The model itself is being created, no attribute values exist yet.
			return Modification.NONE;
		}
		ChangeHandledAttributes index = changeHandledAttributes(kb);
		if (index.isEmpty()) {
			return Modification.NONE;
		}

		HandledValues handledValues = (HandledValues) changes.getReportedState(this);
		Map<ObjectKey, Map<TLStructuredTypePart, HandledAttribute>> candidates =
			findCandidates(index, changes, handledValues);
		if (candidates.isEmpty()) {
			return Modification.NONE;
		}

		List<ValueChange> valueChanges = new ArrayList<>();
		for (Entry<ObjectKey, Map<TLStructuredTypePart, HandledAttribute>> entry : candidates.entrySet()) {
			ObjectKey key = entry.getKey();
			boolean created = changes.getCreated().containsKey(key);
			KnowledgeItem item = resolve(kb, changes, key);
			if (item == null) {
				continue;
			}
			TLObject object = item.getWrapper();
			for (HandledAttribute attribute : ownAttributes(kb, object, created, entry.getValue().values())) {
				TLStructuredTypePart part = attribute.attribute();
				if (!part.tValid()) {
					// The attribute is deleted in the transaction.
					continue;
				}
				Object oldValue;
				if (handledValues != null && handledValues.contains(key, part)) {
					oldValue = handledValues.getValue(key, part);
				} else if (created) {
					// There is no old value to compare with.
					continue;
				} else {
					oldValue = kb.withoutModifications(() -> valueSnapshot(part, object.tValue(part)));
				}
				Object newValue = valueSnapshot(part, object.tValue(part));
				if (Objects.equals(oldValue, newValue)) {
					continue;
				}
				valueChanges.add(new ValueChange(object, part, oldValue, newValue, attribute.handlers()));
			}
		}
		if (valueChanges.isEmpty()) {
			return Modification.NONE;
		}
		return () -> {
			for (ValueChange change : valueChanges) {
				for (TLChangeHandler handler : change.handlers()) {
					handler.changed(change.object(), change.attribute(), change.oldValue(), change.newValue(),
						commitActions);
				}
			}
		};
	}

	/**
	 * Records the values of all attributes with {@link TLChangeHandler}s that differ from their
	 * committed values, and those of the created objects.
	 *
	 * <p>
	 * The values include the changes the handlers made, so that these do not call handlers later in
	 * the transaction. They are the old values in the next call of
	 * {@link #createChangeHandling(KnowledgeBase, CommitActions, PendingChanges)}.
	 * </p>
	 */
	@Override
	public Object recordState(KnowledgeBase kb, PendingChanges changes) {
		if (getModel() == null) {
			return null;
		}
		ChangeHandledAttributes index = changeHandledAttributes(kb);
		if (index.isEmpty()) {
			return null;
		}

		HandledValues result = new HandledValues();

		Map<ObjectKey, Map<TLStructuredTypePart, HandledAttribute>> candidates =
			findCandidates(index, changes, (HandledValues) changes.getReportedState(this));
		for (Entry<ObjectKey, Map<TLStructuredTypePart, HandledAttribute>> entry : candidates.entrySet()) {
			ObjectKey key = entry.getKey();
			if (changes.getCreated().containsKey(key)) {
				// See below.
				continue;
			}
			KnowledgeItem item = resolve(kb, changes, key);
			if (item != null) {
				TLObject object = item.getWrapper();
				result.record(key, object, ownAttributes(kb, object, false, entry.getValue().values()));
			}
		}

		// A created object has no committed values to compare with later. Therefore, the values of
		// all its attributes are recorded, also those that are still empty.
		Map<TLStructuredType, List<HandledAttribute>> attributesByType = new HashMap<>();
		for (Entry<ObjectKey, ? extends KnowledgeItem> entry : changes.getCreated().entrySet()) {
			TLObject object = entry.getValue().getWrapper();
			TLStructuredType type = object.tType();
			if (type != null) {
				result.record(entry.getKey(), object, attributesByType.computeIfAbsent(type, index::getAttributes));
			}
		}
		return result;
	}

	private static ChangeHandledAttributes changeHandledAttributes(KnowledgeBase kb) {
		return kb.withoutModifications(
			() -> ElementModelCacheService.getApplicationModelTables().getChangeHandledAttributes());
	}

	/**
	 * The attributes whose values may have changed since the handlers were called last, by the
	 * object.
	 *
	 * <p>
	 * An attribute is reported once for an object, also if its value is composed of several stored
	 * values that have all changed, and is therefore found by several
	 * {@link HandledAttribute#locator() locators}.
	 * </p>
	 *
	 * @param handledValues
	 *        The values recorded after the last call of the handlers, <code>null</code> if they were
	 *        not called in this transaction. Their attributes are candidates, too: A value set back
	 *        to the committed one since then is not found in the pending changes.
	 */
	private static Map<ObjectKey, Map<TLStructuredTypePart, HandledAttribute>> findCandidates(
			ChangeHandledAttributes index, PendingChanges changes, HandledValues handledValues) {
		Map<ObjectKey, Map<TLStructuredTypePart, HandledAttribute>> candidates = new LinkedHashMap<>();
		for (MetaObject table : changes.getTables()) {
			for (HandledAttribute attribute : index.getAttributes(table)) {
				attribute.locator().findChangedObjects(changes, key -> {
					if (changes.getRemoved().containsKey(key)) {
						return;
					}
					if (changes.getCreated().containsKey(key) && !changes.isReported(key)) {
						return;
					}
					candidates.computeIfAbsent(key, x -> new LinkedHashMap<>())
						.putIfAbsent(attribute.attribute(), attribute);
				});
			}
		}
		if (handledValues != null) {
			handledValues.addMissing(candidates, changes);
		}
		return candidates;
	}

	/**
	 * The item with the given key, <code>null</code> if it does not exist (any longer) in the
	 * transaction.
	 */
	private static KnowledgeItem resolve(KnowledgeBase kb, PendingChanges changes, ObjectKey key) {
		KnowledgeItem created = changes.getCreated().get(key);
		if (created != null) {
			return created;
		}
		KnowledgeItem item = kb.resolveObjectKey(key);
		return item == null || !item.isAlive() ? null : item;
	}

	/**
	 * The {@link #ownAttributes(TLObject, Collection) own attributes} according to the type of
	 * the object in the committed model, or in the transaction for an object created in it.
	 */
	private static List<HandledAttribute> ownAttributes(KnowledgeBase kb, TLObject object, boolean created,
			Collection<HandledAttribute> candidates) {
		if (created) {
			return ownAttributes(object, candidates);
		}
		return kb.withoutModifications(() -> ownAttributes(object, candidates));
	}

	/**
	 * The attributes of the given candidates that are attributes of the type of the given object.
	 *
	 * <p>
	 * Different types storing their instances in the same table may store different attributes in
	 * the same place.
	 * </p>
	 */
	private static List<HandledAttribute> ownAttributes(TLObject object, Collection<HandledAttribute> candidates) {
		TLStructuredType type = object.tType();
		if (type == null) {
			return Collections.emptyList();
		}
		List<HandledAttribute> result = new ArrayList<>();
		for (HandledAttribute attribute : candidates) {
			TLStructuredTypePart part = attribute.attribute();
			if (type.getPart(part.getName()) == part) {
				result.add(attribute);
			}
		}
		return result;
	}

	/**
	 * Copy of the given attribute value that compares according to the attribute's collection
	 * semantics and is independent of later modifications.
	 *
	 * <p>
	 * The value of an ordered or bag-valued attribute is compared as list, the value of any other
	 * multiple attribute as set.
	 * </p>
	 */
	private static Object valueSnapshot(TLStructuredTypePart attribute, Object value) {
		if (value instanceof Collection<?> collection) {
			if (attribute.isOrdered() || attribute.isBag()) {
				return Collections.unmodifiableList(new ArrayList<>(collection));
			} else {
				return Collections.unmodifiableSet(new LinkedHashSet<>(collection));
			}
		}
		return value;
	}

	/**
	 * The values of the attributes with {@link TLChangeHandler}s after the handlers were called
	 * before the commit.
	 */
	private static final class HandledValues {

		private final Map<ObjectKey, Map<TLStructuredTypePart, HandledValue>> _values = new LinkedHashMap<>();

		HandledValues() {
			super();
		}

		/**
		 * Records the current values of the given attributes of the given object.
		 */
		void record(ObjectKey key, TLObject object, Collection<HandledAttribute> attributes) {
			for (HandledAttribute attribute : attributes) {
				TLStructuredTypePart part = attribute.attribute();
				if (!part.tValid()) {
					// The attribute is deleted in the transaction.
					continue;
				}
				_values.computeIfAbsent(key, x -> new LinkedHashMap<>())
					.put(part, new HandledValue(attribute, valueSnapshot(part, object.tValue(part))));
			}
		}

		/**
		 * Whether a value (maybe <code>null</code>) is recorded for the given attribute.
		 */
		boolean contains(ObjectKey key, TLStructuredTypePart part) {
			return _values.getOrDefault(key, Collections.emptyMap()).containsKey(part);
		}

		/**
		 * The recorded value of the given attribute.
		 *
		 * @see #contains(ObjectKey, TLStructuredTypePart)
		 */
		Object getValue(ObjectKey key, TLStructuredTypePart part) {
			return _values.get(key).get(part).value();
		}

		/**
		 * Adds the recorded attributes of all objects that still exist to the given candidates,
		 * unless they are already contained.
		 */
		void addMissing(Map<ObjectKey, Map<TLStructuredTypePart, HandledAttribute>> candidates,
				PendingChanges changes) {
			for (Entry<ObjectKey, Map<TLStructuredTypePart, HandledValue>> entry : _values.entrySet()) {
				ObjectKey key = entry.getKey();
				if (changes.getRemoved().containsKey(key)) {
					continue;
				}
				Map<TLStructuredTypePart, HandledAttribute> attributes =
					candidates.computeIfAbsent(key, x -> new LinkedHashMap<>());
				entry.getValue().forEach((part, value) -> attributes.putIfAbsent(part, value.attribute()));
			}
		}

	}

	/**
	 * The value of an attribute after its handlers were called before the commit.
	 */
	private record HandledValue(HandledAttribute attribute, Object value) {
		// Pure data.
	}

	/**
	 * A change of an attribute value to report to the {@link TLChangeHandler}s of the attribute.
	 */
	private record ValueChange(TLObject object, TLStructuredTypePart attribute, Object oldValue, Object newValue,
			List<? extends TLChangeHandler> handlers) {
		// Pure data.
	}

	private void loadModelElements(KnowledgeBase kb, TLModel tlModel) throws InvalidLinkException {
		Mapping<TLObject, KnowledgeObject> koMapping = new Mapping<>() {

			@Override
			public KnowledgeObject map(TLObject input) {
				return (KnowledgeObject) input.tHandle();
			}
		};
		Collection<TLModule> modules = tlModel.getModules();
		/* It is currently not necessary to preload caches, because this is done implicit when
		 * loading the PersistentModule */
//		fillCaches(kb, koMapping, modules, PersistentModule.getAssociationQueries());
		
		ArrayList<TLClass> classes = new ArrayList<>();
		ArrayList<TLAssociation> associations = new ArrayList<>();
		ArrayList<TLEnumeration> enumerations = new ArrayList<>();
		for (TLModule module : modules) {
			classes.addAll(module.getClasses());
			associations.addAll(module.getAssociations());
			enumerations.addAll(module.getEnumerations());
		}
		fillCaches(kb, koMapping, classes, PersistentClass.getAssociationQueries());
		fillCaches(kb, koMapping, associations, PersistentAssociation.getAssociationQueries());
		fillCaches(kb, koMapping, enumerations, FastList.getAssociationQueries());

		ArrayList<TLClassPart> classParts = new ArrayList<>();
		for (TLClass tlClass : classes) {
			classParts.addAll(tlClass.getLocalClassParts());
		}
		fillCaches(kb, koMapping, classParts, KBBasedMetaAttribute.getAssociationQueries());
	}

	private void fillCaches(KnowledgeBase kb, Mapping<TLObject, KnowledgeObject> koMapping,
			Collection<? extends TLObject> parts, List<? extends AbstractAssociationQuery<? extends TLObject, ?>> queries)
			throws InvalidLinkException {
		for (AbstractAssociationQuery<? extends TLObject, ?> query : queries) {
			kb.fillCaches(new MappedIterable<>(koMapping, parts), query);
		}
	}

}
