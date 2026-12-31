/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.ChangeLocator;
import com.top_logic.element.meta.SeparateTableStorage;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.event.PendingChanges;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.WithStorageAttribute;

/**
 * {@link StorageImplementation} that stores values in a column of the object's table.
 * 
 * <p>
 * If a storage does not implement this interface and does not represent a derived attribute, it
 * must implement {@link SeparateTableStorage}.
 * </p>
 * 
 * @see SeparateTableStorage
 * @see WithStorageAttribute
 */
public interface ColumnStorage extends StorageImplementation {

	/**
	 * The name of the {@link MOAttribute} of the objects table storing the attribute value.
	 * 
	 * <p>
	 * If the name depends on the table, the result is the name in the table of the type that has the
	 * attribute.
	 * </p>
	 * 
	 * @see WithStorageAttribute#getStorageAttribute()
	 * @see #getStorageAttribute(MetaObject)
	 */
	String getStorageAttribute();

	/**
	 * The name of the {@link MOAttribute} storing the attribute value of objects in the given table.
	 * 
	 * <p>
	 * Subtypes of the type with the attribute may store their objects in another table than this
	 * type. If the given table has no attribute of the resulting name, the value is stored under
	 * this name in the generic attribute tables.
	 * </p>
	 * 
	 * @param table
	 *        The table of the objects.
	 */
	default String getStorageAttribute(MetaObject table) {
		return getStorageAttribute();
	}

	/**
	 * Reports the objects whose value of this storage's attribute may have been changed by the
	 * rows of the given table in the given pending changes.
	 * 
	 * <p>
	 * An updated object is reported if the {@link #getStorageAttribute(MetaObject) storage attribute} of
	 * its row has changed. A created object is reported if it has a value in the storage attribute, a
	 * removed object if it had a committed value. Since several types can store their instances in
	 * the same table and use the same column for different attributes, a reported object may not
	 * have the attribute of this storage.
	 * </p>
	 * 
	 * @param changes
	 *        The changes of the transaction being committed.
	 * @param table
	 *        A table that stores instances of a type with the attribute of this storage.
	 * @param objects
	 *        Receives the rows of the changed objects.
	 */
	default void findChangedObjects(PendingChanges changes, MetaObject table, Consumer<? super KnowledgeItem> objects) {
		String storageAttribute = getStorageAttribute(table);
		for (KnowledgeItem item : changes.getUpdated(table)) {
			if (changes.isChanged(item, storageAttribute)) {
				objects.accept(item);
			}
		}
		for (KnowledgeItem item : changes.getCreated(table)) {
			if (item.getAttributeValue(storageAttribute) != null) {
				objects.accept(item);
			}
		}
		for (KnowledgeItem item : changes.getRemoved(table)) {
			if (hasCommittedValue(changes, item, storageAttribute)) {
				objects.accept(item);
			}
		}
	}

	/**
	 * Whether the given removed item had a value in the given attribute before the transaction.
	 * 
	 * @implNote A referenced object is not loaded to find out that there is one.
	 */
	private static boolean hasCommittedValue(PendingChanges changes, KnowledgeItem item, String storageAttribute) {
		if (item.tTable() instanceof MOStructure table
			&& table.getAttributeOrNull(storageAttribute) instanceof MOReference reference) {
			return item.getKnowledgeBase().withoutModifications(() -> item.getReferencedKey(reference)) != null;
		}
		return changes.getCommittedValue(item, storageAttribute) != null;
	}

	/**
	 * Registers a locator for each table in which the instances of the attribute's owner and its
	 * specializations are stored, see {@link #findChangedObjects(PendingChanges, MetaObject, Consumer)}.
	 */
	@Override
	default void addChangeLocators(TLStructuredTypePart attribute,
			BiConsumer<? super MetaObject, ? super ChangeLocator> locators) {
		if (!(attribute.getOwner() instanceof TLClass owner)) {
			return;
		}
		MORepository repository = attribute.tKnowledgeBase().getMORepository();
		for (String tableName : AttributeOperations.typesByTableName(owner).keySet()) {
			MetaObject table = repository.getTypeOrNull(tableName);
			if (table == null) {
				continue;
			}
			ChangeLocator locator =
				(changes, objects) -> findChangedObjects(changes, table, item -> objects.accept(item.tId()));
			locators.accept(table, locator);
		}
	}

	@Override
	default boolean canDetectValueChanges() {
		return true;
	}

}
