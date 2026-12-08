/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.element.meta;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.top_logic.basic.Logger;
import com.top_logic.basic.db.schema.setup.config.KeyAttributes;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.element.changelog.ChangeLogBuilder;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.event.PendingChanges;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;

/**
 * Describes how attribute values of a {@link TLStructuredTypePart} are stored in an association
 * table.
 * 
 * <p>
 * Implementations of this interface provide the necessary metadata to locate and identify the
 * storage of attribute values for structured type parts in a relational table. This includes:
 * </p>
 * 
 * <ul>
 * <li>The name of the database table containing the attribute values.</li>
 * <li>The column in that table where the values are stored.</li>
 * <li>How to extract the base object ID and the part (attribute) ID from a given row.</li>
 * </ul>
 * 
 * <p>
 * If multiple attributes share the same table and storage column, they must behave identically in
 * terms of identifying the base object and part IDs for any given row.
 * </p>
 *
 * @see SeparateTableStorage
 * @see TLStructuredTypePart
 */
public interface AssociationStorageDescriptor {

	/**
	 * The name of the association table in which this {@link SeparateTableStorage} stores the data
	 * for the {@link TLStructuredTypePart}.
	 */
	String getTable();

	/**
	 * The ID of the base objects to which the attribute data from the given row belongs.
	 *
	 * @param row
	 *        Values of a {@link #getTable() table} row.
	 * @return ID of the object for which a value is stored in the given row, or
	 *         <code>null</code> when the given row stores no value of an attribute of this
	 *         {@link AssociationStorageDescriptor}.
	 */
	ObjectKey getBaseObjectId(Map<String, Object> row);

	/**
	 * Name of the {@link MOReference} of the {@link #getTable() table} that holds the base object
	 * of a row.
	 * 
	 * <p>
	 * The {@link #getBaseObjectId(Map) base object ID} of a row is the value of this reference.
	 * The reference allows to find all rows of the {@link #getTable() table} that store values for
	 * a given base object.
	 * </p>
	 */
	String getBaseObjectColumn();

	/**
	 * The ID of the attribute for which values are stored in the given row.
	 * 
	 * @param row
	 *        Values of a {@link #getTable() table} row.
	 * @return ID of the attribute for which a value is stored in the given row, or
	 *         <code>null</code> when the given row stores no value for any attribute of this
	 *         {@link AssociationStorageDescriptor}, e.g. because the identifying columns are missing
	 *         from the row or empty.
	 */
	ObjectKey getPartId(Map<String, Object> row);

	/**
	 * The column in the {@link #getTable()} that is used for storing values.
	 * 
	 * <p>
	 * If two storages of two different attributes report the same storage column for the same
	 * table, both must behave identically when invoking the methods {@link #getBaseObjectId(Map)}
	 * and {@link #getPartId(Map)} for any given argument.
	 * </p>
	 */
	String getStorageColumn();

	/**
	 * Checks whether the given columns are configured as {@link KeyAttributes}.
	 * 
	 * <p>
	 * It is necessary for the {@link ChangeLogBuilder}, that both columns are defined as key
	 * attributes. Otherwise the change for the actual value does not contain the information base
	 * object and part id, because these values have not changed. Being key attributes ensures that
	 * these values are always delivered.
	 * </p>
	 * 
	 * @param partCol
	 *        Name of the {@link MOReference} holding the part returned by {@link #getPartId(Map)}.
	 *        May be <code>null</code> when the part is not stored in the database.
	 * @param baseObjectCol
	 *        Name of the {@link MOReference} holding the part returned by
	 *        {@link #getBaseObjectId(Map)}. May be <code>null</code> when the base object is not
	 *        stored in the database.
	 */
	default boolean checkKeyAttributes(TLStructuredTypePart part, String partCol, String baseObjectCol) {
		if (partCol == null && baseObjectCol == null) {
			return true;
		}
		MORepository tableRepo = PersistencyLayer.getKnowledgeBase().getMORepository();
		MOClass storageTable = (MOClass) tableRepo.getTypeOrNull(getTable());
		if (storageTable == null) {
			Logger.error("Missing table for attribute `" + TLModelUtil.qualifiedName(part) + "`: " + getTable(),
				SeparateTableStorage.class);
			return false;
		}
		Set<String> keyAttributes = new HashSet<>();
		while (storageTable != null) {
			KeyAttributes keyAnnotation = storageTable.getAnnotation(KeyAttributes.class);
			if (keyAnnotation != null) {
				keyAttributes.addAll(keyAnnotation.getAttributes());
			}
			storageTable = storageTable.getSuperclass();
		}

		if (partCol != null && !keyAttributes.contains(partCol)) {
			Logger.error(
				"Column '" + partCol + "' is not declared as key column in table '" + getTable()
						+ "'. Changes for attribute '" + TLModelUtil.qualifiedName(part) + "' may not be detected.",
				SeparateTableStorage.class);
			return false;
		}
		if (baseObjectCol != null && !keyAttributes.contains(baseObjectCol)) {
			Logger.error(
				"Column '" + baseObjectCol + "' is not declared as key column in table '" + getTable()
						+ "'. Changes for attribute '" + TLModelUtil.qualifiedName(part) + "' may not be detected.",
				SeparateTableStorage.class);
			return false;
		}
		return true;
	}


	/**
	 * Reports the base objects whose values of the given attribute may have been changed by the
	 * created, updated, or removed rows of the {@link #getTable() table} in the given pending
	 * changes.
	 * 
	 * <p>
	 * For an updated row, the base objects of its values in the transaction and of its committed
	 * values are reported, so that the previous base object is reported if the row is moved to
	 * another base object. A base object may be reported several times, and may be reported
	 * although its value did not change (e.g. if a row was changed and changed back).
	 * </p>
	 * 
	 * @param changes
	 *        The changes of the transaction being committed.
	 * @param table
	 *        The table with the name {@link #getTable()}.
	 * @param partId
	 *        The ID of the attribute definition whose values are relevant, see
	 *        {@link #getPartId(Map)}. Rows storing values of other attributes are ignored.
	 * @param owners
	 *        Receives the {@link #getBaseObjectId(Map) IDs of the base objects}.
	 */
	default void findChangedOwners(PendingChanges changes, MetaObject table, ObjectKey partId,
			Consumer<? super ObjectKey> owners) {
		for (KnowledgeItem row : changes.getCreated(table)) {
			reportOwner(new PendingRow(changes, row, false), partId, owners);
		}
		for (KnowledgeItem row : changes.getUpdated(table)) {
			if (changes.getChangedAttributes(row).isEmpty()) {
				continue;
			}
			reportOwner(new PendingRow(changes, row, false), partId, owners);
			reportOwner(new PendingRow(changes, row, true), partId, owners);
		}
		for (KnowledgeItem row : changes.getRemoved(table)) {
			reportOwner(new PendingRow(changes, row, true), partId, owners);
		}
	}

	private void reportOwner(Map<String, Object> row, ObjectKey partId, Consumer<? super ObjectKey> owners) {
		if (!partId.equals(getPartId(row))) {
			return;
		}
		ObjectKey owner = getBaseObjectId(row);
		if (owner != null) {
			owners.accept(owner);
		}
	}

}