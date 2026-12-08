/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.service.db2.AbstractAssociationQuery;
import com.top_logic.model.TLStructuredTypePart;

/**
 * {@link ReferenceStorage} that stores the reference in an separate table, i.e. there is a separate
 * line in the database for each referenced object.
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public interface AssociationStorage extends ReferenceStorage, SeparateTableStorage, AssociationStorageDescriptor {

	/**
	 * Whether the {@link #getTable() table} stores attribute data for only one
	 * {@link TLStructuredTypePart} or for many.
	 */
	boolean monomophicTable();

	/**
	 * Values of further columns of the {@link #getTable() table} that a link must have to store a
	 * value of the attribute, indexed by the column name.
	 *
	 * <p>
	 * A value may be <code>null</code> for a column without value. The result must not be
	 * modified.
	 * </p>
	 *
	 * @see com.top_logic.element.meta.kbbased.storage.LinkStorage.LinkStorageConfig#getFilter()
	 */
	default Map<String, ?> getLinkFilter() {
		return Collections.emptyMap();
	}

	/**
	 * The {@link AbstractAssociationQuery} describing the reference from the target of the reference to the
	 * sources.
	 * 
	 * @see #getOutgoingQuery()
	 */
	AbstractAssociationQuery<KnowledgeAssociation, Set<KnowledgeAssociation>> getIncomingQuery();

	/**
	 * The {@link AbstractAssociationQuery} describing the reference from the source of the reference to the
	 * targets.
	 * 
	 * @see #getIncomingQuery()
	 */
	AbstractAssociationQuery<KnowledgeAssociation, ? extends Collection<KnowledgeAssociation>> getOutgoingQuery();

	@Override
	default List<? extends AssociationStorageDescriptor> getStorageDescriptors() {
		return Collections.singletonList(this);
	}

}
