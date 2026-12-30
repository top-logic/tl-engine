/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.compile.eval;

import java.util.Collection;

import com.top_logic.model.TLClass;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.model.security.ReferenceContext;
import com.top_logic.model.TLReference;
import static com.top_logic.knowledge.search.ExpressionFactory.*;

import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.IsEqual;

/**
 * {@link CompiledExpression} representing the equality of two {@link CompiledValue}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class CompiledEquals extends CompiledPredicate {

	private final CompiledValue _left;

	private final CompiledValue _right;

	/**
	 * Creates a new {@link CompiledEquals}.
	 */
	public CompiledEquals(CompiledValue left, CompiledValue right) {
		_left = left;
		_right = right;
	}

	@Override
	public boolean needsEvalContext() {
		return _left.needsEvalContext() || _right.needsEvalContext();
	}

	/**
	 * Builds a two-valued equality test.
	 *
	 * <p>
	 * A <code>null</code> operand is tested with {@link CompiledValue#buildIsNull(EvalContext)}.
	 * Otherwise, the {@link CompiledValue#buildValue(EvalContext) values} of the operands are
	 * compared with the equality of the knowledge base, which treats <code>NULL</code> columns
	 * like TL-Script: <code>null</code> is equal to <code>null</code> only.
	 * </p>
	 */
	@Override
	public Expression buildExpression(EvalContext context) throws CompiledValue.IncompatibleTypes {
		if (_left instanceof Variable leftParam && _right instanceof Variable rightParam) {
			Object leftArg = context.getVarOrNull(leftParam.key());
			Object rightArg = context.getVarOrNull(rightParam.key());
			return ExpressionFactory.literal(isEqual(leftArg, rightArg));
		}
		Expression leftIsNull = _left.buildIsNull(context);
		if (ExpressionFactory.isLiteralTrue(leftIsNull)) {
			return _right.buildIsNull(context);
		}
		Expression rightIsNull = _right.buildIsNull(context);
		if (ExpressionFactory.isLiteralTrue(rightIsNull)) {
			return leftIsNull;
		}
		return eqBinary(_left.buildValue(context), _right.buildValue(context));
	}

	@Override
	public Expression buildCondition(EvalContext context) throws CompiledValue.IncompatibleTypes {
		return buildExpression(context);
	}

	@Override
	public Object eval(TLObject item, EvalContext context) {
		return isEqual(_left.eval(item, context), _right.eval(item, context));
	}

	private static boolean isEqual(Object leftVal, Object rightVal) {
		return IsEqual.equals(leftVal, rightVal);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A reference compared with a certain object tells nothing about its other targets: it is
	 * sufficient that the user may discover this object.
	 * </p>
	 */
	@Override
	public boolean isReadable(QueryRights rights, EvalContext context) {
		if (_left instanceof CompiledAttributeAccess access && access.isCurrentReference() && _right.isConstant()) {
			return isComparisonReadable(rights, context, access, _right);
		}
		if (_right instanceof CompiledAttributeAccess access && access.isCurrentReference() && _left.isConstant()) {
			return isComparisonReadable(rights, context, access, _left);
		}
		return _left.isReadable(rights, context) && _right.isReadable(rights, context);
	}

	private static boolean isComparisonReadable(QueryRights rights, EvalContext context,
			CompiledAttributeAccess access, CompiledValue constant) {
		Object value = constant.eval(null, context);
		if (value == null) {
			return access.isReadable(rights, context);
		}
		return isObject(value) && rights.canDiscover((TLObject) value) && access.isAttributeReadable(rights, context);
	}

	@Override
	public ReferenceContext addFixedReferences(ReferenceContext references, EvalContext context) {
		return addFixedReference(addFixedReference(references, context, _left, _right), context, _right, _left);
	}

	private static ReferenceContext addFixedReference(ReferenceContext references, EvalContext context,
			CompiledValue access, CompiledValue constant) {
		if (access instanceof CompiledAttributeAccess attribute && constant.isConstant()) {
			TLReference reference = attribute.referenceOfHit();
			if (reference != null && constant.eval(null, context) instanceof TLObject object && isObject(object)) {
				return references.with(reference, object);
			}
		}
		return references;
	}

	/**
	 * Whether the given value is an object of the model, and not the {@link KnowledgeItem} storing it,
	 * for which no rights are defined.
	 */
	private static boolean isObject(Object value) {
		return value instanceof TLObject && !(value instanceof KnowledgeItem);
	}

	@Override
	public boolean isExact(Collection<TLClass> types) {
		return _left.isExactOperand(types) && _right.isExactOperand(types);
	}

}
