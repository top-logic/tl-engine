/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.List;
import java.util.function.UnaryOperator;

import com.top_logic.basic.util.Utils;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.RevisionQuery;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.wrap.util.WrapperUtil;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.model.security.ModelAccessRights;

/**
 * Navigate a {@link TLAssociation}.
 * 
 * @param source
 *        The source object from which to navigate.
 * @param sourceEnd
 *        The {@link TLAssociationEnd} pointing to the {@link #source()}.
 * @param destinationEnd
 *        The {@link TLAssociationEnd} pointing to the destination of this navigation.
 * @param usesSecurity
 *        See {@link #usesSecurity()}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record AssociationNavigation(SearchExpression source, TLAssociationEnd sourceEnd,
		TLAssociationEnd destinationEnd, boolean usesSecurity)
		implements SearchExpression, WithSecurityCheck {

	/**
	 * Creates an {@link AssociationNavigation}.
	 * 
	 * @throws IllegalArgumentException
	 *         If the ends are not from the same association.
	 */
	public AssociationNavigation {
		TLAssociation sourceAssociation = sourceEnd.getOwner();
		TLAssociation destinationAssociation = destinationEnd.getOwner();
		if (!Utils.equals(sourceAssociation, destinationAssociation)) {
			throw new IllegalArgumentException("The source association end and the destination association end "
				+ "have to be from the same association. Source end: " + Utils.debug(sourceEnd)
				+ " Destination end: " + Utils.debug(destinationEnd));
		}
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		TLObject source = asTLObject(source().evalWith(definitions, args));
		if (source == null) {
			return null;
		}
		boolean withSecurity = usesSecurity();
		if (withSecurity) {
			ModelAccessRights accessRights = ModelAccessRights.getInstance();
			TLObject checked = TLFormObjectBase.editedObject(source);
			TLReference reference = sourceEnd().getReference();
			if (reference != null) {
				if (!accessRights.isReadAllowed(checked, reference)) {
					throw ReadDenied.INSTANCE;
				}
			} else {
				// No implementation for the end, therefore no attribute check
				if (!accessRights.isReadAllowed(checked)) {
					throw ReadDenied.INSTANCE;
				}
			}
		}
		// Only discoverable objects are delivered (R4 of the Discover specification).
		return SearchExpression.discoverable(evalInternal(source), withSecurity);
	}

	private List<TLObject> evalInternal(TLObject source) {
		KnowledgeBase knowledgeBase = WrapperUtil.getKnowledgeBase(source);
		RevisionQuery<TLObject> query = createQuery(source);
		return knowledgeBase.search(query);
	}

	private RevisionQuery<TLObject> createQuery(TLObject source) {
		KnowledgeObject sourceObject = (KnowledgeObject) source.tHandle();
		String sourceEnd = sourceEnd().getName();
		String destinationEnd = destinationEnd().getName();
		String associationTable = getAssociationTableName();
		return createQueryInternal(sourceObject, sourceEnd, destinationEnd, associationTable);
	}

	private String getAssociationTableName() {
		TLAssociation association = sourceEnd().getOwner();
		return ApplicationObjectUtil.tableName(association);
	}

	private RevisionQuery<TLObject> createQueryInternal(KnowledgeObject sourceObject, String sourceEnd,
			String destinationEnd, String associationTable) {
		SetExpression setExpression = createExpression(sourceObject, sourceEnd, destinationEnd, associationTable);
		RevisionQuery<TLObject> query = queryResolved(setExpression, TLObject.class);
		query.setIdPreload();
		return query;
	}

	private SetExpression createExpression(KnowledgeObject sourceObject, String sourceEnd, String destinationEnd,
			String associationTable) {
		return map(
			filter(
				allOf(associationTable),
				eqBinary(
					reference(associationTable, sourceEnd),
					literal(sourceObject))),
			reference(associationTable, destinationEnd));
	}

	@Override
	public AssociationNavigation mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newSource = mapping.apply(source);
		return newSource == source ? this
			: new AssociationNavigation(newSource, sourceEnd, destinationEnd, usesSecurity);
	}

	@Override
	public AssociationNavigation withSecurity(boolean newUsesSecurity) {
		return newUsesSecurity == usesSecurity ? this
			: new AssociationNavigation(source, sourceEnd, destinationEnd, newUsesSecurity);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
