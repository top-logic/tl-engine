/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;

import com.top_logic.basic.Logger;
import com.top_logic.basic.NamedConstant;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.element.meta.AssociationStorage;
import com.top_logic.element.meta.AttributeException;
import com.top_logic.element.meta.kbbased.WrapperMetaAttributeUtil;
import com.top_logic.element.meta.kbbased.storage.LinkStorage.ColumnValue;
import com.top_logic.element.meta.kbbased.storage.LinkStorage.LinkStorageConfig;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.AssociationQuery;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.db2.AssociationSetQuery;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.IndexedLinkQuery;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;

/**
 * Utilities for storing reference values using association links.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class LinkStorageUtil {

	/**
	 * Creates an outgoing {@link AssociationQuery} that resolves the given
	 * {@link TLStructuredTypePart} value.
	 * 
	 * @param metaAttribute
	 *        The meta attribute to create a query for.
	 * @param storage
	 *        The {@link AssociationStorage} to create query for.
	 * @return The query that implements the reference {@link TLStructuredTypePart} getter.
	 */
	static AssociationSetQuery<KnowledgeAssociation> createOutgoingQuery(TLStructuredTypePart metaAttribute, AssociationStorage storage) {
		String queryName = metaAttribute.getName();
		Map<String, ?> attributeQuery = query(metaAttribute, storage);
		return AssociationQuery.createQuery(queryName, KnowledgeAssociation.class, storage.getTable(),
			DBKnowledgeAssociation.REFERENCE_SOURCE_NAME, attributeQuery);
	}

	private static Map<String, ?> query(TLStructuredTypePart metaAttribute, AssociationStorage storage) {
		Map<String, ?> linkFilter = storage.getLinkFilter();
		if (storage.monomophicTable()) {
			return linkFilter;
		}
		TLStructuredTypePart definition = WrapperMetaAttributeUtil.getDefinition(metaAttribute);
		return withLinkFilter(linkFilter, WrapperMetaAttributeUtil.META_ATTRIBUTE_ATTR, definition.tId());
	}

	/**
	 * The given link filter extended by the given column value.
	 * 
	 * @param linkFilter
	 *        The values of the {@link AssociationStorage#getLinkFilter() filter columns}.
	 * @param column
	 *        The column identifying the attribute.
	 * @param value
	 *        The value of the column.
	 * @return The attribute query of a link query of the attribute.
	 */
	static Map<String, ?> withLinkFilter(Map<String, ?> linkFilter, String column, Object value) {
		if (linkFilter.isEmpty()) {
			return Collections.singletonMap(column, value);
		}
		Map<String, Object> result = new HashMap<>(linkFilter);
		result.put(column, value);
		return result;
	}

	/**
	 * The values of the {@link LinkStorageConfig#getFilter() filter columns} of the given
	 * configuration, indexed by the column name.
	 */
	static Map<String, Object> linkFilter(LinkStorageConfig config) {
		Map<String, ColumnValue> filter = config.getFilter();
		if (filter.isEmpty()) {
			return Collections.emptyMap();
		}
		Map<String, Object> result = new HashMap<>();
		for (ColumnValue columnValue : filter.values()) {
			result.put(columnValue.getColumn(), columnValue.getValue());
		}
		return Collections.unmodifiableMap(result);
	}

	/**
	 * Whether the given link table row has the values of the
	 * {@link AssociationStorage#getLinkFilter() filter columns} of the given storage.
	 * 
	 * @param storage
	 *        The storage whose values are stored in the given row.
	 * @param row
	 *        The values of a row of the {@link AssociationStorage#getTable() link table}.
	 */
	static boolean matchesLinkFilter(AssociationStorage storage, Map<String, Object> row) {
		for (Entry<String, ?> columnValue : storage.getLinkFilter().entrySet()) {
			if (!Objects.equals(row.get(columnValue.getKey()), columnValue.getValue())) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Reports a configuration error, if a {@link AssociationStorage#getLinkFilter() filter
	 * column} of the given storage is not a {@link String} attribute of its link table.
	 * 
	 * @param attribute
	 *        The attribute whose values the storage stores.
	 * @param storage
	 *        The storage to check.
	 */
	static void checkLinkFilter(TLStructuredTypePart attribute, AssociationStorage storage) {
		if (storage.getLinkFilter().isEmpty()) {
			return;
		}
		MetaObject table = attribute.tKnowledgeBase().getMORepository().getTypeOrNull(storage.getTable());
		if (!(table instanceof MOClass tableClass)) {
			// Reported elsewhere.
			return;
		}
		for (String column : storage.getLinkFilter().keySet()) {
			MOAttribute columnAttribute = tableClass.getAttributeOrNull(column);
			if (columnAttribute == null || columnAttribute.getMetaObject() != MOPrimitive.STRING) {
				Logger.error("Filter column '" + column + "' of attribute '" + TLModelUtil.qualifiedName(attribute)
					+ "' is not a string column of table '" + storage.getTable() + "'.", LinkStorageUtil.class);
			}
		}
	}

	/**
	 * Creates a live {@link IndexedLinkQuery} that indexes the links of the given
	 * {@link TLStructuredTypePart} value by their destination.
	 * 
	 * @param metaAttribute
	 *        The meta attribute to create a query for.
	 * @param storage
	 *        The {@link AssociationStorage} to create query for.
	 * @return The query whose result maps each referenced item to its link.
	 * 
	 * @see #linkTo(Map, Object)
	 */
	static IndexedLinkQuery<KnowledgeItem, KnowledgeAssociation> createLiveQuery(TLStructuredTypePart metaAttribute,
			AssociationStorage storage) {
		Map<String, ?> attributeQuery = query(metaAttribute, storage);

		return IndexedLinkQuery.indexedLinkQuery(new NamedConstant("live"), KnowledgeAssociation.class,
			storage.getTable(),
			DBKnowledgeAssociation.REFERENCE_SOURCE_NAME, DBKnowledgeAssociation.REFERENCE_DEST_NAME,
			KnowledgeItem.class, attributeQuery, true);
	}

	/**
	 * The link in the given live link map that points to the given storage value, or
	 * <code>null</code> if there is none.
	 * 
	 * <p>
	 * The value is looked up by its {@link TLObject#tHandle() handle}, at constant cost.
	 * </p>
	 * 
	 * @param links
	 *        The result of a query created by {@link #createLiveQuery(TLStructuredTypePart, AssociationStorage)}.
	 * @param storageValue
	 *        The value to look up.
	 */
	static KnowledgeAssociation linkTo(Map<KnowledgeItem, KnowledgeAssociation> links, Object storageValue) {
		if (!(storageValue instanceof TLObject)) {
			return null;
		}
		return links.get(((TLObject) storageValue).tHandle());
	}

	/**
	 * Creates an incoming {@link AssociationQuery} that resolves the given
	 * {@link TLStructuredTypePart} value.
	 * 
	 * @param metaAttribute
	 *        The meta attribute to create a query for.
	 * @param storage
	 *        The {@link AssociationStorage} to create query for.
	 * @return The query that implements the reference {@link TLStructuredTypePart} getter.
	 */
	static AssociationSetQuery<KnowledgeAssociation> createIncomingQuery(TLStructuredTypePart metaAttribute, AssociationStorage storage) {
		String queryName = metaAttribute.getName() + "References";
		Map<String, ?> attributeQuery = query(metaAttribute, storage);
		return AssociationQuery.createIncomingQuery(queryName, storage.getTable(), attributeQuery);
	}

	static KnowledgeAssociation createWrapperAssociation(TLStructuredTypePart attribute,
			TLObject source, TLObject destination, AssociationStorage storage) throws AttributeException {
		// Note: The source reference may be initially null, since it is set when this link is
		// inserted into its association cache list.
		if (destination == null) {
			return null;
		}

		TLStructuredTypePart definition = WrapperMetaAttributeUtil.getDefinition(attribute);
		KnowledgeItem definitionKO = definition.tHandle();

		KnowledgeItem srcKO = source == null ? null : source.tHandle();
		KnowledgeItem dstKO = destination.tHandle();
		KnowledgeBase kb = definitionKO.getKnowledgeBase();
		String linkTable = storage.getTable();

		KnowledgeAssociation link = kb.createAssociation(srcKO, dstKO, linkTable);
		if (!storage.monomophicTable()) {
			link.setAttributeValue(WrapperMetaAttributeUtil.META_ATTRIBUTE_ATTR, definitionKO);
		}
		for (Entry<String, ?> columnValue : storage.getLinkFilter().entrySet()) {
			if (columnValue.getValue() != null) {
				link.setAttributeValue(columnValue.getKey(), columnValue.getValue());
			}
		}
		return link;
	}

}
