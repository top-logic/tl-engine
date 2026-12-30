/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.compile.eval;

import java.util.Collection;

import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLReference;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.InternalExpressionFactory;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.EvalContext;

/**
 * {@link CompiledExpression} representing the access to an attribute in the database.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class CompiledAttributeAccess extends CompiledExpression {

	private final CompiledValue _base;

	private final MOAttribute _attribute;

	private final TLStructuredTypePart _part;

	/**
	 * Creates a new {@link CompiledAttributeAccess}.
	 */
	public CompiledAttributeAccess(TLStructuredTypePart part, MOAttribute attr, CompiledValue base) {
		super(attr.getMetaObject());
		_part = part;
		_attribute = attr;
		_base = base;
	}

	@Override
	public boolean needsEvalContext() {
		return _base.needsEvalContext();
	}

	@Override
	public Expression buildExpression(EvalContext context) throws CompiledValue.IncompatibleTypes {
		Expression contextExpression = _base.buildExpression(context);
		switch (_part.getModelKind()) {
			case PROPERTY: {
				return InternalExpressionFactory.attributeTyped(contextExpression, _attribute);
			}
			case REFERENCE: {
				return InternalExpressionFactory.referenceTyped(contextExpression, (MOReference) _attribute);
			}
			default: {
				throw new IllegalArgumentException();
			}
		}
	}

	@Override
	public Object eval(TLObject item, EvalContext context) {
		// The base may navigate from the filtered item to another object, e.g. over a reference.
		TLObject self = (TLObject) _base.eval(item, context);
		if (self == null) {
			return null;
		}
		return self.tValue(_part);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * For a reference, this includes that the user may discover all of its targets, since its value may
	 * be tested or navigated.
	 * </p>
	 */
	@Override
	public boolean isReadable(QueryRights rights, EvalContext context) {
		return isAttributeReadable(rights, context)
			&& !(_part instanceof TLReference reference && !rights.canDiscoverTargets(reference));
	}

	/**
	 * Whether the user may read the accessed attribute on each object it is read from, regardless of
	 * the targets of a reference.
	 */
	boolean isAttributeReadable(QueryRights rights, EvalContext context) {
		if (_base instanceof CompiledContext) {
			return rights.canReadOnHits(_part);
		}
		return _base instanceof CompiledAttributeAccess access
			&& access._part instanceof TLReference reference
			&& access.isReadable(rights, context)
			&& rights.canRead(QueryRights.targetTypes(reference), _part);
	}

	@Override
	public boolean isExact(Collection<TLClass> types) {
		return isExact(types, true);
	}

	@Override
	boolean isExactOperand(Collection<TLClass> types) {
		return isExact(types, false);
	}

	private boolean isExact(Collection<TLClass> types, boolean nullIsFalse) {
		if (_base instanceof CompiledContext) {
			return ColumnValues.isExact(types, _part, _attribute, nullIsFalse);
		}
		return _base instanceof CompiledAttributeAccess access
			&& access._part instanceof TLReference reference
			&& access.isExactOperand(types)
			&& ColumnValues.isExact(QueryRights.targetTypes(reference), _part, _attribute, nullIsFalse);
	}

	/**
	 * The reference of the hit whose target is the value of this access, <code>null</code>, if this is
	 * no such access.
	 */
	TLReference referenceOfHit() {
		return _base instanceof CompiledContext && _part instanceof TLReference reference ? reference : null;
	}

	/**
	 * Whether this is the access to a reference to current objects.
	 */
	boolean isCurrentReference() {
		return _part instanceof TLReference reference && reference.getHistoryType() == HistoryType.CURRENT;
	}

}
