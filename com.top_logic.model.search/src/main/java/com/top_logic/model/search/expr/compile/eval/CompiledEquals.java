/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.compile.eval;

import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.model.security.ReferenceContext;
import com.top_logic.model.TLReference;
import static com.top_logic.knowledge.search.ExpressionFactory.*;

import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.service.db2.expr.visit.LiteralValue;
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
	 * Compiles the comparison of the given values.
	 *
	 * @param orig
	 *        The comparison to compile.
	 * @return An {@link InterpretedExpression}, if the database compares the values with another result
	 *         than a script, e.g. a large text.
	 */
	static Value create(IsEqual orig, CompiledValue left, CompiledValue right) {
		if (!left.isTextComparable(0) || !right.isTextComparable(0)) {
			return new InterpretedExpression(orig);
		}
		return new CompiledEquals(left, right);
	}

	/**
	 * Creates a new {@link CompiledEquals}.
	 */
	private CompiledEquals(CompiledValue left, CompiledValue right) {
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
	 * An operand known to be equal to <code>null</code> is replaced by a
	 * {@link CompiledValue#buildEqualsNull(EvalContext) test} of the other one. Otherwise, the
	 * {@link CompiledValue#buildValue(EvalContext) values} of the operands are compared with the equality
	 * of the knowledge base, which treats <code>NULL</code> columns like TL-Script: <code>null</code> is
	 * equal to <code>null</code> only.
	 * </p>
	 *
	 * <p>
	 * Texts are compared with {@link ExpressionFactory#eqText(Expression, Expression)}, since the
	 * collation of a column may ignore the case or trailing white space.
	 * </p>
	 */
	@Override
	public Expression buildExpression(EvalContext context) throws CompiledValue.IncompatibleTypes {
		if (_left instanceof Variable leftParam && _right instanceof Variable rightParam) {
			Object leftArg = context.getVarOrNull(leftParam.key());
			Object rightArg = context.getVarOrNull(rightParam.key());
			return ExpressionFactory.literal(isEqual(leftArg, rightArg));
		}
		Expression leftEqualsNull = _left.buildEqualsNull(context);
		if (ExpressionFactory.isLiteralTrue(leftEqualsNull)) {
			return _right.buildEqualsNull(context);
		}
		Expression rightEqualsNull = _right.buildEqualsNull(context);
		if (ExpressionFactory.isLiteralTrue(rightEqualsNull)) {
			return leftEqualsNull;
		}
		Expression left = _left.buildValue(context);
		Expression right = _right.buildValue(context);
		if (_left.compiledType() == MOPrimitive.STRING && _right.compiledType() == MOPrimitive.STRING) {
			if (!_left.isTextComparable(length(right)) || !_right.isTextComparable(length(left))) {
				throw new CompiledValue.IncompatibleTypes();
			}
			return or(and(leftEqualsNull, rightEqualsNull), eqText(left, right));
		}
		return eqBinary(left, right);
	}

	private static int length(Expression text) {
		return LiteralValue.getLiteralValue(text) instanceof String literal ? literal.length() : 0;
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

}
