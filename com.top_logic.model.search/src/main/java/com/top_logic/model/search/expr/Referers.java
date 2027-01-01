/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Collections;
import java.util.Set;
import java.util.function.UnaryOperator;

import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.model.security.ModelAccessRights;

/**
 * {@link SearchExpression} looking up objects referring to a given target object through a given
 * reference.
 * 
 * @param target
 *        The object to be searched in the given {@link #reference()}.
 * @param reference
 *        The reference whose contents is searched for the {@link #target()} object.
 * @param usesSecurity
 *        See {@link #usesSecurity()}.
 *
 * @see #reference()
 * @see #target()
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Referers(SearchExpression target, TLReference reference, boolean usesSecurity)
		implements SearchExpression, WithSecurityCheck, WithFlatMapSemantics<TLReference> {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Object targetValue = target().evalWith(definitions, args);
		return evalPotentialFlatMap(definitions, targetValue, reference());
	}

	@Override
	public Object evalDirect(EvalContext definitions, Object targetValue, TLReference reference) {
		return lookupReferrers(usesSecurity(), targetValue, reference);

	}

	/**
	 * The objects referring to the given target through the given reference.
	 *
	 * <p>
	 * An object that is no longer {@link TLObject#tValid() valid} (a persistent object deleted in
	 * the meantime) counts as a missing value and has no referrers.
	 * </p>
	 *
	 * @param usesSecurity
	 *        Whether the read access to the target must be checked. For a target being edited in a
	 *        form, the right on the {@link TLFormObjectBase#editedObject(TLObject) edited object}
	 *        decides.
	 * @param targetValue
	 *        The object whose referrers are looked up.
	 * @param reference
	 *        The reference pointing to the target.
	 * @return The referrers, <code>null</code> if the target is not a {@link TLObject}.
	 */
	static Set<? extends TLObject> lookupReferrers(boolean usesSecurity, Object targetValue, TLReference reference) {
		if (!(targetValue instanceof TLObject)) {
			return null;
		}
		TLObject self = (TLObject) targetValue;
		if (!self.tValid()) {
			return Collections.emptySet();
		}
		if (usesSecurity && !ModelAccessRights.getInstance().isReadAllowed(TLFormObjectBase.editedObject(self))) {
			// No read access to the base object - cannot look up its referrers.
			throw ReadDenied.INSTANCE;
		}
		// Only discoverable referrers are delivered (R4 of the Discover specification).
		@SuppressWarnings("unchecked")
		Set<? extends TLObject> result =
			(Set<? extends TLObject>) SearchExpression.discoverable(self.tReferers(reference), usesSecurity);
		return result;
	}

	@Override
	public Referers mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newTarget = mapping.apply(target);
		return newTarget == target ? this
			: new Referers(newTarget, reference, usesSecurity);
	}

	@Override
	public Referers withSecurity(boolean newUsesSecurity) {
		return newUsesSecurity == usesSecurity ? this
			: new Referers(target, reference, newUsesSecurity);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
