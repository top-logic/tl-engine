/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;


import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.interpreter.SearchExpressionPart;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelUtil;

/**
 * Mix-in interface with common implementations for expressions accessing a model value.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface AccessLike extends WithFlatMapSemantics<TLStructuredTypePart>, WithSecurityCheck {

	@Override
	default Object evalDirect(EvalContext definitions, Object base, TLStructuredTypePart part) {
		return access(this, base, part, usesSecurity());
	}

	/**
	 * Reads the given attribute of a single value.
	 *
	 * @param context
	 *        The accessing expression for error messages.
	 * @param base
	 *        The object to access, <code>null</code> has the value <code>null</code>.
	 * @param part
	 *        The attribute to look up.
	 * @param withSecurity
	 *        See {@link #lookupValue(TLObject, TLStructuredTypePart, boolean)}.
	 */
	static Object access(SearchExpressionPart context, Object base, TLStructuredTypePart part, boolean withSecurity) {
		if (base == null) {
			return null;
		}
		TLObject self = SearchExpression.asTLObject(context, base);
		Object value = lookupValue(self, part, withSecurity);
		if (value instanceof KnowledgeItem) {
			// Convert to TLObject for later processing
			value = SearchExpression.asTLObject(context, value);
		}
		return value;
	}

	/**
	 * Looks up the given attribute from the given object.
	 *
	 * <p>
	 * An object that is no longer {@link TLObject#tValid() valid} (a persistent object deleted in
	 * the meantime) counts as a missing value: its attributes read as the empty value of the
	 * attribute ({@link TLModelUtil#getEmptyValue(TLStructuredTypePart)}).
	 * </p>
	 *
	 * <p>
	 * When <code>withSecurity</code> is requested, the access is denied (the {@link ReadDenied}
	 * signal is thrown) if the user must not read the attribute on the base object {@code self}.
	 * </p>
	 *
	 * <p>
	 * For an object being edited in a form, the right on the
	 * {@link TLFormObjectBase#editedObject(TLObject) edited object} decides, while the value is the
	 * one of the form. The attributes of an object being created can be read: there is no stored
	 * object yet whose data could be protected.
	 * </p>
	 *
	 * <p>
	 * A secured lookup delivers only the objects the user may discover (R4 of the Discover
	 * specification), see {@link SearchExpression#discoverable(Object, boolean)}. A discoverable
	 * object can be shown by its label; reading its attributes is denied by the access check of that
	 * attribute access. The result of a whole script execution is filtered in the same way, see
	 * {@link SearchExpression#filterSecurity(Object, SecurityFilterReport)}, and a
	 * {@link SecurityFilterReport} tells the caller what that filter removed.
	 * </p>
	 *
	 * @param self
	 *        The object to access.
	 * @param part
	 *        The attribute to look up.
	 * @param withSecurity
	 *        Whether the read access to {@code self} must be checked.
	 *
	 * @return The value of the given attribute.
	 * @throws ReadDenied
	 *         If the read access is checked and denied.
	 */
	static Object lookupValue(TLObject self, TLStructuredTypePart part, boolean withSecurity) {
		if (!self.tValid()) {
			return TLModelUtil.getEmptyValue(part);
		}
		if (withSecurity) {
			TLObject checked = TLFormObjectBase.editedObject(self);
			if (!ModelAccessRights.getInstance().isReadAllowed(checked, part)) {
				throw ReadDenied.INSTANCE;
			}
		}

		Object value;
		if (part.isAbstract()) {
			// The concrete reference must be used to ensure that the correct storage implementation
			// is used.
			value = self.tValueByName(part.getName());
		} else {
			value = self.tValue(part);
		}
		// References deliver only discoverable objects (R4 of the Discover specification).
		return SearchExpression.discoverable(SearchExpression.normalizeValue(value), withSecurity);
	}

}
