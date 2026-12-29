/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.shared.collection.CollectionUtilShared;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.meta.AbstractStorageBase;
import com.top_logic.element.meta.AssociationStorage;
import com.top_logic.element.meta.AssociationStorageDescriptor;
import com.top_logic.element.meta.AttributeException;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.ChangeLocator;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.AssociationQuery;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.db2.AbstractAssociationQuery;
import com.top_logic.knowledge.service.db2.AssociationSetQuery;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.export.PreloadContribution;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.model.v5.AssociationNavigationPreload;

/**
 * {@link StorageImplementation} for an attribute representing the inverse navigation of another
 * reference.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ReverseStorage<C extends ReverseStorage.Config<?>> extends AbstractStorageBase<C>
		implements /* optional */ AssociationStorage {

	private AssociationSetQuery<KnowledgeAssociation> _incomingQuery;

	private AbstractAssociationQuery<KnowledgeAssociation, ? extends Collection<KnowledgeAssociation>> _outgoingQuery;

	private String _table;

	private boolean _monomorphic;

	private Map<String, ?> _linkFilter = Collections.emptyMap();

	/**
	 * The preload through the links of the forward reference, <code>null</code> if the storage of the
	 * {@link #getForwardReference() forward reference} defines the preload.
	 */
	private PreloadContribution _preload;

	/**
	 * The counterpart of {@link #_preload} for {@link #getReversePreload()}.
	 */
	private PreloadContribution _reversePreload;

	/**
	 * Configuration options for {@link ReverseStorage}.
	 */
	@TagName("reverse-storage")
	public interface Config<I extends ReverseStorage<?>> extends AbstractStorageBase.Config<I> {
		// Pure marker interface.
	}

	/**
	 * Creates a {@link ReverseStorage} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ReverseStorage(InstantiationContext context, C config) {
		super(context, config);
	}

	/**
	 * New default configuration for an {@link ReverseStorage}.
	 */
	public static Config<?> defaultConfig() {
		return TypedConfiguration.newConfigItem(Config.class);
	}

	@Override
	public boolean isReadOnly() {
		return true;
	}

	@Override
	public ObjectKey getBaseObjectId(Map<String, Object> row) {
		throw new UnsupportedOperationException("Derived attribute.");
	}

	@Override
	public ObjectKey getPartId(Map<String, Object> row) {
		throw new UnsupportedOperationException("Derived attribute.");
	}

	@Override
	public String getBaseObjectColumn() {
		throw new UnsupportedOperationException("Derived attribute.");
	}

	@Override
	public String getStorageColumn() {
		throw new UnsupportedOperationException("Derived attribute.");
	}

	@Override
	public List<? extends AssociationStorageDescriptor> getStorageDescriptors() {
		return Collections.emptyList();
	}

	@Override
	public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute)
			throws AttributeException {
		TLAssociationEnd sourceEnd = ((TLReference) attribute).getEnd();
		TLAssociationEnd destinationEnd = TLModelUtil.getOtherEnd(sourceEnd);
		TLReference _destinationReference = destinationEnd.getReference();

		Set<? extends TLObject> result = object.tReferers(_destinationReference);
		if (sourceEnd.isMultiple()) {
			return result;
		} else {
			return CollectionUtil.getSingleValueFromCollection(result);
		}
	}

	@Override
	public Set<? extends TLObject> getReferers(TLObject self, TLReference reference) {
		TLAssociationEnd sourceEnd = reference.getEnd();
		TLAssociationEnd destinationEnd = TLModelUtil.getOtherEnd(sourceEnd);
		TLStructuredTypePart destinationReference = destinationEnd.getReference();
		StorageImplementation destStorage = AttributeOperations.getStorageImplementation(self, destinationReference);

		Object result;
		try {
			result = destStorage.getAttributeValue(self, destinationReference);
		} catch (AttributeException ex) {
			throw new RuntimeException(ex);
		}
		if (destinationEnd.isMultiple()) {
			return CollectionUtil.toSet((Collection<? extends TLObject>) result);
		} else {
			return CollectionUtilShared.singletonOrEmptySet((TLObject) result);
		}
	}

	@Override
	public void init(TLStructuredTypePart attribute) {
		TLAssociationEnd sourceEnd = ((TLReference) attribute).getEnd();
		TLAssociationEnd destinationEnd = TLModelUtil.getOtherEnd(sourceEnd);
		TLStructuredTypePart forwardRef = destinationEnd.getReference();
		StorageImplementation forwardStorage = AttributeOperations.getStorageImplementation(forwardRef);
		if (forwardStorage instanceof AssociationStorage) {
			AssociationStorage linkStorage = (AssociationStorage) forwardStorage;
			_outgoingQuery = linkStorage.getIncomingQuery();
			_table = _outgoingQuery.getAssociationTypeName();
			_monomorphic = linkStorage.monomophicTable();
			_linkFilter = linkStorage.getLinkFilter();

			AbstractAssociationQuery<KnowledgeAssociation, ? extends Collection<KnowledgeAssociation>> otherOutgoing =
					linkStorage.getOutgoingQuery();
			if (otherOutgoing instanceof AssociationSetQuery<?>) {
				@SuppressWarnings("unchecked")
				AssociationSetQuery<KnowledgeAssociation> incomingQuery =
					(AssociationSetQuery<KnowledgeAssociation>) otherOutgoing;
				_incomingQuery = incomingQuery;
			} else {
				_incomingQuery = AssociationQuery.createOutgoingQuery(
					_outgoingQuery.getCacheKey().asString() + "Reverse",
					_table,
					_outgoingQuery.getAttributeQuery());
			}

			_preload = new AssociationNavigationPreload(_outgoingQuery);
			_reversePreload = new AssociationNavigationPreload(_incomingQuery);
		}

		super.init(attribute);
	}

	/**
	 * Registers the locators of the forward reference, mapped to the objects referenced by the
	 * objects whose forward reference may have changed.
	 * 
	 * <p>
	 * The value of this reverse reference of an object changes, if the object is added to or
	 * removed from the value of the forward reference of another object (also if that object is
	 * created or deleted). For each object found by a locator of the forward reference, the objects
	 * in the symmetric difference of its committed and its current forward value are reported.
	 * </p>
	 */
	@Override
	public void addChangeLocators(TLStructuredTypePart attribute,
			BiConsumer<? super MetaObject, ? super ChangeLocator> locators) {
		for (TLStructuredTypePart forwardPart : getForwardParts()) {
			StorageImplementation forwardStorage = AttributeOperations.getStorageImplementation(forwardPart);
			forwardStorage.addChangeLocators(forwardPart,
				(table, forwardLocator) -> locators.accept(table, reverseLocator(forwardPart, forwardLocator)));
		}
	}

	/**
	 * Locator for the objects whose reverse reference may have changed.
	 *
	 * <p>
	 * This is internal to the storages of the engine. An application must not use it.
	 * </p>
	 *
	 * @param forwardPart
	 *        The forward reference.
	 * @param forwardLocator
	 *        Finds the objects whose forward reference may have changed.
	 */
	@FrameworkInternal
	public static ChangeLocator reverseLocator(TLStructuredTypePart forwardPart, ChangeLocator forwardLocator) {
		return (changes, objects) -> {
			KnowledgeBase kb = forwardPart.tKnowledgeBase();
			Set<ObjectKey> seen = new HashSet<>();
			forwardLocator.findChangedObjects(changes, key -> {
				if (!seen.add(key)) {
					return;
				}
				Set<TLObject> oldTargets;
				if (changes.getCreated().containsKey(key)) {
					oldTargets = Collections.emptySet();
				} else {
					oldTargets = kb.withoutModifications(() -> referencedObjects(kb, key, forwardPart));
				}
				Set<TLObject> newTargets;
				if (changes.getRemoved().containsKey(key)) {
					newTargets = Collections.emptySet();
				} else {
					newTargets = referencedObjects(kb, key, forwardPart);
				}
				for (TLObject target : oldTargets) {
					if (!newTargets.contains(target)) {
						objects.accept(target.tId());
					}
				}
				for (TLObject target : newTargets) {
					if (!oldTargets.contains(target)) {
						objects.accept(target.tId());
					}
				}
			});
		};
	}

	/**
	 * The objects referenced by the object with the given key in the given forward reference.
	 */
	private static Set<TLObject> referencedObjects(KnowledgeBase kb, ObjectKey key,
			TLStructuredTypePart forwardPart) {
		KnowledgeItem item = kb.resolveObjectKey(key);
		if (item == null || !item.isAlive()) {
			return Collections.emptySet();
		}
		TLObject object = item.getWrapper();
		TLStructuredType type = object.tType();
		if (type == null || type.getPart(forwardPart.getName()) != forwardPart) {
			return Collections.emptySet();
		}
		Object value = object.tValue(forwardPart);
		if (value instanceof Collection<?> collection) {
			Set<TLObject> result = new HashSet<>();
			for (Object entry : collection) {
				result.add((TLObject) entry);
			}
			return result;
		}
		return CollectionUtilShared.singletonOrEmptySet((TLObject) value);
	}

	/**
	 * Whether the changes of the forward reference are detected.
	 */
	@Override
	public boolean canDetectValueChanges() {
		return getForwardParts().stream()
			// The values of an abstract reference are those of its overrides.
			.filter(part -> !part.isAbstract())
			.allMatch(part -> AttributeOperations.getStorageImplementation(part).canDetectValueChanges());
	}

	/**
	 * The reference that this storage navigates backwards.
	 */
	public TLReference getForwardReference() {
		return TLModelUtil.getOtherEnd(((TLReference) getAttribute()).getEnd()).getReference();
	}

	/**
	 * The {@link #getForwardReference() forward reference} and its overrides, as they are defined
	 * in the types of the referring objects.
	 */
	public Set<TLStructuredTypePart> getForwardParts() {
		TLReference forwardRef = getForwardReference();
		if (forwardRef == null || !(forwardRef.getOwner() instanceof TLClass forwardOwner)) {
			return Collections.emptySet();
		}
		Set<TLStructuredTypePart> result = new LinkedHashSet<>();
		result.add(forwardRef);
		for (Set<TLClass> types : AttributeOperations.typesByTableName(forwardOwner).values()) {
			for (TLClass type : types) {
				TLStructuredTypePart forwardPart = type.getPart(forwardRef.getName());
				if (forwardPart != null) {
					result.add(forwardPart);
				}
			}
		}
		return result;
	}

	/**
	 * @implNote A preload defined by the storage of the {@link #getForwardReference() forward
	 *           reference} is determined on each call, because it can depend on the storages of
	 *           further attributes, which need not be available, when this storage is initialized.
	 */
	@Override
	public PreloadContribution getPreload() {
		return _preload != null ? _preload : forwardStorage().getReversePreload();
	}

	@Override
	public PreloadContribution getReversePreload() {
		return _reversePreload != null ? _reversePreload : forwardStorage().getPreload();
	}

	private StorageImplementation forwardStorage() {
		return AttributeOperations.getStorageImplementation(getForwardReference());
	}

	@Override
	public String getTable() {
		return _table;
	}

	@Override
	public boolean monomophicTable() {
		return _monomorphic;
	}

	@Override
	public Map<String, ?> getLinkFilter() {
		return _linkFilter;
	}

	@Override
	public AbstractAssociationQuery<KnowledgeAssociation, ? extends Collection<KnowledgeAssociation>> getOutgoingQuery() {
		return _outgoingQuery;
	}

	@Override
	public AssociationSetQuery<KnowledgeAssociation> getIncomingQuery() {
		return _incomingQuery;
	}

	@Override
	public void checkUpdate(AttributeUpdate update) {
		return;
	}

	@Override
	public void update(AttributeUpdate update)
			throws AttributeException {
		// Ignore.
	}

	@Override
	public void addAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValue)
			throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
		throw new UnsupportedOperationException("Reverse attributes cannot be updated directly.");
	}

	@Override
	public void removeAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValue)
			throws NoSuchAttributeException, AttributeException {
		throw new UnsupportedOperationException("Reverse attributes cannot be updated directly.");
	}

	@Override
	public void internalSetAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValues)
			throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
		throw new UnsupportedOperationException("Reverse attributes cannot be updated directly.");
	}

}
