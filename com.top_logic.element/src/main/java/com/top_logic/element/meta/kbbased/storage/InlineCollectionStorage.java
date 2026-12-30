/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.element.meta.AssociationStorageDescriptor;
import com.top_logic.element.meta.AttributeException;
import com.top_logic.element.meta.ReferenceStorage;
import com.top_logic.element.meta.SeparateTableStorage;
import com.top_logic.element.meta.kbbased.AttributeUtil;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.identifier.ObjectBranchId;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.composite.CompositeStorage;
import com.top_logic.model.composite.ContainerStorage;
import com.top_logic.model.composite.MonomorphicContainerColumn;
import com.top_logic.model.composite.PolymorphicContainerColumn;
import com.top_logic.model.config.annotation.TableName;
import com.top_logic.model.export.PreloadContribution;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.model.v5.ReferencePreload;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link CollectionStorage} for references that stores a foreign key of the base object in the
 * referenced objects.
 * 
 * <p>
 * If an element A refers to B1, B2, then this relation is the ID of A in foreign key columns of the
 * table of B1 and B2.
 * </p>
 * 
 * <p>
 * Especially, is it not possible to have A1, A2 both pointing to the same B using the same foreign
 * key storage column in the table of B. This is no restriction, if this storage is used for
 * composition references, since each part can only have a single container.
 * </p>
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public abstract class InlineCollectionStorage<C extends InlineCollectionStorage.Config<?>> extends CollectionStorage<C>
		implements ReferenceStorage, CompositeStorage, SeparateTableStorage, AssociationStorageDescriptor {

	/**
	 * Configuration options to store the referrer of an object inline in the table of the target.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	@DisplayOrder({
		StoreInTargetConfig.CONTAINER_COLUMN,
		StoreInTargetConfig.REFERENCE_COLUMN,
		StoreInTargetConfig.TARGET_TABLE,
	})
	public interface StoreInTargetConfig extends ConfigurationItem {

		/**
		 * Configuration name of {@link #getContainerColumn()}.
		 */
		String CONTAINER_COLUMN = "container-column";

		/**
		 * Configuration name of {@link #getReferenceColumn()}.
		 */
		String REFERENCE_COLUMN = "reference-column";

		/**
		 * Configuration name of {@link #getTargetTable()}.
		 */
		String TARGET_TABLE = "target-table";

		/**
		 * Name of the column in the target table which holds the ID of the referencing object
		 * (typically the container of a composition).
		 * 
		 * <p>
		 * If the values compatible with the {@link TLReference} implemented by this storage can be
		 * stored in different tables, all those tables must define this container column. All
		 * potential tables must derive from the table that is declared for the target type of the
		 * {@link TLReference reference} of this storage, see {@link TableName}, or from the
		 * {@link #getTargetTable()}.
		 * </p>
		 */
		@Name(CONTAINER_COLUMN)
		@Mandatory
		String getContainerColumn();

		/**
		 * Setter for {@link #getContainerColumn()}.
		 */
		void setContainerColumn(String value);

		/**
		 * Name of the column in the target table that holds the {@link TLReference} defining the
		 * association between referrer and referenced object.
		 * 
		 * <p>
		 * Storing the model reference along with the ID of the container object in the table of the
		 * referenced objects allows to reuse the same {@link #getContainerColumn()} for storing
		 * multiple mutually exclusive {@link TLReference}s.
		 * </p>
		 * 
		 * <p>
		 * May be <code>null</code>. In this case the {@link #getContainerColumn() container column}
		 * must not be used by multiple references to store their values.
		 * </p>
		 */
		@Name(REFERENCE_COLUMN)
		@Nullable
		String getReferenceColumn();

		/**
		 * Setter for{@link #getReferenceColumn()}.
		 */
		void setReferenceColumn(String value);

		/**
		 * Name of the table that stores the referenced objects.
		 *
		 * <p>
		 * Without a value, this is the table of the target type of the reference. A table is required,
		 * if the target type is abstract and does not select the table of its specializations.
		 * </p>
		 */
		@Name(TARGET_TABLE)
		@Nullable
		@Options(fun = TableName.AllTLObjectTables.class)
		String getTargetTable();

		/**
		 * Setter for {@link #getTargetTable()}.
		 */
		void setTargetTable(String value);
	}

	/**
	 * The table with the columns that store the given reference.
	 */
	static String targetTable(StoreInTargetConfig config, TLStructuredTypePart attribute) {
		String table = config.getTargetTable();
		return table == null ? TLAnnotations.getTable(attribute.getType()) : table;
	}

	/**
	 * The values that the columns of a referenced object must have besides the container.
	 */
	static Map<String, KnowledgeItem> targetFilter(StoreInTargetConfig config, TLStructuredTypePart attribute) {
		String referenceColumn = config.getReferenceColumn();
		return referenceColumn == null ? Collections.emptyMap()
			: Collections.singletonMap(referenceColumn, attribute.getDefinition().tHandle());
	}

	/**
	 * Checks that the columns with the container and the reference are key attributes.
	 */
	static void checkTargetKeyAttributes(StoreInTargetConfig config, TLStructuredTypePart attribute,
			AssociationStorageDescriptor descriptor) {
		if (config.getReferenceColumn() != null) {
			descriptor.checkKeyAttributes(attribute, config.getReferenceColumn(), config.getContainerColumn());
		}
	}

	/**
	 * Configuration options for {@link InlineCollectionStorage}.
	 */
	public interface Config<I extends InlineCollectionStorage<?>>
			extends CollectionStorage.Config<I>, StoreInTargetConfig {
		// no additional options here.
	}

	/**
	 * Creates a {@link InlineCollectionStorage}.
	 */
	public InlineCollectionStorage(InstantiationContext context, C config) {
		super(context, config);
	}

	/**
	 * Stores the reference in an object that is added to the value of the given attribute.
	 */
	protected final void setReference(TLObject value, TLStructuredTypePart attribute) {
		String referenceColumn = getConfig().getReferenceColumn();
		if (referenceColumn == null) {
			return;
		}
		KnowledgeItem reference = attribute.getDefinition().tHandle();
		Object previousValue = value.tHandle().setAttributeValue(referenceColumn, reference);
		if (previousValue != null && previousValue != reference) {
			value.tHandle().setAttributeValue(referenceColumn, previousValue);
			throw new IllegalArgumentException("Value '" + value + "' for reference '" + attribute
				+ "' is already assigned to reference '" + ((KnowledgeItem) previousValue).getWrapper() + "'.");
		}
	}

	/**
	 * Removes the reference from an object that is no longer part of the value.
	 */
	protected final void clearReference(TLObject value) {
		String referenceColumn = getConfig().getReferenceColumn();
		if (referenceColumn != null) {
			value.tHandle().setAttributeValue(referenceColumn, null);
		}
	}

	@Override
	public ObjectKey getBaseObjectId(Map<String, Object> row) {
		return StoreInTargetDescriptor.baseObjectId(getConfig(), row);
	}

	@Override
	public String getBaseObjectColumn() {
		return getConfig().getContainerColumn();
	}

	@Override
	public String getStorageColumn() {
		return getConfig().getContainerColumn();
	}

	@Override
	public ObjectKey getPartId(Map<String, Object> row) {
		return StoreInTargetDescriptor.partId(getConfig(), getAttribute(), row);
	}

	@Override
	public Set<? extends TLObject> getReferers(TLObject self, TLReference reference) {
		return CollectionUtil.singletonOrEmptySet(resolveContainer(getConfig(), getTable(), self, reference));
	}

	/**
	 * Determines the container of the given item via the given reference.
	 *
	 * @param config
	 *        Configuration of the storage strategy.
	 * @param tableName
	 *        Expected super class of the table in which the given item is stored.
	 * @param item
	 *        Element to get container for.
	 * @param reference
	 *        Composite reference in which the given item is stored.
	 * @return The container which points to the given item via the given reference, or
	 *         <code>null</code> if there is no such container.
	 */
	public static TLObject resolveContainer(StoreInTargetConfig config, String tableName,
			TLObject item, TLReference reference) {
		if (!TLModelUtil.isCompatibleInstance(reference.getType(), item)) {
			/* Given item has incorrect type. */
			return null;
		}

		MOStructure table = item.tTable();
		if (!table.isSubtypeOf(tableName)) {
			return null;
		}
		MOAttribute containerColumn = table.getAttribute(config.getContainerColumn());
		if (!(containerColumn instanceof MOReference)) {
			throw new IllegalStateException("Expected '" + config.getContainerColumn() + "' to be a "
					+ MOReference.class.getName() + " holding the container of " + item + ", but got "
					+ containerColumn + ".");
		}
		TLObject container = item.tGetDataReference(TLObject.class, containerColumn.getName());
		if (container == null) {
			return null;
		}
		if (config.getReferenceColumn() == null) {
			return container;
		}
		MOAttribute referenceColumn = table.getAttribute(config.getReferenceColumn());
		if (!(referenceColumn instanceof MOReference)) {
			throw new IllegalStateException("Expected '" + config.getReferenceColumn() + "' to be a "
					+ MOReference.class.getName() + " holding the container reference of " + item + ", but got "
					+ referenceColumn + ".");
		}
		ObjectKey storedReference = item.tHandle().getReferencedKey((MOReference) referenceColumn);
		// A historic item refers to the historic version of the reference.
		if (storedReference != null && ObjectBranchId.toObjectBranchId(storedReference)
			.equals(ObjectBranchId.toObjectBranchId(reference.getDefinition().tId()))) {
			return container;
		} else {
			/* self is part of a different attribute. */
			return null;
		}
	}

	@Override
	protected void checkSetValues(TLObject object, TLStructuredTypePart attribute, Collection values)
			throws TopLogicException {
		// Check attribute
		AttributeUtil.checkHasAttribute(object, attribute);

		if (values != null) {
			// Check the single values
			values.forEach(value -> TLItemStorage.checkCorrectType(attribute, value, null));
		}
	}

	@Override
	protected boolean supportsLiveCollectionsInternal() {
		return true;
	}

	@Override
	public abstract Collection<TLObject> getLiveCollection(TLObject object, TLStructuredTypePart attribute);

	@Override
	public void addAttributeValue(TLObject object, TLStructuredTypePart attribute, Object newValue)
			throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
		this.checkAddValue(object, attribute, newValue);

		getLiveCollection(object, attribute).add((TLObject) newValue);
	}

	@Override
	protected void checkAddValue(TLObject object, TLStructuredTypePart attribute, Object collectionAddUpdate)
			throws TopLogicException {
		AttributeUtil.checkHasAttribute(object, attribute);
		TLItemStorage.checkCorrectType(attribute, collectionAddUpdate, null);
	}

	@Override
	public void removeAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValue)
			throws NoSuchAttributeException, AttributeException {
		this.checkRemoveValue(object, attribute, aValue);

		Collection<?> links = getLiveCollection(object, attribute);
		if (!links.contains(aValue)) {
			/* value is not contained. */
			return;
		}
		checkMandatoryRemove(attribute, links.size());
		links.remove(aValue);
	}

	@Override
	protected void checkRemoveValue(TLObject object, TLStructuredTypePart attribute, Object collectionRemoveUpdate)
			throws TopLogicException {
		// Check attribute
		AttributeUtil.checkHasAttribute(object, attribute);
	}

	@Override
	public ContainerStorage getContainerStorage(TLReference reference) {
		String containerColumn = getConfig().getContainerColumn();
		String referenceColumn = getConfig().getReferenceColumn();
		if (referenceColumn == null) {
			return new MonomorphicContainerColumn(containerColumn, reference);
		} else {
			return new PolymorphicContainerColumn(containerColumn, referenceColumn);
		}
	}

	@Override
	public abstract PreloadContribution getPreload();

	@Override
	public PreloadContribution getReversePreload() {
		/* When the column is polymorphic, i.e. there is an additional column holding the
		 * TLReference, then this preload will actually load too many objects. But this doesn't
		 * matter. */
		return new ReferencePreload(getTable(), getConfig().getContainerColumn());
	}

	@Override
	public List<? extends AssociationStorageDescriptor> getStorageDescriptors() {
		return Collections.singletonList(this);
	}

}
