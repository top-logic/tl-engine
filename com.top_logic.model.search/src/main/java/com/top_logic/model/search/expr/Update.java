/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;


import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Updating the value of a model property as side-effect.
 * 
 * @param self
 *        The object on which the {@link #part()} is updated.
 * @param part
 *        The updated attribute.
 * @param value
 *        The expression delivering the value to which the {@link #part()} of {@link #self()} is
 *        updated.
 * @param usesSecurity
 *        See {@link #usesSecurity()}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Update(SearchExpression self, TLStructuredTypePart part, SearchExpression value, boolean usesSecurity)
		implements SearchExpression, WithSecurityCheck {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		TLObject self = asTLObjectNonNull(self().evalWith(definitions, args));
		Object value = value().evalWith(definitions, args);
		TLStructuredTypePart part = part();

		if (usesSecurity()) {
			checkWritePermission(self, part);
			DiscoverRight.checkNewTargets(self, part, value);
		}

		self.tUpdate(part, value);
		return null;
	}

	/**
	 * Ensures that the current user may modify the given attribute of the given object.
	 *
	 * <p>
	 * This is the write check of every model operation that modifies an attribute value, in
	 * <i>TL-Script</i> as well as in an application writing edited values back to an object. The
	 * decision is made by the {@link ModelAccessRights}:
	 * </p>
	 * <ul>
	 * <li>An object created in the current transaction gets its initial values: the user needs the
	 * right to set the initial value of the attribute, as a create dialog asks it, see
	 * {@link ModelAccessRights#isAllowedInitial(Person, TLObject, TLStructuredTypePart, BoundCommandGroup)}.</li>
	 * <li>Every other object is decided by the right to write the attribute of the object, see
	 * {@link ModelAccessRights#isAllowed(Person, TLObject, TLStructuredTypePart, BoundCommandGroup)}.
	 * A transient object is not stored and its attributes are not restricted.</li>
	 * </ul>
	 *
	 * @param self
	 *        The object to modify.
	 * @param part
	 *        The attribute of the given object to modify.
	 * @throws TopLogicException
	 *         If the current user is not allowed to modify the attribute.
	 */
	public static void checkWritePermission(TLObject self, TLStructuredTypePart part) {
		ModelAccessRights accessRights = ModelAccessRights.getInstance();
		Person user = TLContext.currentUser();
		boolean allowed = isCreatedInTransaction(self)
			? accessRights.isAllowedInitial(user, self, part, SimpleBoundCommandGroup.WRITE)
			: accessRights.isAllowed(user, self, part, SimpleBoundCommandGroup.WRITE);
		if (!allowed) {
			throw new TopLogicException(I18NConstants.WRITE_PERMISSION_DENIED__OBJECT_ATTRIBUTE.fill(self, part));
		}
	}

	/**
	 * Whether the given object is a persistent object created in the current, not yet committed
	 * transaction.
	 */
	private static boolean isCreatedInTransaction(TLObject self) {
		return !self.tTransient() && self.tHandle().getState() == KnowledgeItem.State.NEW;
	}

	@Override
	public Update mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newSelf = mapping.apply(self);
		SearchExpression newValue = mapping.apply(value);
		return newSelf == self && newValue == value ? this
			: new Update(newSelf, part, newValue, usesSecurity);
	}

	@Override
	public Update withSecurity(boolean newUsesSecurity) {
		return newUsesSecurity == usesSecurity ? this
			: new Update(self, part, value, newUsesSecurity);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
